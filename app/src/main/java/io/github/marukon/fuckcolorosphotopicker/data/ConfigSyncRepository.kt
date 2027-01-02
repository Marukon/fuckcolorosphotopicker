package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

sealed interface ConfigSyncState {
    data object Synced : ConfigSyncState
    data object Syncing : ConfigSyncState
    data object PendingLocal : ConfigSyncState
    data class SyncError(val message: String? = null) : ConfigSyncState
}

interface LocalConfigStore {
    fun readRawJson(): String?
    fun isPendingSync(): Boolean
    fun write(rawJson: String, pendingSync: Boolean)
    fun setPendingSync(pendingSync: Boolean)
}

interface RemoteConfigStore {
    fun isConnected(): Boolean
    fun readRawJson(): String?
    fun writeRawJson(rawJson: String): Boolean
}

class SharedPreferencesLocalConfigStore(context: Context) : LocalConfigStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(ConfigManager.LOCAL_PREFS_NAME, Context.MODE_PRIVATE)

    override fun readRawJson(): String? = prefs.getString(ConfigManager.KEY_JSON, null)

    override fun isPendingSync(): Boolean = prefs.getBoolean(ConfigManager.KEY_PENDING_SYNC, false)

    override fun write(rawJson: String, pendingSync: Boolean) {
        prefs.edit()
            .putString(ConfigManager.KEY_JSON, rawJson)
            .putBoolean(ConfigManager.KEY_PENDING_SYNC, pendingSync)
            .apply()
    }

    override fun setPendingSync(pendingSync: Boolean) {
        prefs.edit()
            .putBoolean(ConfigManager.KEY_PENDING_SYNC, pendingSync)
            .apply()
    }
}

class XposedRemoteConfigStore(
    private val serviceProvider: () -> XposedService? = { PickerApp.getService() }
) : RemoteConfigStore {
    override fun isConnected(): Boolean = serviceProvider() != null

    override fun readRawJson(): String? {
        val service = serviceProvider() ?: return null
        val remotePrefs = service.getRemotePreferences(ConfigManager.REMOTE_PREFS_GROUP)
        return remotePrefs.getString(ConfigManager.KEY_JSON, null)
    }

    override fun writeRawJson(rawJson: String): Boolean {
        val service = serviceProvider() ?: return false
        val remotePrefs = service.getRemotePreferences(ConfigManager.REMOTE_PREFS_GROUP)
        return remotePrefs.edit()
            .putString(ConfigManager.KEY_JSON, rawJson)
            .commit()
    }
}

