package io.github.marukon.fuckcolorosphotopicker.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.libxposed.service.XposedService
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PickerApp.registerServiceListener()

        setContent {
            var serviceConnected by remember { mutableStateOf(PickerApp.isServiceConnected()) }
            var config by remember { mutableStateOf(ConfigManager.loadFromApp(this)) }

            DisposableEffect(Unit) {
                val observer: (XposedService?) -> Unit = { service ->
                    serviceConnected = service != null
                    if (service != null) {
                        config = ConfigManager.loadFromApp(this@MainActivity)
                    }
                }
                PickerApp.addServiceObserver(observer)
                onDispose { PickerApp.removeServiceObserver(observer) }
            }

            MaterialTheme {
                MainScreen(
                    serviceConnected = serviceConnected,
                    isSelfHooked = ConfigManager.isSelfHooked(),
                    config = config,
                    onConfigChange = { next ->
                        config = next
                        val synced = ConfigManager.saveFromApp(this, next)
                        val msg = if (synced) {
                            "已通过 LSPosed API 102 远程配置保存"
                        } else {
                            "未连接到 LSPosed 服务，已暂存本地"
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    },
                    onTestPickImages = {
                        try {
                            startActivity(Intent("android.provider.action.PICK_IMAGES"))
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
                            startActivity(intent)
                        } catch (t: Throwable) {
                            Toast.makeText(this, "启动失败: ${t.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(
    serviceConnected: Boolean,
    isSelfHooked: Boolean,
    config: PickerConfig,
    onConfigChange: (PickerConfig) -> Unit,
    onTestPickImages: () -> Unit,
    onTestGetContent: () -> Unit
) {
    val active = serviceConnected || isSelfHooked

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("FuckColorOSPhotoPicker") }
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
                colors = CardDefaults.cardColors(
                    containerColor = if (active) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = when {
                            serviceConnected -> "LSPosed 服务：已连接 (RemotePreferences)"
                            isSelfHooked -> "模块状态：已激活（正在连接 LSPosed 服务…）"
                            else -> "LSPosed 服务：未连接"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "无需任何额外权限、零后台。只需在 LSPosed 中勾选「照片和视频 (com.android.photopicker)」与本模块。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Text("重定向模式", style = MaterialTheme.typography.titleSmall)

            PickerMode.entries.forEach { mode ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onConfigChange(config.copy(mode = mode.name))
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.resolvedMode() == mode,
                            onClick = {
                                onConfigChange(config.copy(mode = mode.name))
                            }
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                            Text(mode.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("同时拦截 ACTION_GET_CONTENT (图片)", modifier = Modifier.weight(1f))
                        Switch(
                            checked = config.interceptLegacyGetContent,
                            onCheckedChange = { checked ->
                                onConfigChange(config.copy(interceptLegacyGetContent = checked))
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("同时拦截 ACTION_PICK (图片)", modifier = Modifier.weight(1f))
                        Switch(
                            checked = config.interceptActionPick,
                            onCheckedChange = { checked ->
                                onConfigChange(config.copy(interceptActionPick = checked))
                            }
                        )
                    }
                }
            }

            Text("快捷测试", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onTestPickImages, modifier = Modifier.weight(1f)) {
                    Text("测试 PICK_IMAGES")
                }
                OutlinedButton(onClick = onTestGetContent, modifier = Modifier.weight(1f)) {
                    Text("测试 GET_CONTENT")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
