package io.github.marukon.fuckcolorosphotopicker.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

private enum class HomeTab(val label: String) {
    PHOTO("照片拦截"),
    FILE("文件拦截"),
    SETTINGS("设置")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PickerApp.registerServiceListener()

        setContent {
            var selectedTab by remember { mutableStateOf(HomeTab.PHOTO) }
            var serviceSnapshot by remember { mutableStateOf(buildSnapshot(PickerApp.getService())) }
            var config by remember { mutableStateOf(ConfigManager.loadFromApp(this)) }
            var iconHidden by remember { mutableStateOf(isLauncherIconHidden(this)) }
            var photoTestSummary by remember { mutableStateOf<String?>(null) }
            var fileTestSummary by remember { mutableStateOf<String?>(null) }
            var pendingPhotoPreflight by remember { mutableStateOf<PreflightExpectation?>(null) }
            var pendingFilePreflight by remember { mutableStateOf<PreflightExpectation?>(null) }
            var scopeApprovalGuidance by remember { mutableStateOf<ScopeApprovalGuidance?>(null) }
            var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
            var appsLoading by remember { mutableStateOf(true) }
            var availability by remember { mutableStateOf(probeAvailability(this)) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val lifecycleObserver = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        availability = probeAvailability(this@MainActivity)
                        val service = PickerApp.getService()
                        serviceSnapshot = buildSnapshot(service)
                        if (service != null) {
                            config = ConfigManager.loadFromApp(this@MainActivity)
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
                onDispose { lifecycleOwner.lifecycle.removeObserver(lifecycleObserver) }
            }

            LaunchedEffect(Unit) {
                installedApps = AppListLoader.loadInstalledApps(this@MainActivity)
                appsLoading = false
            }

            val photoTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                photoTestSummary = formatPickerResult(result.resultCode, result.data, pendingPhotoPreflight)
            }

            val fileTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                fileTestSummary = formatPickerResult(result.resultCode, result.data, pendingFilePreflight)
            }

            DisposableEffect(Unit) {
                val observer: (XposedService?) -> Unit = { service ->
                    serviceSnapshot = buildSnapshot(service)
                    if (service != null) {
                        config = ConfigManager.loadFromApp(this@MainActivity)
                    }
                }
                PickerApp.addServiceObserver(observer)
                onDispose { PickerApp.removeServiceObserver(observer) }
            }

            fun launchPhotoTest(kind: TestIntentKind, intent: Intent) {
                val preflight = computePreflightExpectation(
                    kind = kind,
                    config = config,
                    snapshot = serviceSnapshot,
                    availability = availability,
                    callerPackage = BuildConfig.MODULE_PACKAGE_NAME
                )
                pendingPhotoPreflight = preflight
                photoTestSummary = "${preflight.kind.label}：已发起\n预期：${preflight.expectedRoute}"
                launchSafe(photoTestLauncher, intent, preflight.kind.label) { errorMessage ->
                    photoTestSummary = errorMessage
                }
            }

            fun launchFileTest(kind: TestIntentKind, intent: Intent) {
                val preflight = computePreflightExpectation(
                    kind = kind,
                    config = config,
                    snapshot = serviceSnapshot,
                    availability = availability,
                    callerPackage = BuildConfig.MODULE_PACKAGE_NAME
                )
                pendingFilePreflight = preflight
                fileTestSummary = "${preflight.kind.label}：已发起\n预期：${preflight.expectedRoute}"
                launchSafe(fileTestLauncher, intent, preflight.kind.label) { errorMessage ->
                    fileTestSummary = errorMessage
                }
            }

