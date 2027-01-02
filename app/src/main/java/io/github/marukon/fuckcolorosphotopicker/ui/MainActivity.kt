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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.BackupImportResult
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTab(val label: String) {
    PHOTO("照片拦截"),
    FILE("文件拦截"),
    SETTINGS("设置")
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
            var serviceSnapshot by remember { mutableStateOf(buildSnapshot(PickerApp.getService())) }
            var config by remember { mutableStateOf(ConfigManager.loadFromApp(this)) }
            var iconHidden by remember { mutableStateOf(isLauncherIconHidden(this)) }
            var photoTestSummary by remember { mutableStateOf<String?>(null) }
            var fileTestSummary by remember { mutableStateOf<String?>(null) }
            var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
            var appsLoading by remember { mutableStateOf(true) }
            val availability = remember { probeAvailability(this) }

            LaunchedEffect(Unit) {
                installedApps = AppListLoader.loadInstalledApps(this@MainActivity)
                appsLoading = false
            }

            val photoTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                photoTestSummary = formatPickerResult(result.resultCode, result.data)
            }

            val fileTestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                fileTestSummary = formatPickerResult(result.resultCode, result.data)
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
                    onConfigChange = { next, showToast ->
                        config = next
                        val synced = ConfigManager.saveFromApp(this, next)
                        if (showToast || !synced) {
                            val msg = if (synced) "配置已同步至 RemotePreferences" else "未连接 LSPosed，已暂存本地"
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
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

    private fun launchSafe(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
        intent: Intent
    ) {
        try {
            launcher.launch(intent)
        } catch (t: Throwable) {
            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val LAUNCHER_ALIAS = "io.github.marukon.fuckcolorosphotopicker.ui.LauncherAlias"

        private fun formatPickerResult(resultCode: Int, data: Intent?): String {
            if (resultCode != Activity.RESULT_OK) return "已取消选择"
            val clipCount = data?.clipData?.itemCount ?: 0
            val count = when {
                clipCount > 0 -> clipCount
                data?.data != null -> 1
                else -> 0
            }
            return if (count > 0) "成功返回 $count 项" else "返回成功但无数据"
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
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestScopes: (List<String>) -> Unit,
    onToggleHideIcon: (Boolean) -> Unit,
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
                    installedApps = installedApps,
                    appsLoading = appsLoading,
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
                    onToggleHideIcon = onToggleHideIcon
                )
            }
        }
    }
}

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
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var showBatchSheet by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val configuredCount = config.perAppPhotoModes.size
    val filteredApps = remember(installedApps, searchQuery, onlyConfigured, showSystemApps, config.perAppPhotoModes) {
        filterAppsForRules(
            installedApps = installedApps,
            configuredPackages = config.perAppPhotoModes.keys,
            searchQuery = searchQuery,
            onlyConfigured = onlyConfigured,
            showSystemApps = showSystemApps
        )
    }
    val photoModeOptions = remember {
        PickerMode.entries.map { mode ->
            ModeOption(
                value = mode,
                label = mode.label,
                shortLabel = mode.shortLabel,
                description = mode.description
            )
        }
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
                    title = if (!snapshot.connected) "LSPosed 服务未连接" else "未勾选照片选择器作用域",
                    subtitle = if (!snapshot.connected) {
                        "请在 LSPosed 启用模块并勾选照片和视频"
                    } else {
                        "需勾选 com.android.photopicker 才能拦截"
                    },
                    actionLabel = if (snapshot.connected) "添加作用域" else null,
                    onAction = onRequestPhotoScope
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
                        val badge = when (mode) {
                            PickerMode.GOOGLE_PHOTOS -> if (availability.googlePhotosReady) "可用" else "未安装"
                            PickerMode.AOSP_PICKER -> if (availability.aospPickerReady) "可用" else "未检测到"
                            else -> null
                        }
                        val badgePositive = when (mode) {
                            PickerMode.GOOGLE_PHOTOS -> availability.googlePhotosReady
                            PickerMode.AOSP_PICKER -> availability.aospPickerReady
                            else -> true
                        }
                        RadioOptionRow(
                            title = mode.label,
                            subtitle = mode.description,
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
                    if (testSummary != null) {
                        Text(
                            text = "最近测试：$testSummary",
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

        perAppRulesSection(
            keyPrefix = "photo",
            configuredCount = configuredCount,
            appsLoading = appsLoading,
            hasInstalledApps = installedApps.isNotEmpty(),
            filteredApps = filteredApps,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            onlyConfigured = onlyConfigured,
            onOnlyConfiguredChange = { onlyConfigured = it },
            showSystemApps = showSystemApps,
            onShowSystemAppsChange = { showSystemApps = it },
            selectionMode = selectionMode,
            onToggleSelectionMode = {
                selectionMode = !selectionMode
                if (!selectionMode) {
                    selectedPackages = emptySet()
                }
            },
            selectedPackages = selectedPackages,
            onToggleSelectPackage = { pkg ->
                selectedPackages = if (pkg in selectedPackages) {
                    selectedPackages - pkg
                } else {
                    selectedPackages + pkg
                }
            },
            onToggleSelectAllVisible = {
                val visiblePkgs = filteredApps.map { it.packageName }.toSet()
                val allSelected = visiblePkgs.isNotEmpty() && visiblePkgs.all { it in selectedPackages }
                selectedPackages = if (allSelected) {
                    selectedPackages - visiblePkgs
                } else {
                    selectedPackages + visiblePkgs
                }
            },
            onClearSelection = { selectedPackages = emptySet() },
            onOpenBatchSheet = { showBatchSheet = true },
            onRequestClearRules = { showClearDialog = true },
            overrideShortLabelForApp = { pkg -> config.appOverrideMode(pkg)?.shortLabel },
            onClickApp = { app -> editingApp = app }
        )

        item(key = "photo_bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showClearDialog) {
        ClearRulesConfirmDialog(
            ruleTypeLabel = "照片拦截",
            ruleCount = configuredCount,
            onConfirm = {
                onConfigChange(config.copy(perAppPhotoModes = emptyMap()), true)
                showClearDialog = false
            },
            onDismiss = { showClearDialog = false }
        )
    }

    val targetApp = editingApp
    if (targetApp != null) {
        RuleModeBottomSheet(
            title = targetApp.label,
            subtitle = targetApp.packageName,
            defaultModeShortLabel = config.resolvedMode().shortLabel,
            options = photoModeOptions,
            currentSelection = config.appOverrideMode(targetApp.packageName),
            showCurrentSelection = true,
            onSelectDefault = {
                onConfigChange(config.withAppPhotoMode(targetApp.packageName, null), true)
                editingApp = null
            },
            onSelectOption = { mode ->
                onConfigChange(config.withAppPhotoMode(targetApp.packageName, mode), true)
                editingApp = null
            },
            onDismiss = { editingApp = null }
        )
    }

    if (showBatchSheet && selectedPackages.isNotEmpty()) {
        RuleModeBottomSheet(
            title = "批量设置照片规则（${selectedPackages.size} 个应用）",
            subtitle = "将统一应用到当前选中的所有应用",
            defaultModeShortLabel = config.resolvedMode().shortLabel,
            options = photoModeOptions,
            currentSelection = null,
            showCurrentSelection = false,
            onSelectDefault = {
                onConfigChange(config.withBatchPhotoMode(selectedPackages, null), true)
                showBatchSheet = false
                selectedPackages = emptySet()
                selectionMode = false
            },
            onSelectOption = { mode ->
                onConfigChange(config.withBatchPhotoMode(selectedPackages, mode), true)
                showBatchSheet = false
                selectedPackages = emptySet()
                selectionMode = false
            },
            onDismiss = { showBatchSheet = false }
        )
    }
}

@Composable
private fun FileInterceptionPage(
    snapshot: ServiceSnapshot,
    config: PickerConfig,
    availability: TargetAvailability,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    testSummary: String?,
    onConfigChange: (PickerConfig, Boolean) -> Unit,
    onRequestFileScopes: () -> Unit,
    onTestOpenDocument: () -> Unit,
    onTestOpenTree: () -> Unit,
    onTestCreateDocument: () -> Unit,
    onTestGetContentFile: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var onlyConfigured by remember { mutableStateOf(false) }
    var showSystemApps by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var showBatchSheet by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val configuredCount = config.perAppFileModes.size
    val filteredApps = remember(installedApps, searchQuery, onlyConfigured, showSystemApps, config.perAppFileModes) {
        filterAppsForRules(
            installedApps = installedApps,
            configuredPackages = config.perAppFileModes.keys,
            searchQuery = searchQuery,
            onlyConfigured = onlyConfigured,
            showSystemApps = showSystemApps
        )
    }
    val fileModeOptions = remember {
        FilePickerMode.entries.map { mode ->
            ModeOption(
                value = mode,
                label = mode.label,
                shortLabel = mode.shortLabel,
                description = mode.description
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "file_status_card") {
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
                                snapshot.connected && snapshot.fileScopeReady && snapshot.systemScopeReady -> "双层文件拦截已就绪"
                                snapshot.connected && snapshot.fileScopeReady -> "应用层文件拦截已就绪"
                                snapshot.connected -> "缺少文件拦截作用域"
                                else -> "LSPosed 服务未连接"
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
                        text = "应用层免重启生效；勾选系统框架重启后零闪烁恢复原生",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item(key = "file_mode_title") {
            SectionTitle("全局默认文件选择器")
        }

        item(key = "file_mode_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FilePickerMode.entries.forEachIndexed { index, mode ->
                        val badge = when (mode) {
                            FilePickerMode.AOSP_DOCUMENTSUI -> if (availability.documentsUiReady) "可用" else "未检测到"
                            else -> null
                        }
                        RadioOptionRow(
                            title = mode.label,
                            subtitle = mode.description,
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
        }

        item(key = "file_test_title") {
            SectionTitle("文件选择测试")
        }

        item(key = "file_test_card") {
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
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        perAppRulesSection(
            keyPrefix = "file",
            configuredCount = configuredCount,
            appsLoading = appsLoading,
            hasInstalledApps = installedApps.isNotEmpty(),
            filteredApps = filteredApps,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            onlyConfigured = onlyConfigured,
            onOnlyConfiguredChange = { onlyConfigured = it },
            showSystemApps = showSystemApps,
            onShowSystemAppsChange = { showSystemApps = it },
            selectionMode = selectionMode,
            onToggleSelectionMode = {
                selectionMode = !selectionMode
                if (!selectionMode) {
                    selectedPackages = emptySet()
                }
            },
            selectedPackages = selectedPackages,
            onToggleSelectPackage = { pkg ->
                selectedPackages = if (pkg in selectedPackages) {
                    selectedPackages - pkg
                } else {
                    selectedPackages + pkg
                }
            },
            onToggleSelectAllVisible = {
                val visiblePkgs = filteredApps.map { it.packageName }.toSet()
                val allSelected = visiblePkgs.isNotEmpty() && visiblePkgs.all { it in selectedPackages }
                selectedPackages = if (allSelected) {
                    selectedPackages - visiblePkgs
                } else {
                    selectedPackages + visiblePkgs
                }
            },
            onClearSelection = { selectedPackages = emptySet() },
            onOpenBatchSheet = { showBatchSheet = true },
            onRequestClearRules = { showClearDialog = true },
            overrideShortLabelForApp = { pkg -> config.appFileOverrideMode(pkg)?.shortLabel },
            onClickApp = { app -> editingApp = app }
        )

        item(key = "file_bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showClearDialog) {
        ClearRulesConfirmDialog(
            ruleTypeLabel = "文件拦截",
            ruleCount = configuredCount,
            onConfirm = {
                onConfigChange(config.copy(perAppFileModes = emptyMap()), true)
                showClearDialog = false
            },
            onDismiss = { showClearDialog = false }
        )
    }

    val targetApp = editingApp
    if (targetApp != null) {
        RuleModeBottomSheet(
            title = targetApp.label,
            subtitle = targetApp.packageName,
            defaultModeShortLabel = config.resolvedFileMode().shortLabel,
            options = fileModeOptions,
            currentSelection = config.appFileOverrideMode(targetApp.packageName),
            showCurrentSelection = true,
            onSelectDefault = {
                onConfigChange(config.withAppFileMode(targetApp.packageName, null), true)
                editingApp = null
            },
            onSelectOption = { mode ->
                onConfigChange(config.withAppFileMode(targetApp.packageName, mode), true)
                editingApp = null
            },
            onDismiss = { editingApp = null }
        )
    }

    if (showBatchSheet && selectedPackages.isNotEmpty()) {
        RuleModeBottomSheet(
            title = "批量设置文件规则（${selectedPackages.size} 个应用）",
            subtitle = "将统一应用到当前选中的所有应用",
            defaultModeShortLabel = config.resolvedFileMode().shortLabel,
            options = fileModeOptions,
            currentSelection = null,
            showCurrentSelection = false,
            onSelectDefault = {
                onConfigChange(config.withBatchFileMode(selectedPackages, null), true)
                showBatchSheet = false
                selectedPackages = emptySet()
                selectionMode = false
            },
            onSelectOption = { mode ->
                onConfigChange(config.withBatchFileMode(selectedPackages, mode), true)
                showBatchSheet = false
                selectedPackages = emptySet()
                selectionMode = false
            },
            onDismiss = { showBatchSheet = false }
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
    onRequestMissingScopes: () -> Unit,
    onToggleHideIcon: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val active = snapshot.connected || isSelfHooked
    val allScopesReady = snapshot.photoScopeReady && snapshot.fileScopeReady && snapshot.systemScopeReady
    var pendingImportConfig by remember { mutableStateOf<PickerConfig?>(null) }
    var importErrorMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = runCatching {
            val payload = ConfigManager.exportBackupJson(config)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: error("无法打开输出文件")
        }
        if (result.isSuccess) {
            Toast.makeText(context, "配置已导出", Toast.LENGTH_SHORT).show()
        } else {
            val msg = result.exceptionOrNull()?.message ?: "写入失败"
            Toast.makeText(context, "导出失败：$msg", Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val readResult = runCatching {
            readTextFromUriWithLimit(context, uri, maxBytes = 2 * 1024 * 1024)
        }
        if (readResult.isFailure) {
            importErrorMessage = readResult.exceptionOrNull()?.message ?: "无法读取所选文件"
            return@rememberLauncherForActivityResult
        }
        when (val parsed = ConfigManager.importBackupJson(readResult.getOrNull())) {
            is BackupImportResult.Success -> {
                pendingImportConfig = parsed.config
            }
            is BackupImportResult.Failure -> {
                importErrorMessage = parsed.reason
            }
        }
    }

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
                    snapshot.connected && allScopesReady -> MaterialTheme.colorScheme.primaryContainer
                    active -> MaterialTheme.colorScheme.secondaryContainer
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = when {
                            snapshot.connected && allScopesReady -> Icons.Rounded.CheckCircle
                            active -> Icons.Rounded.WarningAmber
                            else -> Icons.Rounded.ErrorOutline
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = when {
                            snapshot.connected && allScopesReady -> "模块运行正常"
                            snapshot.connected -> "服务已连接，部分作用域未勾选"
                            isSelfHooked -> "正在连接 LSPosed 服务"
                            else -> "模块未激活"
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

                if (snapshot.connected && !allScopesReady) {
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

        SectionTitle("备份与恢复")

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "通过系统存储框架导出或导入 JSON 配置文件（包含全局模式与全部按应用规则）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                            runCatching {
                                exportLauncher.launch("fuckcolorospicker-backup-$stamp.json")
                            }.onFailure { t ->
                                Toast.makeText(context, "无法打开导出窗口：${t.message}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "导出配置",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }.onFailure { t ->
                                Toast.makeText(context, "无法打开文件选择：${t.message}", Toast.LENGTH_SHORT).show()
                            }
                        },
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
                            text = "导入配置",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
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

    val preview = pendingImportConfig
    if (preview != null) {
        AlertDialog(
            onDismissRequest = { pendingImportConfig = null },
            title = { Text(text = "确认导入配置") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "即将覆盖当前模块配置并同步至 RemotePreferences：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    InfoRow("全局照片模式", preview.resolvedMode().label)
                    InfoRow("全局文件模式", preview.resolvedFileMode().label)
                    InfoRow("照片应用规则", "${preview.perAppPhotoModes.size} 条")
                    InfoRow("文件应用规则", "${preview.perAppFileModes.size} 条")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfigChange(preview, true)
                        pendingImportConfig = null
                    }
                ) {
                    Text(text = "确认导入")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportConfig = null }) {
                    Text(text = "取消")
                }
            }
        )
    }

    val errorMsg = importErrorMessage
    if (errorMsg != null) {
        AlertDialog(
            onDismissRequest = { importErrorMessage = null },
            title = { Text(text = "导入失败") },
            text = { Text(text = "$errorMsg\n\n当前配置未被修改。") },
            confirmButton = {
                TextButton(onClick = { importErrorMessage = null }) {
                    Text(text = "知道了")
                }
            }
        )
    }
}

private fun readTextFromUriWithLimit(context: Context, uri: Uri, maxBytes: Int): String {
    val input = context.contentResolver.openInputStream(uri) ?: error("无法打开所选文件")
    input.use { stream ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                error("备份文件过大，已取消读取")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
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
