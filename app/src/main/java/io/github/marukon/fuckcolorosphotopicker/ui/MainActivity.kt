package io.github.marukon.fuckcolorosphotopicker.ui

import android.app.Activity
import android.content.Intent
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SyncProblem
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncState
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
            val viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory(application))
            var selectedTab by remember { mutableStateOf(HomeTab.PHOTO) }
            val serviceSnapshot by viewModel.serviceSnapshot.collectAsStateWithLifecycle()
            val config by viewModel.config.collectAsStateWithLifecycle()
            val syncState by viewModel.syncState.collectAsStateWithLifecycle()
            val availability by viewModel.targetAvailability.collectAsStateWithLifecycle()
            val iconHidden by viewModel.iconHidden.collectAsStateWithLifecycle()
            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
            val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
            var photoTestSummary by remember { mutableStateOf<String?>(null) }
            var fileTestSummary by remember { mutableStateOf<String?>(null) }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeRefresh()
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

            PickerTheme {
                MainScaffold(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    snapshot = serviceSnapshot,
                    isSelfHooked = ConfigManager.isSelfHooked(),
                    config = config,
                    syncState = syncState,
                    availability = availability,
                    iconHidden = iconHidden,
                    installedApps = installedApps,
                    appsLoading = appsLoading,
                    photoTestSummary = photoTestSummary,
                    fileTestSummary = fileTestSummary,
                    onConfigChange = { next ->
                        viewModel.updateConfig(next)
                    },
                    onRetrySync = {
                        viewModel.retrySync()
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
                                            viewModel.refreshServiceSnapshot()
                                            runOnUiThread {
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
                        viewModel.setLauncherIconHidden(hidden)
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
    syncState: ConfigSyncState,
    availability: TargetAvailability,
    iconHidden: Boolean,
    installedApps: List<InstalledAppItem>,
    appsLoading: Boolean,
    photoTestSummary: String?,
    fileTestSummary: String?,
    onConfigChange: (PickerConfig) -> Unit,
    onRetrySync: () -> Unit,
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (syncState !is ConfigSyncState.Synced) {
                SyncStatusBanner(
                    syncState = syncState,
                    onRetrySync = onRetrySync,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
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
    onConfigChange: (PickerConfig) -> Unit,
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
                            onSelect = { onConfigChange(config.copy(mode = mode.name)) }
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
                            onConfigChange(config.copy(interceptLegacyGetContent = checked))
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        title = "拦截旧版图库选择",
                        subtitle = "接管旧版 ACTION_PICK 选图请求",
                        checked = config.interceptActionPick,
                        onCheckedChange = { checked ->
                            onConfigChange(config.copy(interceptActionPick = checked))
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
                        onClick = { onConfigChange(config.copy(perAppPhotoModes = emptyMap())) },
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
                                onConfigChange(config.withAppPhotoMode(targetApp.packageName, null))
                                editingApp = null
                            }
                        )
                        PickerMode.entries.forEach { mode ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            RadioOptionRow(
                                title = mode.label,
                                subtitle = mode.description,
                                selected = currentOverride == mode,
                                onSelect = {
                                    onConfigChange(config.withAppPhotoMode(targetApp.packageName, mode))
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
    config: PickerConfig,
    availability: TargetAvailability,
    testSummary: String?,
    onConfigChange: (PickerConfig) -> Unit,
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

        SectionTitle("文件选择器模式")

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
                        onSelect = { onConfigChange(config.copy(filePickerMode = mode.name)) }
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
    iconHidden: Boolean,
    onConfigChange: (PickerConfig) -> Unit,
    onRequestMissingScopes: () -> Unit,
    onToggleHideIcon: (Boolean) -> Unit
) {
    val active = snapshot.connected || isSelfHooked
    val allScopesReady = snapshot.photoScopeReady && snapshot.fileScopeReady && snapshot.systemScopeReady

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
                        onConfigChange(config.copy(debugLog = checked))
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
private fun SyncStatusBanner(
    syncState: ConfigSyncState,
    onRetrySync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isError = syncState is ConfigSyncState.SyncError
    val isSyncing = syncState is ConfigSyncState.Syncing
    val containerColor = when (syncState) {
        is ConfigSyncState.SyncError -> MaterialTheme.colorScheme.errorContainer
        is ConfigSyncState.PendingLocal -> MaterialTheme.colorScheme.tertiaryContainer
        is ConfigSyncState.Syncing -> MaterialTheme.colorScheme.primaryContainer
        is ConfigSyncState.Synced -> return
    }
    val title = when (syncState) {
        is ConfigSyncState.SyncError -> "配置同步失败"
        is ConfigSyncState.PendingLocal -> "存在未同步的本地配置"
        is ConfigSyncState.Syncing -> "正在同步配置"
        is ConfigSyncState.Synced -> return
    }
    val subtitle = when (syncState) {
        is ConfigSyncState.SyncError -> syncState.message?.takeIf { it.isNotBlank() }
            ?: "写入 RemotePreferences 失败，已保留本地配置"
        is ConfigSyncState.PendingLocal -> "已暂存本地，连接 LSPosed 后自动同步"
        is ConfigSyncState.Syncing -> "正在将配置写入 RemotePreferences…"
        is ConfigSyncState.Synced -> return
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SyncProblem,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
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
            if (!isSyncing) {
                FilledTonalButton(
                    onClick = onRetrySync,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isError) "重试" else "立即重试",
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
