package io.github.marukon.fuckcolorosphotopicker.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncRepository
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncState
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ServiceSnapshot(
    val connected: Boolean = false,
    val apiVersion: Int? = null,
    val frameworkName: String? = null,
    val photoScopeReady: Boolean = false,
    val fileScopeReady: Boolean = false,
    val systemScopeReady: Boolean = false
) {
    val allCoreScopesReady: Boolean
        get() = photoScopeReady && fileScopeReady
}

data class TargetAvailability(
    val googlePhotosReady: Boolean = false,
    val aospPickerReady: Boolean = false,
    val documentsUiReady: Boolean = false
)

class MainViewModel(
    private val appContext: Context,
    private val repository: ConfigSyncRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val serviceProvider: () -> XposedService? = { PickerApp.getService() },
    private val snapshotBuilder: (XposedService?) -> ServiceSnapshot = ::buildServiceSnapshot,
    private val availabilityProber: (Context) -> TargetAvailability = ::probeTargetAvailability
) : ViewModel() {

    val config: StateFlow<PickerConfig> = repository.config
    val syncState: StateFlow<ConfigSyncState> = repository.syncState

    private val _serviceSnapshot = MutableStateFlow(ServiceSnapshot())
    val serviceSnapshot: StateFlow<ServiceSnapshot> = _serviceSnapshot.asStateFlow()

    private val _targetAvailability = MutableStateFlow(TargetAvailability())
    val targetAvailability: StateFlow<TargetAvailability> = _targetAvailability.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(true)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _iconHidden = MutableStateFlow(false)
    val iconHidden: StateFlow<Boolean> = _iconHidden.asStateFlow()

    private val serviceObserver: (XposedService?) -> Unit = { service ->
        refreshServiceSnapshot(service)
        repository.syncNow()
    }

    init {
        PickerApp.addServiceObserver(serviceObserver)
        refreshAvailability()
        refreshIconHidden()
        loadInstalledApps()
        repository.syncNow()
    }

    fun onResumeRefresh() {
        refreshAvailability()
        refreshServiceSnapshot(serviceProvider())
        refreshIconHidden()
        repository.syncNow()
    }

    fun updateConfig(next: PickerConfig) {
        repository.updateConfig(next)
    }

    fun retrySync() {
        repository.retrySync()
    }

    fun refreshServiceSnapshot(service: XposedService? = serviceProvider()) {
        viewModelScope.launch(ioDispatcher) {
            _serviceSnapshot.value = snapshotBuilder(service)
        }
    }

    fun setLauncherIconHidden(hidden: Boolean) {
        _iconHidden.value = hidden
        viewModelScope.launch(ioDispatcher) {
            updateLauncherIconHidden(appContext, hidden)
            _iconHidden.value = queryLauncherIconHidden(appContext)
        }
    }

    private fun refreshAvailability() {
        viewModelScope.launch(ioDispatcher) {
            _targetAvailability.value = availabilityProber(appContext)
        }
    }

    private fun refreshIconHidden() {
        viewModelScope.launch(ioDispatcher) {
            _iconHidden.value = queryLauncherIconHidden(appContext)
        }
    }

    private fun loadInstalledApps() {
        viewModelScope.launch(ioDispatcher) {
            _installedApps.value = AppListLoader.loadInstalledApps(appContext)
            _appsLoading.value = false
        }
    }

    override fun onCleared() {
        PickerApp.removeServiceObserver(serviceObserver)
        super.onCleared()
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(
                    appContext = application.applicationContext,
                    repository = PickerApp.getConfigRepository(application)
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    companion object {
        private const val LAUNCHER_ALIAS = "io.github.marukon.fuckcolorosphotopicker.ui.LauncherAlias"

        fun buildServiceSnapshot(service: XposedService?): ServiceSnapshot {
            if (service == null) return ServiceSnapshot()
            val api = runCatching { service.apiVersion }.getOrNull()
            val name = runCatching { service.frameworkName }.getOrNull()
            val scope = runCatching { service.scope }.getOrDefault(emptyList())
            return ServiceSnapshot(
                connected = true,
                apiVersion = api,
                frameworkName = name,
                photoScopeReady = ConfigManager.COLOROS_PHOTOPICKER_PKG in scope,
                fileScopeReady = ConfigManager.COLOROS_FILEMANAGER_PKG in scope,
                systemScopeReady = "android" in scope || "system" in scope
            )
        }

        fun probeTargetAvailability(context: Context): TargetAvailability {
            val pm = context.packageManager
            val googleIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                `package` = ConfigManager.GOOGLE_PHOTOS_PKG
            }
            val aospIntent = Intent("android.provider.action.PICK_IMAGES").apply {
                `package` = ConfigManager.AOSP_MEDIA_MODULE_PKG
            }
            val docAosp = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                `package` = ConfigManager.AOSP_DOCUMENTSUI_PKG
            }
            val docGoogle = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                `package` = ConfigManager.GOOGLE_DOCUMENTSUI_PKG
            }
            return TargetAvailability(
                googlePhotosReady = googleIntent.resolveActivity(pm) != null,
                aospPickerReady = aospIntent.resolveActivity(pm) != null,
                documentsUiReady = docAosp.resolveActivity(pm) != null || docGoogle.resolveActivity(pm) != null
            )
        }

        private fun queryLauncherIconHidden(context: Context): Boolean {
            val component = ComponentName(context, LAUNCHER_ALIAS)
            val state = context.packageManager.getComponentEnabledSetting(component)
            return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }

        private fun updateLauncherIconHidden(context: Context, hidden: Boolean) {
            val component = ComponentName(context, LAUNCHER_ALIAS)
            val newState = if (hidden) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            context.packageManager.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
