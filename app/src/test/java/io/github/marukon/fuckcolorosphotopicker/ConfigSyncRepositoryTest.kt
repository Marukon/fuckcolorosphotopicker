package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncRepository
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncState
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.LocalConfigStore
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.data.RemoteConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConfigSyncRepositoryTest {

    private class FakeLocalConfigStore(
        initialRaw: String? = null,
        initialPending: Boolean = false
    ) : LocalConfigStore {
        @Volatile
        var rawJson: String? = initialRaw

        @Volatile
        var pendingFlag: Boolean = initialPending

        override fun readRawJson(): String? = rawJson

        override fun isPendingSync(): Boolean = pendingFlag

        override fun write(rawJson: String, pendingSync: Boolean) {
            this.rawJson = rawJson
            this.pendingFlag = pendingSync
        }

        override fun setPendingSync(pendingSync: Boolean) {
            this.pendingFlag = pendingSync
        }
    }

    private class FakeRemoteConfigStore(
        @Volatile var connected: Boolean = false,
        @Volatile var rawJson: String? = null,
        @Volatile var shouldFailWrite: Boolean = false,
        @Volatile var writeException: Throwable? = null
    ) : RemoteConfigStore {
        val writtenPayloads = CopyOnWriteArrayList<String>()
        var onWrite: ((String) -> Boolean)? = null
        var onRead: (() -> String?)? = null

        override fun isConnected(): Boolean = connected

        override fun readRawJson(): String? {
            if (!connected) return null
            onRead?.let { return it() }
            return rawJson
        }

        override fun writeRawJson(rawJson: String): Boolean {
            if (!connected) return false
            writeException?.let { throw it }
            onWrite?.let { handler ->
                val ok = handler(rawJson)
                if (ok) {
                    this.rawJson = rawJson
                    writtenPayloads.add(rawJson)
                }
                return ok
            }
            if (shouldFailWrite) return false
            this.rawJson = rawJson
            writtenPayloads.add(rawJson)
            return true
        }
    }

    @Test
    fun offlineEditStagesLocallyAndPushesOverStaleRemoteOnBind() = runBlocking {
        val staleRemoteConfig = PickerConfig(mode = PickerMode.DISABLED.name)
        val localEdit = PickerConfig(mode = PickerMode.AOSP_PICKER.name, debugLog = true)

        val local = FakeLocalConfigStore()
        val remote = FakeRemoteConfigStore(
            connected = false,
            rawJson = ConfigManager.encode(staleRemoteConfig)
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            // User edits setting while XposedService is disconnected.
            repo.updateConfig(localEdit).join()

            assertEquals(localEdit, repo.config.value)
            assertTrue(local.pendingFlag)
            assertEquals(ConfigSyncState.PendingLocal, repo.syncState.value)
            assertTrue(remote.writtenPayloads.isEmpty())

            // XposedService binds asynchronously: local staged edit must win over older remote.
            remote.connected = true
            repo.syncNow().join()

            assertEquals(localEdit, repo.config.value)
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
            assertEquals(localEdit, ConfigManager.decode(remote.rawJson))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun emptyRemoteIsSeededFromLocalCacheOnBind() = runBlocking {
        val cachedLocal = PickerConfig(
            mode = PickerMode.ASK_EVERY_TIME.name,
            filePickerMode = FilePickerMode.ASK_EVERY_TIME.name
        )
        val local = FakeLocalConfigStore(
            initialRaw = ConfigManager.encode(cachedLocal),
            initialPending = false
        )
        val remote = FakeRemoteConfigStore(connected = true, rawJson = null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            repo.syncNow().join()

            assertEquals(cachedLocal, repo.config.value)
            assertEquals(cachedLocal, ConfigManager.decode(remote.rawJson))
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
            assertEquals(1, remote.writtenPayloads.size)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun loadsValidRemoteWhenNotPendingAndIgnoresMalformedRemote() = runBlocking {
        val localConfig = PickerConfig(mode = PickerMode.GOOGLE_PHOTOS.name)
        val remoteConfig = PickerConfig(mode = PickerMode.AOSP_PICKER.name, interceptActionPick = true)

        val local = FakeLocalConfigStore(
            initialRaw = ConfigManager.encode(localConfig),
            initialPending = false
        )
        val remote = FakeRemoteConfigStore(
            connected = true,
            rawJson = "{not valid json"
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            // Malformed remote JSON must not clobber local cache.
            repo.syncNow().join()
            assertEquals(localConfig, repo.config.value)
            assertEquals(localConfig, ConfigManager.decode(local.rawJson))

            // Valid remote JSON loads into local cache when pending_sync is false.
            remote.rawJson = ConfigManager.encode(remoteConfig)
            repo.syncNow().join()
            assertEquals(remoteConfig, repo.config.value)
            assertEquals(remoteConfig, ConfigManager.decode(local.rawJson))
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun rapidSequentialEditsCoalesceSoLatestConfigWins() = runBlocking {
        val firstWriteStarted = CountDownLatch(1)
        val releaseFirstWrite = CountDownLatch(1)

        val local = FakeLocalConfigStore()
        val remote = FakeRemoteConfigStore(connected = true)
        var writeCount = 0
        remote.onWrite = {
            writeCount++
            if (writeCount == 1) {
                firstWriteStarted.countDown()
                releaseFirstWrite.await(5, TimeUnit.SECONDS)
            }
            true
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            val edit1 = PickerConfig(mode = PickerMode.AOSP_PICKER.name)
            val edit2 = PickerConfig(mode = PickerMode.ASK_EVERY_TIME.name)
            val edit3 = PickerConfig(mode = PickerMode.DISABLED.name, debugLog = true)

            val job1 = repo.updateConfig(edit1)
            assertTrue("First remote write did not start in time", firstWriteStarted.await(5, TimeUnit.SECONDS))

            // Queue rapid edits while first commit is still in flight.
            val job2 = repo.updateConfig(edit2)
            val job3 = repo.updateConfig(edit3)

            // Unblock first write and wait for all jobs to settle.
            releaseFirstWrite.countDown()
            job1.join()
            job2.join()
            job3.join()

            assertEquals(edit3, repo.config.value)
            assertEquals(edit3, ConfigManager.decode(remote.rawJson))
            assertEquals(edit3, ConfigManager.decode(local.rawJson))
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
            // Coalescing skips edit2 because edit3 superseded it before the second commit began.
            assertEquals(2, remote.writtenPayloads.size)
            assertEquals(edit1, ConfigManager.decode(remote.writtenPayloads.first()))
            assertEquals(edit3, ConfigManager.decode(remote.writtenPayloads.last()))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun failedRemoteWriteSetsSyncErrorAndManualRetrySucceeds() = runBlocking {
        val desired = PickerConfig(mode = PickerMode.AOSP_PICKER.name, interceptLegacyGetContent = false)
        val local = FakeLocalConfigStore()
        val remote = FakeRemoteConfigStore(connected = true, shouldFailWrite = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            repo.updateConfig(desired).join()

            assertEquals(desired, repo.config.value)
            assertTrue(local.pendingFlag)
            assertTrue(repo.syncState.value is ConfigSyncState.SyncError)

            // Manual retry after transient error resolves.
            remote.shouldFailWrite = false
            repo.retrySync().join()

            assertEquals(desired, repo.config.value)
            assertEquals(desired, ConfigManager.decode(remote.rawJson))
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun editDuringInFlightRemoteReadIsNotClobbered() = runBlocking {
        val readStarted = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)

        val remoteOld = PickerConfig(mode = PickerMode.DISABLED.name)
        val localNew = PickerConfig(mode = PickerMode.ASK_EVERY_TIME.name, debugLog = true)

        val local = FakeLocalConfigStore()
        val remote = FakeRemoteConfigStore(connected = true, rawJson = ConfigManager.encode(remoteOld))
        remote.onRead = {
            readStarted.countDown()
            releaseRead.await(5, TimeUnit.SECONDS)
            remote.rawJson
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)

            val reconcileJob = repo.syncNow()
            assertTrue("Remote read did not start in time", readStarted.await(5, TimeUnit.SECONDS))

            // User edits locally while remote read is still blocked.
            val editJob = repo.updateConfig(localNew)
            releaseRead.countDown()

            reconcileJob.join()
            editJob.join()

            assertEquals(localNew, repo.config.value)
            assertEquals(localNew, ConfigManager.decode(remote.rawJson))
            assertFalse(local.pendingFlag)
            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun exceptionDuringRemoteWriteTransitionsToSyncErrorWithMessage() = runBlocking {
        val desired = PickerConfig(mode = PickerMode.DISABLED.name)
        val local = FakeLocalConfigStore()
        val remote = FakeRemoteConfigStore(
            connected = true,
            writeException = IllegalStateException("binder dead")
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ConfigSyncRepository(local, remote, Dispatchers.IO, scope)
            repo.updateConfig(desired).join()

            val state = repo.syncState.value
            assertTrue(state is ConfigSyncState.SyncError)
            assertEquals("binder dead", (state as ConfigSyncState.SyncError).message)
            assertTrue(local.pendingFlag)

            remote.writeException = null
            repo.retrySync().join()

            assertEquals(ConfigSyncState.Synced, repo.syncState.value)
            assertFalse(local.pendingFlag)
            assertEquals(desired, ConfigManager.decode(remote.rawJson))
        } finally {
            scope.cancel()
        }
    }
}
