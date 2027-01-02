package io.github.marukon.fuckcolorosphotopicker.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.R
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.DiagnosticBundleBuilder
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthEvaluator
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthRecord
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthState
import io.github.marukon.fuckcolorosphotopicker.data.HookTargetKey
import io.github.marukon.fuckcolorosphotopicker.data.OverallModuleStatus
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.data.ScopeDiagnosticInfo
import io.github.marukon.fuckcolorosphotopicker.data.TargetAvailabilityInfo
import io.github.marukon.fuckcolorosphotopicker.data.TelemetrySnapshot
import io.github.marukon.fuckcolorosphotopicker.data.TelemetryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTab(@StringRes val labelRes: Int, @StringRes val titleRes: Int) {
    PHOTO(R.string.tab_photo, R.string.title_photo),
    FILE(R.string.tab_file, R.string.title_file),
    SETTINGS(R.string.tab_settings, R.string.title_settings)
}

private data class ServiceSnapshot(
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

private data class TargetAvailability(
    val googlePhotosReady: Boolean,
    val aospPickerReady: Boolean,
    val documentsUiReady: Boolean
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PickerApp.registerServiceListener()

        setContent {
            var selectedTab by remember { mutableStateOf(HomeTab.PHOTO) }
            var showLogViewer by remember { mutableStateOf(false) }
            var serviceSnapshot by remember { mutableStateOf(buildSnapshot(PickerApp.getService())) }
            var config by remember { mutableStateOf(ConfigManager.loadFromApp(this)) }
            var telemetry by remember { mutableStateOf(TelemetryStore.loadSnapshot(this)) }
            var iconHidden by remember { mutableStateOf(isLauncherIconHidden(this)) }
            var photoTestSummary by remember { mutableStateOf<String?>(null) }
            var fileTestSummary by remember { mutableStateOf<String?>(null) }
            var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
            var appsLoading by remember { mutableStateOf(true) }
            val availability = remember { probeAvailability(this) }

            val refreshTelemetry = {
                telemetry = TelemetryStore.loadSnapshot(this@MainActivity)
            }

            LaunchedEffect(Unit) {
                installedApps = AppListLoader.loadInstalledApps(this@MainActivity)
                appsLoading = false
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val lifecycleObserver = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        serviceSnapshot = buildSnapshot(PickerApp.getService())
                        refreshTelemetry()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
                onDispose { lifecycleOwner.lifecycle.removeObserver(lifecycleObserver) }
            }

            val photoTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                photoTestSummary = formatPickerResult(this@MainActivity, result.resultCode, result.data)
                refreshTelemetry()
            }

            val fileTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                fileTestSummary = formatPickerResult(this@MainActivity, result.resultCode, result.data)
                refreshTelemetry()
            }

            val exportDiagnosticsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri: Uri? ->
                if (uri == null) return@rememberLauncherForActivityResult
                val freshTelemetry = TelemetryStore.loadSnapshot(this@MainActivity)
                telemetry = freshTelemetry
                val bundle = DiagnosticBundleBuilder.build(
                    device = DiagnosticBundleBuilder.collectDeviceInfo(),
                    module = DiagnosticBundleBuilder.collectModuleInfo(
                        lsposedConnected = serviceSnapshot.connected,
                        isSelfHooked = ConfigManager.isSelfHooked(),
                        frameworkName = serviceSnapshot.frameworkName,
                        apiVersion = serviceSnapshot.apiVersion
                    ),
                    scopes = ScopeDiagnosticInfo(
                        photoScopeReady = serviceSnapshot.photoScopeReady,
                        fileScopeReady = serviceSnapshot.fileScopeReady,
                        systemScopeReady = serviceSnapshot.systemScopeReady
                    ),
                    targetAvailability = TargetAvailabilityInfo(
                        googlePhotosReady = availability.googlePhotosReady,
                        aospPickerReady = availability.aospPickerReady,
                        documentsUiReady = availability.documentsUiReady
                    ),
                    config = config,
                    telemetry = freshTelemetry
                )
                val payload = DiagnosticBundleBuilder.formatJson(bundle)
                val writeResult = runCatching {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Unable to open destination stream")
                }
                if (writeResult.isSuccess) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_export_success),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val reason = writeResult.exceptionOrNull()?.message.orEmpty()
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_export_failed, reason),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            val triggerExportDiagnostics = {
                try {
                    exportDiagnosticsLauncher.launch(DiagnosticBundleBuilder.suggestedFileName())
                } catch (t: Throwable) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_export_failed, t.message.orEmpty()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            DisposableEffect(Unit) {
                val observer: (XposedService?) -> Unit = { service ->
                    serviceSnapshot = buildSnapshot(service)
                    if (service != null) {
                        config = ConfigManager.loadFromApp(this@MainActivity)
                    }
                    refreshTelemetry()
                }
                PickerApp.addServiceObserver(observer)
                onDispose { PickerApp.removeServiceObserver(observer) }
            }

            PickerTheme {
                if (showLogViewer) {
                    LogViewerScreen(
                        logs = telemetry.logs,
                        onBack = { showLogViewer = false },
                        onRefresh = refreshTelemetry,
                        onClear = {
                            TelemetryStore.clearLogs(this@MainActivity)
                            refreshTelemetry()
                            Toast.makeText(
                                this@MainActivity,
                                getString(R.string.toast_logs_cleared),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onExport = triggerExportDiagnostics
                    )
                } else {
                    MainScaffold(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        snapshot = serviceSnapshot,
                        isSelfHooked = ConfigManager.isSelfHooked(),
                        config = config,
                        telemetry = telemetry,
                        availability = availability,
                        iconHidden = iconHidden,
                        installedApps = installedApps,
                        appsLoading = appsLoading,
                        photoTestSummary = photoTestSummary,
                        fileTestSummary = fileTestSummary,
                        onConfigChange = { next, showToast ->
                            config = next
                            val synced = ConfigManager.saveFromApp(this, next)
                            if (showToast || !synced) {
                                val msg = if (synced) {
                                    getString(R.string.toast_config_synced)
                                } else {
                                    getString(R.string.toast_config_saved_local)
                                }
                                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onRequestScopes = { packages ->
                            val service = PickerApp.getService()
                            if (service == null) {
                                Toast.makeText(
                                    this,
                                    getString(R.string.toast_enable_module_first),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else if (packages.isNotEmpty()) {
                                try {
                                    service.requestScope(
                                        packages,
                                        object : XposedService.OnScopeEventListener {
                                            override fun onScopeRequestApproved(approved: List<String>) {
                                                runOnUiThread {
                                                    serviceSnapshot = buildSnapshot(PickerApp.getService())
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        getString(R.string.toast_scope_updated),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }

                                            override fun onScopeRequestFailed(message: String) {
                                                runOnUiThread {
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        getString(R.string.toast_scope_request_failed, message),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    )
                                } catch (t: Throwable) {
                                    Toast.makeText(
                                        this,
                                        getString(R.string.toast_scope_request_failed, t.message.orEmpty()),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        onToggleHideIcon = { hidden ->
                            setLauncherIconHidden(this, hidden)
                            iconHidden = hidden
                            val msg = if (hidden) {
                                getString(R.string.toast_icon_hidden)
                            } else {
                                getString(R.string.toast_icon_restored)
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        },
                        onRefreshTelemetry = refreshTelemetry,
                        onOpenLogViewer = {
                            refreshTelemetry()
                            showLogViewer = true
                        },
                        onExportDiagnostics = triggerExportDiagnostics,
                        onTestPickImages = {
                            launchSafe(photoTestLauncher, Intent("android.provider.action.PICK_IMAGES"))
                        },
                        onTestGetContentMedia = {
                            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "image/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                            launchSafe(photoTestLauncher, intent)
                        },
                        onTestOpenDocument = {
                            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                            launchSafe(fileTestLauncher, intent)
                        },
                        onTestOpenTree = {
                            launchSafe(fileTestLauncher, Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
                        },
                        onTestCreateDocument = {
                            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TITLE, "test.txt")
                            }
                            launchSafe(fileTestLauncher, intent)
                        },
                        onTestGetContentFile = {
                            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                            launchSafe(fileTestLauncher, intent)
                        }
                    )
                }
            }
        }
    }

    private fun launchSafe(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
        intent: Intent
    ) {
        try {
            launcher.launch(intent)
        } catch (t: Throwable) {
            Toast.makeText(
                this,
                getString(R.string.toast_launch_failed, t.message.orEmpty()),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    companion object {
        private const val LAUNCHER_ALIAS = "io.github.marukon.fuckcolorosphotopicker.ui.LauncherAlias"

        private fun formatPickerResult(context: Context, resultCode: Int, data: Intent?): String {
            if (resultCode != Activity.RESULT_OK) {
                return context.getString(R.string.picker_result_cancelled)
            }
            val clipCount = data?.clipData?.itemCount ?: 0
            val count = when {
                clipCount > 0 -> clipCount
                data?.data != null -> 1
                else -> 0
            }
            return if (count > 0) {
                context.getString(R.string.picker_result_count, count)
            } else {
                context.getString(R.string.picker_result_empty)
            }
        }

        private fun buildSnapshot(service: XposedService?): ServiceSnapshot {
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

        private fun probeAvailability(context: Context): TargetAvailability {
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

        private fun isLauncherIconHidden(context: Context): Boolean {
            val component = ComponentName(context, LAUNCHER_ALIAS)
            val state = context.packageManager.getComponentEnabledSetting(component)
            return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }

        private fun setLauncherIconHidden(context: Context, hidden: Boolean) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    snapshot: ServiceSnapshot,
    isSelfHooked: Boolean,
    config: PickerConfig,
    telemetry: TelemetrySnapshot,
    availability: TargetAvailability,
    iconHidden: Boolean,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    photoTestSummary: String?,
    fileTestSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestScopes: (List<String>) -> Unit,
    onToggleHideIcon: (Boolean) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenLogViewer: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onTestPickImages: () -> Unit,
    onTestGetContentMedia: () -> Unit,
    onTestOpenDocument: () -> Unit,
    onTestOpenTree: () -> Unit,
    onTestCreateDocument: () -> Unit,
    onTestGetContentFile: () -> Unit
) {
    val active = snapshot.connected || isSelfHooked

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(selectedTab.titleRes),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(
                            text = if (snapshot.connected) {
                                stringResource(R.string.status_pill_api, snapshot.apiVersion ?: 102)
                            } else if (active) {
                                stringResource(R.string.status_pill_connecting)
                            } else {
                                stringResource(R.string.status_pill_inactive)
                            },
                            containerColor = if (snapshot.connected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            contentColor = if (snapshot.connected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                HomeTab.entries.forEach { tab ->
                    val tabLabel = stringResource(tab.labelRes)
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = when (tab) {
                                    HomeTab.PHOTO -> Icons.Rounded.PhotoLibrary
                                    HomeTab.FILE -> Icons.Rounded.FolderOpen
                                    HomeTab.SETTINGS -> Icons.Rounded.Tune
                                },
                                contentDescription = tabLabel
                            )
                        },
                        label = {
                            Text(
                                text = tabLabel,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                HomeTab.PHOTO -> PhotoInterceptionPage(
                    snapshot = snapshot,
                    config = config,
                    availability = availability,
                    installedApps = installedApps,
                    appsLoading = appsLoading,
                    testSummary = photoTestSummary,
                    onConfigChange = onConfigChange,
                    onRequestPhotoScope = {
                        onRequestScopes(listOf(ConfigManager.COLOROS_PHOTOPICKER_PKG))
                    },
                    onTestPickImages = onTestPickImages,
                    onTestGetContentMedia = onTestGetContentMedia
                )
                HomeTab.FILE -> FileInterceptionPage(
                    snapshot = snapshot,
                    config = config,
                    availability = availability,
                    testSummary = fileTestSummary,
                    onConfigChange = onConfigChange,
                    onRequestFileScopes = {
                        val missing = buildList {
                            if (!snapshot.fileScopeReady) add(ConfigManager.COLOROS_FILEMANAGER_PKG)
                            if (!snapshot.systemScopeReady) add("android")
                        }
                        onRequestScopes(missing)
                    },
                    onTestOpenDocument = onTestOpenDocument,
                    onTestOpenTree = onTestOpenTree,
                    onTestCreateDocument = onTestCreateDocument,
                    onTestGetContentFile = onTestGetContentFile
                )
                HomeTab.SETTINGS -> SettingsPage(
                    snapshot = snapshot,
                    isSelfHooked = isSelfHooked,
                    config = config,
                    telemetry = telemetry,
                    iconHidden = iconHidden,
                    onConfigChange = onConfigChange,
                    onRequestMissingScopes = {
                        val missing = buildList {
                            if (!snapshot.photoScopeReady) add(ConfigManager.COLOROS_PHOTOPICKER_PKG)
                            if (!snapshot.fileScopeReady) add(ConfigManager.COLOROS_FILEMANAGER_PKG)
                            if (!snapshot.systemScopeReady) add("android")
                        }
                        onRequestScopes(missing)
                    },
                    onToggleHideIcon = onToggleHideIcon,
                    onRefreshTelemetry = onRefreshTelemetry,
                    onOpenLogViewer = onOpenLogViewer,
                    onExportDiagnostics = onExportDiagnostics
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoInterceptionPage(
    snapshot: ServiceSnapshot,
    config: PickerConfig,
    availability: TargetAvailability,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    testSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestPhotoScope: () -> Unit,
    onTestPickImages: () -> Unit,
    onTestGetContentMedia: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var onlyConfigured by remember { mutableStateOf(false) }
    var showSystemApps by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    val configuredCount = config.perAppPhotoModes.size
    val filteredApps = remember(installedApps, searchQuery, onlyConfigured, showSystemApps, config.perAppPhotoModes) {
        val q = searchQuery.trim().lowercase()
        installedApps.asSequence()
            .filter { item ->
                val hasRule = config.perAppPhotoModes.containsKey(item.packageName)
                if (onlyConfigured && !hasRule) return@filter false
                if (!showSystemApps && item.isSystem && !hasRule) return@filter false
                if (q.isNotEmpty()) {
                    item.label.lowercase().contains(q) || item.packageName.lowercase().contains(q)
                } else {
                    true
                }
            }
            .sortedWith(
                compareByDescending<InstalledAppItem> { config.perAppPhotoModes.containsKey(it.packageName) }
            )
            .toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!snapshot.connected || !snapshot.photoScopeReady) {
            item(key = "photo_scope_banner") {
                ScopeAlertBanner(
                    connected = snapshot.connected,
                    title = if (!snapshot.connected) {
                        stringResource(R.string.banner_lsposed_disconnected_title)
                    } else {
                        stringResource(R.string.banner_photo_scope_missing_title)
                    },
                    subtitle = if (!snapshot.connected) {
                        stringResource(R.string.banner_lsposed_disconnected_subtitle)
                    } else {
                        stringResource(R.string.banner_photo_scope_missing_subtitle)
                    },
                    actionLabel = if (snapshot.connected) stringResource(R.string.action_add_scope) else null,
                    onAction = onRequestPhotoScope
                )
            }
        }

        item(key = "photo_default_title") {
            SectionTitle(stringResource(R.string.section_photo_global_default))
        }

        item(key = "photo_default_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PickerMode.entries.forEachIndexed { index, mode ->
                        val badge = when (mode) {
                            PickerMode.GOOGLE_PHOTOS -> if (availability.googlePhotosReady) {
                                stringResource(R.string.badge_available)
                            } else {
                                stringResource(R.string.badge_not_installed)
                            }
                            PickerMode.AOSP_PICKER -> if (availability.aospPickerReady) {
                                stringResource(R.string.badge_available)
                            } else {
                                stringResource(R.string.badge_not_detected)
                            }
                            else -> null
                        }
                        val badgePositive = when (mode) {
                            PickerMode.GOOGLE_PHOTOS -> availability.googlePhotosReady
                            PickerMode.AOSP_PICKER -> availability.aospPickerReady
                            else -> true
                        }
                        RadioOptionRow(
                            title = stringResource(mode.labelRes),
                            subtitle = stringResource(mode.descriptionRes),
                            selected = config.resolvedMode() == mode,
                            badge = badge,
                            badgePositive = badgePositive,
                            onSelect = { onConfigChange(config.copy(mode = mode.name), true) }
                        )
                        if (index < PickerMode.entries.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        item(key = "photo_options_title") {
            SectionTitle(stringResource(R.string.section_photo_options))
        }

        item(key = "photo_options_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingSwitchRow(
                        title = stringResource(R.string.option_legacy_get_content_title),
                        subtitle = stringResource(R.string.option_legacy_get_content_subtitle),
                        checked = config.interceptLegacyGetContent,
                        onCheckedChange = { checked ->
                            onConfigChange(config.copy(interceptLegacyGetContent = checked), false)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        title = stringResource(R.string.option_action_pick_title),
                        subtitle = stringResource(R.string.option_action_pick_subtitle),
                        checked = config.interceptActionPick,
                        onCheckedChange = { checked ->
                            onConfigChange(config.copy(interceptActionPick = checked), false)
                        }
                    )
                }
            }
        }

        item(key = "photo_test_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onTestPickImages,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_test_pick_images),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onTestGetContentMedia,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_test_get_content_media),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (testSummary != null) {
                        Text(
                            text = stringResource(R.string.label_last_test, testSummary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "per_app_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SectionTitle(stringResource(R.string.section_per_app_rules))
                    StatusPill(
                        text = stringResource(R.string.pill_configured_count, configuredCount),
                        containerColor = if (configuredCount > 0) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (configuredCount > 0) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (configuredCount > 0) {
                    TextButton(
                        onClick = { onConfigChange(config.copy(perAppPhotoModes = emptyMap()), true) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_clear_rules),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "per_app_search") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.placeholder_search_apps),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                            }
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !onlyConfigured,
                        onClick = { onlyConfigured = false },
                        label = {
                            Text(
                                text = stringResource(R.string.filter_all_apps),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    FilterChip(
                        selected = onlyConfigured,
                        onClick = { onlyConfigured = true },
                        label = {
                            Text(
                                text = stringResource(R.string.filter_configured_only),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    FilterChip(
                        selected = showSystemApps,
                        onClick = { showSystemApps = !showSystemApps },
                        label = {
                            Text(
                                text = stringResource(R.string.filter_system_apps),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        if (appsLoading) {
            item(key = "apps_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (filteredApps.isEmpty()) {
            item(key = "apps_empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (onlyConfigured) {
                                stringResource(R.string.empty_no_configured_apps)
                            } else {
                                stringResource(R.string.empty_no_matching_apps)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filteredApps,
                key = { _, app -> app.packageName }
            ) { index, app ->
                val overrideMode = config.appOverrideMode(app.packageName)
                AppRuleRowCard(
                    app = app,
                    overrideMode = overrideMode,
                    isFirst = index == 0,
                    isLast = index == filteredApps.lastIndex,
                    onClick = { editingApp = app }
                )
            }
        }

        item(key = "photo_bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val targetApp = editingApp
    if (targetApp != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentOverride = config.appOverrideMode(targetApp.packageName)
        ModalBottomSheet(
            onDismissRequest = { editingApp = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = targetApp.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = targetApp.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        RadioOptionRow(
                            title = stringResource(R.string.option_follow_global_default),
                            subtitle = stringResource(
                                R.string.subtitle_current_default,
                                stringResource(config.resolvedMode().shortLabelRes)
                            ),
                            selected = currentOverride == null,
                            onSelect = {
                                onConfigChange(config.withAppPhotoMode(targetApp.packageName, null), true)
                                editingApp = null
                            }
                        )
                        PickerMode.entries.forEach { mode ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            RadioOptionRow(
                                title = stringResource(mode.labelRes),
                                subtitle = stringResource(mode.descriptionRes),
                                selected = currentOverride == mode,
                                onSelect = {
                                    onConfigChange(config.withAppPhotoMode(targetApp.packageName, mode), true)
                                    editingApp = null
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRuleRowCard(
    app: InstalledAppItem,
    overrideMode: PickerMode?,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var iconBitmap by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(app.packageName) {
        iconBitmap = AppListLoader.loadAppIcon(context, app.packageName)
    }

    val shape = RoundedCornerShape(
        topStart = if (isFirst) 16.dp else 4.dp,
        topEnd = if (isFirst) 16.dp else 4.dp,
        bottomStart = if (isLast) 16.dp else 4.dp,
        bottomEnd = if (isLast) 16.dp else 4.dp
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!,
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            StatusPill(
                text = overrideMode?.let { stringResource(it.shortLabelRes) }
                    ?: stringResource(R.string.pill_follow_default),
                containerColor = if (overrideMode != null) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (overrideMode != null) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun FileInterceptionPage(
    snapshot: ServiceSnapshot,
    config: PickerConfig,
    availability: TargetAvailability,
    testSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestFileScopes: () -> Unit,
    onTestOpenDocument: () -> Unit,
    onTestOpenTree: () -> Unit,
    onTestCreateDocument: () -> Unit,
    onTestGetContentFile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    snapshot.connected && snapshot.fileScopeReady && snapshot.systemScopeReady ->
                        MaterialTheme.colorScheme.primaryContainer
                    snapshot.connected && snapshot.fileScopeReady ->
                        MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.errorContainer
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            snapshot.connected && snapshot.fileScopeReady && snapshot.systemScopeReady ->
                                stringResource(R.string.file_status_dual_ready)
                            snapshot.connected && snapshot.fileScopeReady ->
                                stringResource(R.string.file_status_app_ready)
                            snapshot.connected ->
                                stringResource(R.string.file_status_scope_missing)
                            else ->
                                stringResource(R.string.banner_lsposed_disconnected_title)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (snapshot.connected && (!snapshot.fileScopeReady || !snapshot.systemScopeReady)) {
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onRequestFileScopes,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_add_scope),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (snapshot.fileScopeReady) {
                            stringResource(R.string.pill_file_manager_ready)
                        } else {
                            stringResource(R.string.pill_file_manager_missing)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.systemScopeReady) {
                            stringResource(R.string.pill_system_framework_ready)
                        } else {
                            stringResource(R.string.pill_system_framework_missing)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = stringResource(R.string.file_status_hint),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        SectionTitle(stringResource(R.string.section_file_mode))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                FilePickerMode.entries.forEachIndexed { index, mode ->
                    val badge = when (mode) {
                        FilePickerMode.AOSP_DOCUMENTSUI -> if (availability.documentsUiReady) {
                            stringResource(R.string.badge_available)
                        } else {
                            stringResource(R.string.badge_not_detected)
                        }
                        else -> null
                    }
                    RadioOptionRow(
                        title = stringResource(mode.labelRes),
                        subtitle = stringResource(mode.descriptionRes),
                        selected = config.resolvedFileMode() == mode,
                        badge = badge,
                        badgePositive = availability.documentsUiReady,
                        onSelect = { onConfigChange(config.copy(filePickerMode = mode.name), true) }
                    )
                    if (index < FilePickerMode.entries.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.section_file_test))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onTestOpenDocument,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_test_open_document),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onTestOpenTree,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_test_open_tree),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onTestCreateDocument,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_test_create_document),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onTestGetContentFile,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_test_get_content_file),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (testSummary != null) {
                    Text(
                        text = stringResource(R.string.label_last_test, testSummary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsPage(
    snapshot: ServiceSnapshot,
    isSelfHooked: Boolean,
    config: PickerConfig,
    telemetry: TelemetrySnapshot,
    iconHidden: Boolean,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestMissingScopes: () -> Unit,
    onToggleHideIcon: (Boolean) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenLogViewer: () -> Unit,
    onExportDiagnostics: () -> Unit
) {
    val allScopesReady = snapshot.photoScopeReady && snapshot.fileScopeReady && snapshot.systemScopeReady
    val evaluatedHealth = remember(snapshot, isSelfHooked, telemetry.healthByTarget) {
        HookHealthEvaluator.evaluate(
            connected = snapshot.connected,
            isSelfHooked = isSelfHooked,
            photoScopeReady = snapshot.photoScopeReady,
            fileScopeReady = snapshot.fileScopeReady,
            systemScopeReady = snapshot.systemScopeReady,
            healthByTarget = telemetry.healthByTarget
        )
    }

    val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = when (evaluatedHealth.status) {
                    OverallModuleStatus.HEALTHY -> MaterialTheme.colorScheme.primaryContainer
                    OverallModuleStatus.HOOK_FAILED, OverallModuleStatus.INACTIVE ->
                        MaterialTheme.colorScheme.errorContainer
                    OverallModuleStatus.HOOK_FALLBACK,
                    OverallModuleStatus.SCOPES_MISSING,
                    OverallModuleStatus.CONNECTING -> MaterialTheme.colorScheme.secondaryContainer
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = when (evaluatedHealth.status) {
                            OverallModuleStatus.HEALTHY -> Icons.Rounded.CheckCircle
                            OverallModuleStatus.HOOK_FAILED, OverallModuleStatus.INACTIVE ->
                                Icons.Rounded.ErrorOutline
                            OverallModuleStatus.HOOK_FALLBACK,
                            OverallModuleStatus.SCOPES_MISSING,
                            OverallModuleStatus.CONNECTING -> Icons.Rounded.WarningAmber
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = when (evaluatedHealth.status) {
                            OverallModuleStatus.HEALTHY -> stringResource(R.string.status_module_healthy)
                            OverallModuleStatus.HOOK_FAILED -> stringResource(R.string.status_hook_failed)
                            OverallModuleStatus.HOOK_FALLBACK -> stringResource(R.string.status_hook_fallback)
                            OverallModuleStatus.SCOPES_MISSING -> stringResource(R.string.status_scopes_missing)
                            OverallModuleStatus.CONNECTING -> stringResource(R.string.status_connecting)
                            OverallModuleStatus.INACTIVE -> stringResource(R.string.status_inactive)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                val issueHooks = evaluatedHealth.failedHooks.ifEmpty { evaluatedHealth.fallbackHooks }
                if (issueHooks.isNotEmpty()) {
                    val affectedNames = issueHooks.joinToString(", ") { it.targetKey }
                    Text(
                        text = stringResource(R.string.status_hook_issue_summary, affectedNames),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    val firstReason = issueHooks.firstNotNullOfOrNull { it.errorMessage }
                    if (!firstReason.isNullOrBlank()) {
                        Text(
                            text = firstReason,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (snapshot.photoScopeReady) {
                            stringResource(R.string.pill_scope_photo_on)
                        } else {
                            stringResource(R.string.pill_scope_photo_off)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.fileScopeReady) {
                            stringResource(R.string.pill_scope_file_on)
                        } else {
                            stringResource(R.string.pill_scope_file_off)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.systemScopeReady) {
                            stringResource(R.string.pill_scope_system_on)
                        } else {
                            stringResource(R.string.pill_scope_system_off)
                        },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (snapshot.connected && !allScopesReady) {
                    FilledTonalButton(
                        onClick = onRequestMissingScopes,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_request_missing_scopes),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SectionTitle(stringResource(R.string.section_hook_health))
            TextButton(
                onClick = onRefreshTelemetry,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_refresh),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HookTargetKey.entries.forEachIndexed { index, target ->
                    val record = telemetry.healthByTarget[target.key]
                    HookHealthRow(
                        target = target,
                        record = record,
                        timeFormatter = timeFormatter
                    )
                    if (index < HookTargetKey.entries.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.section_diagnostics))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenLogViewer,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Article,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_open_logs, telemetry.logs.size),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onExportDiagnostics,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_export_diagnostics),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        SectionTitle(stringResource(R.string.section_general_settings))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingSwitchRow(
                    title = stringResource(R.string.option_hide_icon_title),
                    subtitle = stringResource(R.string.option_hide_icon_subtitle),
                    checked = iconHidden,
                    onCheckedChange = onToggleHideIcon
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitchRow(
                    title = stringResource(R.string.option_debug_log_title),
                    subtitle = stringResource(R.string.option_debug_log_subtitle),
                    checked = config.debugLog,
                    onCheckedChange = { checked ->
                        onConfigChange(config.copy(debugLog = checked), false)
                    }
                )
            }
        }

        SectionTitle(stringResource(R.string.section_about))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoRow(stringResource(R.string.about_module_name), stringResource(R.string.app_name))
                InfoRow(
                    stringResource(R.string.about_version),
                    "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                )
                InfoRow(stringResource(R.string.about_package), BuildConfig.MODULE_PACKAGE_NAME)
                InfoRow(
                    stringResource(R.string.about_config_mechanism),
                    "LibXposed API 102 RemotePreferences"
                )
                InfoRow(
                    stringResource(R.string.about_run_mode),
                    stringResource(R.string.about_run_mode_value)
                )
                snapshot.frameworkName?.takeIf { it.isNotBlank() }?.let { fw ->
                    InfoRow(
                        stringResource(R.string.about_host_framework),
                        "$fw (API ${snapshot.apiVersion ?: 102})"
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun HookHealthRow(
    target: HookTargetKey,
    record: HookHealthRecord?,
    timeFormatter: SimpleDateFormat
) {
    val labelRes = when (target) {
        HookTargetKey.PHOTOPICKER -> R.string.hook_target_photopicker
        HookTargetKey.FILEMANAGER -> R.string.hook_target_filemanager
        HookTargetKey.SYSTEM_SERVER -> R.string.hook_target_system_server
    }
    val state = record?.state ?: HookHealthState.UNKNOWN
    val stateLabel = when (state) {
        HookHealthState.BOUND -> stringResource(R.string.hook_state_bound)
        HookHealthState.FALLBACK -> stringResource(R.string.hook_state_fallback)
        HookHealthState.FAILED -> stringResource(R.string.hook_state_failed)
        HookHealthState.UNKNOWN -> stringResource(R.string.hook_state_unknown)
    }
    val (pillBg, pillFg) = when (state) {
        HookHealthState.BOUND ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        HookHealthState.FALLBACK ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        HookHealthState.FAILED ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        HookHealthState.UNKNOWN ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = target.key,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = stateLabel,
                containerColor = pillBg,
                contentColor = pillFg
            )
        }

        if (record == null) {
            Text(
                text = stringResource(R.string.hook_health_not_reported_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            if (record.hookTarget.isNotBlank()) {
                Text(
                    text = record.hookTarget,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!record.errorMessage.isNullOrBlank()) {
                Text(
                    text = record.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state == HookHealthState.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (record.timestampMs > 0L) {
                Text(
                    text = stringResource(
                        R.string.hook_health_updated_at,
                        timeFormatter.format(Date(record.timestampMs))
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScopeAlertBanner(
    connected: Boolean,
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (connected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (actionLabel != null) {
                FilledTonalButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = actionLabel,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
