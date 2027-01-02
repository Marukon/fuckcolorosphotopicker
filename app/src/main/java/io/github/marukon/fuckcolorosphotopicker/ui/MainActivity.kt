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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF059669),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF065F46),
    surface = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFFE2E8F0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93C5FD),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF064E3B),
    secondaryContainer = Color(0xFF065F46),
    onSecondaryContainer = Color(0xFFD1FAE5),
    surface = Color(0xFF0B1120),
    surfaceContainer = Color(0xFF111827),
    surfaceContainerLow = Color(0xFF111827),
    surfaceContainerHigh = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF1F2937)
)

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
            var serviceSnapshot by remember { mutableStateOf(buildSnapshot(PickerApp.getService())) }
            var config by remember { mutableStateOf(ConfigManager.loadFromApp(this)) }
            var iconHidden by remember { mutableStateOf(isLauncherIconHidden(this)) }
            var lastTestSummary by remember { mutableStateOf<String?>(null) }
            val availability = remember { probeAvailability(this) }

            val testPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    val data = result.data
                    val clipCount = data?.clipData?.itemCount ?: 0
                    val count = when {
                        clipCount > 0 -> clipCount
                        data?.data != null -> 1
                        else -> 0
                    }
                    lastTestSummary = if (count > 0) "成功返回 $count 项" else "返回成功但无数据"
                } else {
                    lastTestSummary = "已取消选择"
                }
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

            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
                MainScreen(
                    snapshot = serviceSnapshot,
                    isSelfHooked = ConfigManager.isSelfHooked(),
                    config = config,
                    availability = availability,
                    iconHidden = iconHidden,
                    lastTestSummary = lastTestSummary,
                    onConfigChange = { next ->
                        config = next
                        val synced = ConfigManager.saveFromApp(this, next)
                        val msg = if (synced) "配置已实时同步" else "未连接服务，已暂存本地"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    },
                    onRequestScope = {
                        val service = PickerApp.getService()
                        if (service == null) {
                            Toast.makeText(this, "请先在 LSPosed 中启用模块", Toast.LENGTH_SHORT).show()
                        } else {
                            val missing = buildList {
                                if (!serviceSnapshot.photoScopeReady) add(ConfigManager.COLOROS_PHOTOPICKER_PKG)
                                if (!serviceSnapshot.fileScopeReady) add(ConfigManager.COLOROS_FILEMANAGER_PKG)
                                if (!serviceSnapshot.systemScopeReady) add("android")
                            }
                            if (missing.isEmpty()) return@MainScreen
                            try {
                                service.requestScope(
                                    missing,
                                    object : XposedService.OnScopeEventListener {
                                        override fun onScopeRequestApproved(approved: List<String>) {
                                            runOnUiThread {
                                                serviceSnapshot = buildSnapshot(PickerApp.getService())
                                                Toast.makeText(this@MainActivity, "作用域已添加", Toast.LENGTH_SHORT).show()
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
                        try {
                            testPickerLauncher.launch(Intent("android.provider.action.PICK_IMAGES"))
                        } catch (t: Throwable) {
                            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onTestOpenDocument = {
                        try {
                            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                            }
                            testPickerLauncher.launch(intent)
                        } catch (t: Throwable) {
                            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onTestGetContent = {
                        try {
                            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "image/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                            testPickerLauncher.launch(intent)
                        } catch (t: Throwable) {
                            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onTestOpenTree = {
                        try {
                            testPickerLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
                        } catch (t: Throwable) {
                            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
    }

    companion object {
        private const val LAUNCHER_ALIAS = "io.github.marukon.fuckcolorosphotopicker.ui.LauncherAlias"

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
private fun MainScreen(
    snapshot: ServiceSnapshot,
    isSelfHooked: Boolean,
    config: PickerConfig,
    availability: TargetAvailability,
    iconHidden: Boolean,
    lastTestSummary: String?,
    onConfigChange: (PickerConfig) -> Unit,
    onRequestScope: () -> Unit,
    onToggleHideIcon: (Boolean) -> Unit,
    onTestPickImages: () -> Unit,
    onTestOpenDocument: () -> Unit,
    onTestGetContent: () -> Unit,
    onTestOpenTree: () -> Unit
) {
    val active = snapshot.connected || isSelfHooked
    val fullyReady = snapshot.connected && snapshot.allCoreScopesReady
    val cardContainer = when {
        fullyReady -> MaterialTheme.colorScheme.primaryContainer
        active -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val cardContent = when {
        fullyReady -> MaterialTheme.colorScheme.onPrimaryContainer
        active -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "选择器重定向",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(
                            text = "v${BuildConfig.VERSION_NAME}",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = cardContainer,
                    contentColor = cardContent
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                fullyReady -> Icons.Rounded.CheckCircle
                                active -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.ErrorOutline
                            },
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = when {
                                fullyReady -> "模块已就绪"
                                snapshot.connected -> "待完善作用域"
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
                        val apiBadge = snapshot.apiVersion?.let { "API $it" } ?: "API 102"
                        StatusPill(
                            text = apiBadge,
                            containerColor = cardContent.copy(alpha = 0.14f),
                            contentColor = cardContent
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val sub = when {
                            fullyReady && snapshot.systemScopeReady -> {
                                val fw = snapshot.frameworkName?.takeIf { it.isNotBlank() } ?: "LSPosed"
                                "$fw · 照片/文件/系统框架已就绪"
                            }
                            fullyReady -> {
                                val fw = snapshot.frameworkName?.takeIf { it.isNotBlank() } ?: "LSPosed"
                                "$fw · 照片与文件作用域已就绪"
                            }
                            snapshot.connected -> "缺少照片选择器或文件管理作用域"
                            else -> "请在 LSPosed 中启用并勾选作用域"
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (snapshot.connected && (!snapshot.allCoreScopesReady || !snapshot.systemScopeReady)) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onRequestScope,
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
                }
            }

            SectionTitle("照片选择器")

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

            SectionTitle("文件选择器")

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

            SectionTitle("拦截范围")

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
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        title = "输出调试日志",
                        subtitle = "在 LSPosed 日志记录拦截与转发详情",
                        checked = config.debugLog,
                        onCheckedChange = { checked ->
                            onConfigChange(config.copy(debugLog = checked))
                        }
                    )
                }
            }

            SectionTitle("外观与入口")

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                SettingSwitchRow(
                    title = "隐藏桌面图标",
                    subtitle = "隐藏后仍可在 LSPosed 管理器打开",
                    checked = iconHidden,
                    onCheckedChange = onToggleHideIcon
                )
            }

            SectionTitle("效果测试")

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
                        Button(
                            onClick = onTestOpenDocument,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "测试文件选择",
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
                            onClick = onTestGetContent,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "测试内容选择",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onTestOpenTree,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "测试目录选择",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (lastTestSummary != null) {
                        Text(
                            text = "最近测试：$lastTestSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    badge: String?,
    badgePositive: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badge != null) {
                    StatusPill(
                        text = badge,
                        containerColor = if (badgePositive) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        contentColor = if (badgePositive) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