            PickerTheme {
                MainScaffold(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    snapshot = serviceSnapshot,
                    isSelfHooked = ConfigManager.isSelfHooked(),
                    config = config,
                    availability = availability,
                    iconHidden = iconHidden,
                    installedApps = installedApps,
                    appsLoading = appsLoading,
                    photoTestSummary = photoTestSummary,
                    fileTestSummary = fileTestSummary,
                    scopeApprovalGuidance = scopeApprovalGuidance,
                    onDismissScopeGuidance = { scopeApprovalGuidance = null },
                    onConfigChange = { next, showToast ->
                        config = next
                        val synced = ConfigManager.saveFromApp(this, next)
                        if (showToast || !synced) {
                            val msg = if (synced) "配置已同步至 RemotePreferences" else "未连接 LSPosed，已暂存本地"
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRetryConnection = {
                        PickerApp.registerServiceListener()
                        val service = PickerApp.getService()
                        serviceSnapshot = buildSnapshot(service)
                        availability = probeAvailability(this)
                        if (service != null) {
                            config = ConfigManager.loadFromApp(this)
                            Toast.makeText(this, "已连接 LSPosed 服务", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "仍未检测到 LSPosed 服务，请在管理器中确认模块已启用", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRequestScopes = { packages ->
                        val service = PickerApp.getService()
                        if (service == null) {
                            Toast.makeText(this, "请先在 LSPosed 中启用模块", Toast.LENGTH_SHORT).show()
                        } else if (packages.isNotEmpty()) {
                            try {
                                service.requestScope(
                                    packages,
                                    object : XposedService.OnScopeEventListener {
                                        override fun onScopeRequestApproved(approved: List<String>) {
                                            runOnUiThread {
                                                serviceSnapshot = buildSnapshot(PickerApp.getService())
                                                buildScopeApprovalGuidance(approved)?.let {
                                                    scopeApprovalGuidance = it
                                                }
                                                Toast.makeText(this@MainActivity, "作用域已更新", Toast.LENGTH_SHORT).show()
                                            }
                                        }

                                        override fun onScopeRequestFailed(message: String) {
                                            runOnUiThread {
                                                Toast.makeText(this@MainActivity, "请求失败: $message", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            } catch (t: Throwable) {
                                Toast.makeText(this, "请求作用域失败: ${t.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onToggleHideIcon = { hidden ->
                        setLauncherIconHidden(this, hidden)
                        iconHidden = hidden
                        val msg = if (hidden) "已隐藏桌面图标" else "已恢复桌面图标"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    },
                    onTestPickImages = {
                        launchPhotoTest(
                            TestIntentKind.PICK_IMAGES,
                            Intent("android.provider.action.PICK_IMAGES")
                        )
                    },
                    onTestGetContentMedia = {
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        launchPhotoTest(TestIntentKind.GET_CONTENT_MEDIA, intent)
                    },
                    onTestActionPickMedia = {
                        val intent = Intent(Intent.ACTION_PICK).apply {
                            type = "image/*"
                        }
                        launchPhotoTest(TestIntentKind.ACTION_PICK_IMAGE, intent)
                    },
                    onTestOpenDocument = {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        launchFileTest(TestIntentKind.OPEN_DOCUMENT, intent)
                    },
                    onTestOpenTree = {
                        launchFileTest(
                            TestIntentKind.OPEN_DOCUMENT_TREE,
                            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        )
                    },
                    onTestCreateDocument = {
                        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TITLE, "test.txt")
                        }
                        launchFileTest(TestIntentKind.CREATE_DOCUMENT, intent)
                    },
                    onTestGetContentFile = {
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        launchFileTest(TestIntentKind.GET_CONTENT_FILE, intent)
                    }
                )
            }
        }
    }

    private fun launchSafe(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
        intent: Intent,
        testLabel: String? = null,
        onError: ((String) -> Unit)? = null
    ) {
        try {
            launcher.launch(intent)
        } catch (t: Throwable) {
            val friendlyMessage = formatLaunchError(t, testLabel)
            onError?.invoke(friendlyMessage)
            Toast.makeText(this, friendlyMessage, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val LAUNCHER_ALIAS = "io.github.marukon.fuckcolorosphotopicker.ui.LauncherAlias"

        private fun formatPickerResult(
            resultCode: Int,
            data: Intent?,
            preflight: PreflightExpectation?
        ): String {
            val clipCount = data?.clipData?.itemCount ?: 0
            val count = when {
                clipCount > 0 -> clipCount
                data?.data != null -> 1
                else -> 0
            }
            val primaryUri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            return formatPickerResultText(
                resultOk = resultCode == Activity.RESULT_OK,
                itemCount = count,
                uriAuthority = primaryUri?.authority,
                preflight = preflight
            )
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
    availability: TargetAvailability,
    iconHidden: Boolean,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    photoTestSummary: String?,
    fileTestSummary: String?,
    scopeApprovalGuidance: ScopeApprovalGuidance?,
    onDismissScopeGuidance: () -> Unit,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRetryConnection: () -> Unit,
    onRequestScopes: (List<String>) -> Unit,
    onToggleHideIcon: (Boolean) -> Unit,
    onTestPickImages: () -> Unit,
    onTestGetContentMedia: () -> Unit,
    onTestActionPickMedia: () -> Unit,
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
                            text = when (selectedTab) {
                                HomeTab.PHOTO -> "照片拦截"
                                HomeTab.FILE -> "文件拦截"
                                HomeTab.SETTINGS -> "模块设置"
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(
                            text = if (snapshot.connected) {
                                "API ${snapshot.apiVersion ?: 102}"
                            } else if (active) {
                                "连接中"
                            } else {
                                "未激活"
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
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (scopeApprovalGuidance != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ScopeApprovalReminderBanner(
                        guidance = scopeApprovalGuidance,
                        onDismiss = onDismissScopeGuidance
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (selectedTab) {
                    HomeTab.PHOTO -> PhotoInterceptionPage(
                        snapshot = snapshot,
                        isSelfHooked = isSelfHooked,
                        config = config,
                        availability = availability,
                        installedApps = installedApps,
                        appsLoading = appsLoading,
                        testSummary = photoTestSummary,
                        onConfigChange = onConfigChange,
                        onRetryConnection = onRetryConnection,
                        onRequestPhotoScope = {
                            onRequestScopes(listOf(ConfigManager.COLOROS_PHOTOPICKER_PKG))
                        },
                        onTestPickImages = onTestPickImages,
                        onTestGetContentMedia = onTestGetContentMedia,
                        onTestActionPickMedia = onTestActionPickMedia
                    )
                    HomeTab.FILE -> FileInterceptionPage(
                        snapshot = snapshot,
                        isSelfHooked = isSelfHooked,
                        config = config,
                        availability = availability,
                        testSummary = fileTestSummary,
                        onConfigChange = onConfigChange,
                        onRetryConnection = onRetryConnection,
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
                        iconHidden = iconHidden,
                        onConfigChange = onConfigChange,
                        onRetryConnection = onRetryConnection,
                        onRequestMissingScopes = {
                            val missing = buildList {
                                if (!snapshot.photoScopeReady) add(ConfigManager.COLOROS_PHOTOPICKER_PKG)
                                if (!snapshot.fileScopeReady) add(ConfigManager.COLOROS_FILEMANAGER_PKG)
                                if (!snapshot.systemScopeReady) add("android")
                            }
                            onRequestScopes(missing)
                        },
                        onToggleHideIcon = onToggleHideIcon
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoInterceptionPage(
    snapshot: ServiceSnapshot,
    isSelfHooked: Boolean,
    config: PickerConfig,
    availability: TargetAvailability,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    testSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRetryConnection: () -> Unit,
    onRequestPhotoScope: () -> Unit,
    onTestPickImages: () -> Unit,
    onTestGetContentMedia: () -> Unit,
    onTestActionPickMedia: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var onlyConfigured by remember { mutableStateOf(false) }
    var showSystemApps by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var pendingTargetConfirmation by remember { mutableStateOf<Pair<UnavailableTargetWarning, () -> Unit>?>(null) }

    val photoReadiness = snapshot.photoReadiness(isSelfHooked)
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
        if (photoReadiness != ScopeReadinessState.FULLY_READY) {
            item(key = "photo_scope_banner") {
                ScopeAlertBanner(
                    readiness = photoReadiness,
                    title = when (photoReadiness) {
                        ScopeReadinessState.CONNECTING -> "正在连接 LSPosed 服务"
                        ScopeReadinessState.DISCONNECTED -> "LSPosed 服务未连接"
                        else -> "未勾选照片选择器作用域"
                    },
                    subtitle = when (photoReadiness) {
                        ScopeReadinessState.CONNECTING -> "请稍候或点击重试以刷新连接状态"
                        ScopeReadinessState.DISCONNECTED -> "请在 LSPosed 启用模块并勾选以下 3 个作用域"
                        else -> "需勾选 com.android.photopicker 才能拦截照片选择"
                    },
                    actionLabel = if (snapshot.connected) "添加作用域" else "重试连接",
                    onAction = if (snapshot.connected) onRequestPhotoScope else onRetryConnection,
                    showDisconnectedChecklist = !snapshot.connected
                )
            }
        }

        item(key = "photo_default_title") {
            SectionTitle("全局默认照片选择器")
        }

        item(key = "photo_default_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PickerMode.entries.forEachIndexed { index, mode ->
                        val (badge, badgePositive) = availability.photoModeBadge(mode)
                        RadioOptionRow(
                            title = mode.label,
                            subtitle = mode.description,
                            selected = config.resolvedMode() == mode,
                            badge = badge,
                            badgePositive = badgePositive,
                            onSelect = {
                                val warning = checkPhotoModeAvailability(mode, availability)
                                if (warning != null) {
                                    pendingTargetConfirmation = warning to {
                                        onConfigChange(config.copy(mode = mode.name), true)
                                    }
                                } else {
                                    onConfigChange(config.copy(mode = mode.name), true)
                                }
                            }
                        )
                        if (index < PickerMode.entries.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        item(key = "photo_options_title") {
            SectionTitle("照片拦截选项")
        }

        item(key = "photo_options_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingSwitchRow(
                        title = "拦截传统内容选择",
                        subtitle = "接管图片与视频 GET_CONTENT 请求",
                        checked = config.interceptLegacyGetContent,
                        onCheckedChange = { checked ->
                            onConfigChange(config.copy(interceptLegacyGetContent = checked), false)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        title = "拦截旧版图库选择",
                        subtitle = "接管旧版 ACTION_PICK 选图请求",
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
                                text = "测试照片选择",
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
                                text = "测试图片内容",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onTestActionPickMedia,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "测试旧版图库 (ACTION_PICK)",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!config.interceptActionPick) {
                        Text(
                            text = "提示：未开启「拦截旧版图库选择」，ACTION_PICK 将按系统默认处理",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (testSummary != null) {
                        Text(
                            text = "最近测试：$testSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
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
                    SectionTitle("按应用配置")
                    StatusPill(
                        text = "已设 $configuredCount 个",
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
                            text = "清空规则",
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
                            text = "搜索应用名或包名",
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
                                text = "全部应用",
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
                                text = "仅已配置",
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
                                text = "系统应用",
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
                            text = if (onlyConfigured) "暂无单独配置的应用" else "未找到匹配的应用",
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
                            title = "跟随全局默认",
                            subtitle = "当前默认：${config.resolvedMode().shortLabel}",
                            selected = currentOverride == null,
                            onSelect = {
                                onConfigChange(config.withAppPhotoMode(targetApp.packageName, null), true)
                                editingApp = null
                            }
                        )
                        PickerMode.entries.forEach { mode ->
                            val (badge, badgePositive) = availability.photoModeBadge(mode)
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            RadioOptionRow(
                                title = mode.label,
                                subtitle = mode.description,
                                selected = currentOverride == mode,
                                badge = badge,
                                badgePositive = badgePositive,
                                onSelect = {
                                    val warning = checkPhotoModeAvailability(mode, availability)
                                    if (warning != null) {
                                        pendingTargetConfirmation = warning to {
                                            onConfigChange(config.withAppPhotoMode(targetApp.packageName, mode), true)
                                            editingApp = null
                                        }
                                    } else {
                                        onConfigChange(config.withAppPhotoMode(targetApp.packageName, mode), true)
                                        editingApp = null
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val pendingConfirmation = pendingTargetConfirmation
    if (pendingConfirmation != null) {
        UnavailableTargetDialog(
            warning = pendingConfirmation.first,
            onConfirm = {
                pendingConfirmation.second()
                pendingTargetConfirmation = null
            },
            onDismiss = { pendingTargetConfirmation = null }
        )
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
                text = overrideMode?.shortLabel ?: "跟随默认",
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
    isSelfHooked: Boolean,
    config: PickerConfig,
    availability: TargetAvailability,
    testSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRetryConnection: () -> Unit,
    onRequestFileScopes: () -> Unit,
    onTestOpenDocument: () -> Unit,
    onTestOpenTree: () -> Unit,
    onTestCreateDocument: () -> Unit,
    onTestGetContentFile: () -> Unit
) {
    val fileReadiness = snapshot.fileReadiness(isSelfHooked)
    var pendingTargetConfirmation by remember { mutableStateOf<Pair<UnavailableTargetWarning, () -> Unit>?>(null) }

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
                containerColor = readinessContainerColor(fileReadiness)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = readinessIcon(fileReadiness),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = when (fileReadiness) {
                                ScopeReadinessState.FULLY_READY -> "文件拦截已完全就绪"
                                ScopeReadinessState.PARTIAL_READY -> "文件拦截部分就绪"
                                ScopeReadinessState.MISSING_REQUIRED_SCOPE -> "缺少文件拦截作用域"
                                ScopeReadinessState.CONNECTING -> "正在连接 LSPosed 服务"
                                ScopeReadinessState.DISCONNECTED -> "LSPosed 服务未连接"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!snapshot.connected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onRetryConnection,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "重试连接",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (fileReadiness != ScopeReadinessState.FULLY_READY) {
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onRequestFileScopes,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "添加作用域",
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
                        text = if (snapshot.fileScopeReady) "文件管理：已勾选" else "文件管理：未勾选",
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.systemScopeReady) "系统框架：已勾选" else "系统框架：未勾选",
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = when (fileReadiness) {
                        ScopeReadinessState.FULLY_READY -> "文件管理与系统框架双层作用域均已就绪"
                        ScopeReadinessState.PARTIAL_READY -> if (snapshot.fileScopeReady) {
                            "当前仅应用层就绪；勾选系统框架并重启后可零闪烁恢复原生"
                        } else {
                            "已勾选系统框架；还需勾选文件管理作用域"
                        }
                        ScopeReadinessState.MISSING_REQUIRED_SCOPE -> "请勾选文件管理与系统框架作用域以启用拦截"
                        ScopeReadinessState.CONNECTING -> "正在等待 LSPosed 服务响应，可点击重试刷新"
                        ScopeReadinessState.DISCONNECTED -> "请在 LSPosed 启用模块并勾选必需作用域"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!snapshot.connected) {
                    DisconnectedScopeChecklist()
                }
            }
        }

        SectionTitle("文件选择器模式")

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                FilePickerMode.entries.forEachIndexed { index, mode ->
                    val (badge, badgePositive) = availability.fileModeBadge(mode)
                    RadioOptionRow(
                        title = mode.label,
                        subtitle = mode.description,
                        selected = config.resolvedFileMode() == mode,
                        badge = badge,
                        badgePositive = badgePositive,
                        onSelect = {
                            val warning = checkFileModeAvailability(mode, availability)
                            if (warning != null) {
                                pendingTargetConfirmation = warning to {
                                    onConfigChange(config.copy(filePickerMode = mode.name), true)
                                }
                            } else {
                                onConfigChange(config.copy(filePickerMode = mode.name), true)
                            }
                        }
                    )
                    if (index < FilePickerMode.entries.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }

        SectionTitle("文件选择测试")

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
                            text = "测试打开文件",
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
                            text = "测试选择目录",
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
                            text = "测试创建文件",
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
                            text = "测试通用文档",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (testSummary != null) {
                    Text(
                        text = "最近测试：$testSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    val pendingConfirmation = pendingTargetConfirmation
    if (pendingConfirmation != null) {
        UnavailableTargetDialog(
            warning = pendingConfirmation.first,
            onConfirm = {
                pendingConfirmation.second()
                pendingTargetConfirmation = null
            },
            onDismiss = { pendingTargetConfirmation = null }
        )
    }
}

@Composable
private fun SettingsPage(
    snapshot: ServiceSnapshot,
    isSelfHooked: Boolean,
    config: PickerConfig,
    iconHidden: Boolean,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRetryConnection: () -> Unit,
    onRequestMissingScopes: () -> Unit,
    onToggleHideIcon: (Boolean) -> Unit
) {
    val overallReadiness = snapshot.overallReadiness(isSelfHooked)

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
                containerColor = readinessContainerColor(overallReadiness)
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
                        imageVector = readinessIcon(overallReadiness),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = when (overallReadiness) {
                            ScopeReadinessState.FULLY_READY -> "模块已完全就绪"
                            ScopeReadinessState.PARTIAL_READY -> "部分作用域已就绪"
                            ScopeReadinessState.MISSING_REQUIRED_SCOPE -> "缺少必需作用域"
                            ScopeReadinessState.CONNECTING -> "正在连接 LSPosed 服务"
                            ScopeReadinessState.DISCONNECTED -> "LSPosed 服务未连接"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (snapshot.photoScopeReady) "照片：已勾" else "照片：未勾",
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.fileScopeReady) "文件：已勾" else "文件：未勾",
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = if (snapshot.systemScopeReady) "系统：已勾" else "系统：未勾",
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!snapshot.connected) {
                    FilledTonalButton(
                        onClick = onRetryConnection,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "重试连接",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DisconnectedScopeChecklist()
                } else if (overallReadiness != ScopeReadinessState.FULLY_READY) {
                    FilledTonalButton(
                        onClick = onRequestMissingScopes,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "一键请求缺失作用域",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        SectionTitle("常规设置")

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingSwitchRow(
                    title = "隐藏桌面图标",
                    subtitle = "隐藏后仍可在 LSPosed 管理器打开",
                    checked = iconHidden,
                    onCheckedChange = onToggleHideIcon
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitchRow(
                    title = "输出调试日志",
                    subtitle = "在 LSPosed 日志记录调用方与转发详情",
                    checked = config.debugLog,
                    onCheckedChange = { checked ->
                        onConfigChange(config.copy(debugLog = checked), false)
                    }
                )
            }
        }

        SectionTitle("关于模块")

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoRow("模块名称", "FuckColorOSPicker")
                InfoRow("版本号", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                InfoRow("包名", BuildConfig.MODULE_PACKAGE_NAME)
                InfoRow("配置机制", "LibXposed API 102 RemotePreferences")
                InfoRow("运行模式", "零后台 · 按需触发")
                snapshot.frameworkName?.takeIf { it.isNotBlank() }?.let { fw ->
                    InfoRow("宿主框架", "$fw (API ${snapshot.apiVersion ?: 102})")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun readinessContainerColor(readiness: ScopeReadinessState): Color = when (readiness) {
    ScopeReadinessState.FULLY_READY -> MaterialTheme.colorScheme.primaryContainer
    ScopeReadinessState.PARTIAL_READY,
    ScopeReadinessState.CONNECTING -> MaterialTheme.colorScheme.secondaryContainer
    ScopeReadinessState.DISCONNECTED,
    ScopeReadinessState.MISSING_REQUIRED_SCOPE -> MaterialTheme.colorScheme.errorContainer
}

private fun readinessIcon(readiness: ScopeReadinessState): ImageVector = when (readiness) {
    ScopeReadinessState.FULLY_READY -> Icons.Rounded.CheckCircle
    ScopeReadinessState.PARTIAL_READY,
    ScopeReadinessState.CONNECTING -> Icons.Rounded.WarningAmber
    ScopeReadinessState.DISCONNECTED,
    ScopeReadinessState.MISSING_REQUIRED_SCOPE -> Icons.Rounded.ErrorOutline
}

@Composable
private fun ScopeAlertBanner(
    readiness: ScopeReadinessState,
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit,
    showDisconnectedChecklist: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = readinessContainerColor(readiness)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = readinessIcon(readiness),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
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
                        maxLines = 2,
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
            if (showDisconnectedChecklist) {
                DisconnectedScopeChecklist()
            }
        }
    }
}

@Composable
private fun DisconnectedScopeChecklist() {
    var expanded by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (expanded) "必需作用域清单（共 3 项）" else "展开必需作用域清单（共 3 项）",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
        if (expanded) {
            REQUIRED_SCOPES.forEach { scope ->
                Text(
                    text = "• ${scope.packageName}（${scope.label} · ${scope.note}）",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ScopeApprovalReminderBanner(
    guidance: ScopeApprovalGuidance,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (guidance.requiresReboot) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = guidance.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "知道了",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Text(
                text = guidance.message,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UnavailableTargetDialog(
    warning: UnavailableTargetWarning,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null
            )
        },
        title = {
            Text(
                text = warning.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(text = warning.message)
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(text = "仍要保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "取消")
            }
        }
    )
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