class ConfigSyncRepository(
    private val localStore: LocalConfigStore,
    private val remoteStore: RemoteConfigStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
) {
    private val localLock = Any()
    private val syncMutex = Mutex()
    private val editVersion = AtomicLong(0L)

    private val _config: MutableStateFlow<PickerConfig>
    private val _syncState: MutableStateFlow<ConfigSyncState>

    init {
        val initialRaw = localStore.readRawJson()
        val initialPending = localStore.isPendingSync()
        _config = MutableStateFlow(ConfigManager.decode(initialRaw))
        _syncState = MutableStateFlow(
            if (initialPending) ConfigSyncState.PendingLocal else ConfigSyncState.Synced
        )
    }

    val config: StateFlow<PickerConfig> = _config.asStateFlow()
    val syncState: StateFlow<ConfigSyncState> = _syncState.asStateFlow()

    fun updateConfig(next: PickerConfig): Job {
        val encoded = ConfigManager.encode(next)
        synchronized(localLock) {
            editVersion.incrementAndGet()
            _config.value = next
            localStore.write(encoded, pendingSync = true)
            _syncState.value = if (remoteStore.isConnected()) {
                ConfigSyncState.Syncing
            } else {
                ConfigSyncState.PendingLocal
            }
        }
        return scope.launch(ioDispatcher) {
            syncMutex.withLock {
                pushPendingLocked()
            }
        }
    }

    fun syncNow(): Job {
        return scope.launch(ioDispatcher) {
            syncMutex.withLock {
                reconcileLocked()
            }
        }
    }

    fun retrySync(): Job = syncNow()

    private data class LocalSnapshot(
        val version: Long,
        val config: PickerConfig,
        val rawJson: String?,
        val pendingSync: Boolean
    )

    private fun captureLocalSnapshot(): LocalSnapshot = synchronized(localLock) {
        LocalSnapshot(
            version = editVersion.get(),
            config = _config.value,
            rawJson = localStore.readRawJson(),
            pendingSync = localStore.isPendingSync()
        )
    }

    private fun pushPendingLocked() {
        while (true) {
            val snapshot = captureLocalSnapshot()
            if (!snapshot.pendingSync) {
                return
            }
            if (!remoteStore.isConnected()) {
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version && localStore.isPendingSync()) {
                        _syncState.value = ConfigSyncState.PendingLocal
                    }
                }
                return
            }

            _syncState.value = ConfigSyncState.Syncing
            val encoded = ConfigManager.encode(snapshot.config)
            val writeResult = runCatching { remoteStore.writeRawJson(encoded) }
            val succeeded = writeResult.getOrDefault(false)

            if (succeeded) {
                var finished = false
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version) {
                        localStore.setPendingSync(false)
                        _syncState.value = ConfigSyncState.Synced
                        finished = true
                    }
                }
                if (finished) return
                // Newer edit arrived while remote commit was in flight; loop to coalesce and push latest.
            } else {
                val failure = writeResult.exceptionOrNull()
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version) {
                        _syncState.value = if (!remoteStore.isConnected()) {
                            ConfigSyncState.PendingLocal
                        } else {
                            ConfigSyncState.SyncError(failure?.message)
                        }
                        return
                    }
                }
                // A newer edit arrived before we recorded failure; loop and attempt the latest config.
            }
        }
    }

    private fun reconcileLocked() {
        while (true) {
            val snapshot = captureLocalSnapshot()

            if (!remoteStore.isConnected()) {
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version) {
                        _syncState.value = if (snapshot.pendingSync) {
                            ConfigSyncState.PendingLocal
                        } else {
                            ConfigSyncState.Synced
                        }
                    }
                }
                return
            }

            if (snapshot.pendingSync) {
                pushPendingLocked()
                return
            }

            val remoteReadResult = runCatching { remoteStore.readRawJson() }
            if (remoteReadResult.isFailure) {
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version) {
                        _syncState.value = if (!remoteStore.isConnected()) {
                            if (localStore.isPendingSync()) ConfigSyncState.PendingLocal else ConfigSyncState.Synced
                        } else {
                            ConfigSyncState.SyncError(remoteReadResult.exceptionOrNull()?.message)
                        }
                        return
                    }
                }
                continue
            }

            val remoteRaw = remoteReadResult.getOrNull()
            if (remoteRaw.isNullOrBlank()) {
                // Remote storage is empty: seed it with local config so hooks match UI.
                _syncState.value = ConfigSyncState.Syncing
                val encoded = ConfigManager.encode(snapshot.config)
                val writeResult = runCatching { remoteStore.writeRawJson(encoded) }
                val succeeded = writeResult.getOrDefault(false)
                if (succeeded) {
                    var finished = false
                    synchronized(localLock) {
                        if (editVersion.get() == snapshot.version && !localStore.isPendingSync()) {
                            localStore.write(encoded, pendingSync = false)
                            _syncState.value = ConfigSyncState.Synced
                            finished = true
                        }
                    }
                    if (finished) return
                    continue
                } else {
                    val failure = writeResult.exceptionOrNull()
                    synchronized(localLock) {
                        if (editVersion.get() == snapshot.version) {
                            _syncState.value = if (!remoteStore.isConnected()) {
                                if (localStore.isPendingSync()) ConfigSyncState.PendingLocal else ConfigSyncState.Synced
                            } else {
                                ConfigSyncState.SyncError(failure?.message)
                            }
                            return
                        }
                    }
                    continue
                }
            }

            val remoteParsed = ConfigManager.decodeOrNull(remoteRaw)
            if (remoteParsed != null) {
                var finished = false
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version && !localStore.isPendingSync()) {
                        localStore.write(remoteRaw, pendingSync = false)
                        _config.value = remoteParsed
                        _syncState.value = ConfigSyncState.Synced
                        finished = true
                    }
                }
                if (finished) return
                // User edited locally while remote read was in flight; loop so local edit wins.
            } else {
                // Remote JSON is malformed: keep local cache intact without overwriting.
                synchronized(localLock) {
                    if (editVersion.get() == snapshot.version && !localStore.isPendingSync()) {
                        _syncState.value = ConfigSyncState.Synced
                        return
                    }
                }
            }
        }
    }
}
