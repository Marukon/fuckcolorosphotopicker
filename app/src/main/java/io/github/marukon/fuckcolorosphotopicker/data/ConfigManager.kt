package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.content.SharedPreferences
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

enum class PickerMode(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    GOOGLE_PHOTOS("Google 相册", "Google 相册", "使用 Google 相册挑选本地与云端媒体"),
    AOSP_PICKER("Android 原生照片选择", "原生照片选择", "使用 MediaProvider 原生照片选择器"),
    ASK_EVERY_TIME("每次弹窗选择", "弹窗选择", "弹出系统应用列表自由挑选图库"),
    DISABLED("保持系统默认", "系统默认", "不重定向，保留系统原照片选择器")
}

enum class FilePickerMode(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    AOSP_DOCUMENTSUI("Android 原生文件选择", "原生文件选择", "恢复系统 DocumentsUI 原生文件选择"),
    ASK_EVERY_TIME("每次弹窗选择", "弹窗选择", "弹出系统列表自由挑选文件管理器"),
    DISABLED("保持系统默认", "系统默认", "不重定向，保留 ColorOS 文件选择")
}

@Serializable
data class PickerConfig(
    val mode: String = PickerMode.GOOGLE_PHOTOS.name,
    val filePickerMode: String = FilePickerMode.AOSP_DOCUMENTSUI.name,
    val interceptLegacyGetContent: Boolean = true,
    val interceptActionPick: Boolean = false,
    val debugLog: Boolean = false,
    val perAppPhotoModes: Map<String, String> = emptyMap(),
    val perAppFileModes: Map<String, String> = emptyMap()
) {
    fun resolvedMode(): PickerMode {
        return resolvePhotoModeName(mode) ?: PickerMode.GOOGLE_PHOTOS
    }

    fun resolvedModeForApp(callerPackage: String?): PickerMode {
        if (!callerPackage.isNullOrBlank()) {
            val overrideName = perAppPhotoModes[callerPackage]
            if (overrideName != null) {
                resolvePhotoModeName(overrideName)?.let { return it }
            }
        }
        return resolvedMode()
    }

    fun appOverrideMode(packageName: String): PickerMode? {
        val raw = perAppPhotoModes[packageName] ?: return null
        return resolvePhotoModeName(raw)
    }

    fun withAppPhotoMode(packageName: String, mode: PickerMode?): PickerConfig {
        val updated = perAppPhotoModes.toMutableMap()
        if (mode == null) {
            updated.remove(packageName)
        } else {
            updated[packageName] = mode.name
        }
        return copy(perAppPhotoModes = updated)
    }

    fun withBatchPhotoMode(packageNames: Collection<String>, mode: PickerMode?): PickerConfig {
        if (packageNames.isEmpty()) return this
        val updated = perAppPhotoModes.toMutableMap()
        for (pkg in packageNames) {
            val normalizedPkg = pkg.trim()
            if (normalizedPkg.isEmpty()) continue
            if (mode == null) {
                updated.remove(normalizedPkg)
            } else {
                updated[normalizedPkg] = mode.name
            }
        }
        return copy(perAppPhotoModes = updated)
    }

    fun resolvedFileMode(): FilePickerMode {
        return resolveFileModeName(filePickerMode) ?: FilePickerMode.AOSP_DOCUMENTSUI
    }

    fun resolvedFileModeForApp(callerPackage: String?): FilePickerMode {
        if (!callerPackage.isNullOrBlank()) {
            val overrideName = perAppFileModes[callerPackage]
            if (overrideName != null) {
                resolveFileModeName(overrideName)?.let { return it }
            }
        }
        return resolvedFileMode()
    }

    fun appFileOverrideMode(packageName: String): FilePickerMode? {
        val raw = perAppFileModes[packageName] ?: return null
        return resolveFileModeName(raw)
    }

    fun withAppFileMode(packageName: String, mode: FilePickerMode?): PickerConfig {
        val updated = perAppFileModes.toMutableMap()
        if (mode == null) {
            updated.remove(packageName)
        } else {
            updated[packageName] = mode.name
        }
        return copy(perAppFileModes = updated)
    }

    fun withBatchFileMode(packageNames: Collection<String>, mode: FilePickerMode?): PickerConfig {
        if (packageNames.isEmpty()) return this
        val updated = perAppFileModes.toMutableMap()
        for (pkg in packageNames) {
            val normalizedPkg = pkg.trim()
            if (normalizedPkg.isEmpty()) continue
            if (mode == null) {
                updated.remove(normalizedPkg)
            } else {
                updated[normalizedPkg] = mode.name
            }
        }
        return copy(perAppFileModes = updated)
    }

    fun hasNonDocumentsUiFileOverrides(): Boolean {
        return perAppFileModes.values.any { raw ->
            val resolved = resolveFileModeName(raw)
            resolved != null && resolved != FilePickerMode.AOSP_DOCUMENTSUI
        }
    }

    fun sanitized(): PickerConfig {
        val cleanPhotoModes = buildMap {
            for ((pkg, rawMode) in perAppPhotoModes) {
                val trimmedPkg = pkg.trim()
                val resolved = resolvePhotoModeName(rawMode)
                if (trimmedPkg.isNotEmpty() && resolved != null) {
                    put(trimmedPkg, resolved.name)
                }
            }
        }
        val cleanFileModes = buildMap {
            for ((pkg, rawMode) in perAppFileModes) {
                val trimmedPkg = pkg.trim()
                val resolved = resolveFileModeName(rawMode)
                if (trimmedPkg.isNotEmpty() && resolved != null) {
                    put(trimmedPkg, resolved.name)
                }
            }
        }
        return copy(
            mode = resolvedMode().name,
            filePickerMode = resolvedFileMode().name,
            perAppPhotoModes = cleanPhotoModes,
            perAppFileModes = cleanFileModes
        )
    }

    companion object {
        fun resolvePhotoModeName(raw: String?): PickerMode? {
            if (raw.isNullOrBlank()) return null
            if (raw == "LOG_ONLY") return PickerMode.DISABLED
            return PickerMode.entries.firstOrNull { it.name == raw }
        }

        fun resolveFileModeName(raw: String?): FilePickerMode? {
            if (raw.isNullOrBlank()) return null
            return FilePickerMode.entries.firstOrNull { it.name == raw }
        }
    }
}

@Serializable
data class ConfigBackup(
    val schemaVersion: Int = ConfigManager.BACKUP_SCHEMA_VERSION,
    val exportedAt: Long = 0L,
    val config: PickerConfig
)

sealed interface BackupImportResult {
    data class Success(val config: PickerConfig, val schemaVersion: Int) : BackupImportResult
    data class Failure(val reason: String) : BackupImportResult
}

object ConfigManager {
    const val REMOTE_PREFS_GROUP = "config"
    const val KEY_JSON = "config_json"

    const val GOOGLE_PHOTOS_PKG = "com.google.android.apps.photos"
    const val GOOGLE_PHOTOS_PICKER_CLS = "com.google.android.apps.photos.picker.external.ExternalPickerActivity"

    const val COLOROS_PHOTOPICKER_PKG = "com.android.photopicker"
    const val COLOROS_GALLERY_PKG = "com.coloros.gallery3d"

    const val COLOROS_FILEMANAGER_PKG = "com.coloros.filemanager"
    const val COLOROS_FILEMANAGER_PICKER_CLS = "com.oplus.filemanager.picker.PickerActivity"

    const val AOSP_MEDIA_MODULE_PKG = "com.android.providers.media.module"
    const val AOSP_PICKER_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerActivity"
    const val AOSP_GET_CONTENT_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerGetContentActivity"

    const val AOSP_DOCUMENTSUI_PKG = "com.android.documentsui"
    const val GOOGLE_DOCUMENTSUI_PKG = "com.google.android.documentsui"
    const val DOCUMENTSUI_PICK_ACTIVITY_CLS = "com.android.documentsui.picker.PickActivity"

    const val BACKUP_SCHEMA_VERSION = 1
    private const val LOCAL_PREFS_NAME = "picker_config_cache"

    private val KNOWN_CONFIG_KEYS = setOf(
        "mode",
        "filePickerMode",
        "interceptLegacyGetContent",
        "interceptActionPick",
        "debugLog",
        "perAppPhotoModes",
        "perAppFileModes"
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Volatile
    private var cachedRaw: String? = null

    @Volatile
    private var cachedConfig: PickerConfig = PickerConfig()

    @JvmStatic
    fun isSelfHooked(): Boolean = false

    fun loadFromApp(context: Context): PickerConfig {
        val remotePrefs = try {
            PickerApp.getService()?.getRemotePreferences(REMOTE_PREFS_GROUP)
        } catch (_: Throwable) {
            null
        }
        val raw = remotePrefs?.getString(KEY_JSON, null)
            ?: context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null)
        return decode(raw)
    }

    fun saveFromApp(context: Context, config: PickerConfig): Boolean {
        val encoded = json.encodeToString(PickerConfig.serializer(), config)
        context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, encoded)
            .apply()

        val service = PickerApp.getService() ?: return false
        return try {
            val remotePrefs = service.getRemotePreferences(REMOTE_PREFS_GROUP)
            remotePrefs.edit()
                .putString(KEY_JSON, encoded)
                .commit()
        } catch (_: Throwable) {
            false
        }
    }

    fun readFromRemotePrefs(prefs: SharedPreferences?): PickerConfig {
        if (prefs == null) return PickerConfig()
        val raw = try {
            prefs.getString(KEY_JSON, null)
        } catch (_: Throwable) {
            null
        }
        if (raw == cachedRaw) {
            return cachedConfig
        }
        val parsed = decode(raw)
        cachedRaw = raw
        cachedConfig = parsed
        return parsed
    }

    fun decode(raw: String?): PickerConfig {
        if (raw.isNullOrBlank()) return PickerConfig()
        return try {
            json.decodeFromString(PickerConfig.serializer(), raw)
        } catch (_: Throwable) {
            PickerConfig()
        }
    }

    fun exportBackupJson(
        config: PickerConfig,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val payload = ConfigBackup(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAt = exportedAt,
            config = config.sanitized()
        )
        return prettyJson.encodeToString(ConfigBackup.serializer(), payload)
    }

    fun importBackupJson(raw: String?): BackupImportResult {
        if (raw.isNullOrBlank()) {
            return BackupImportResult.Failure("备份文件为空")
        }
        val root = try {
            json.parseToJsonElement(raw)
        } catch (t: Throwable) {
            return BackupImportResult.Failure("JSON 格式无效：${t.message ?: "解析失败"}")
        }
        if (root !is JsonObject) {
            return BackupImportResult.Failure("无效的备份结构：根节点必须为 JSON 对象")
        }

        val configElement = root["config"]
        if (configElement != null) {
            val versionElement = root["schemaVersion"]
            val schemaVersion = if (versionElement != null) {
                val primitive = versionElement as? JsonPrimitive
                val parsed = if (primitive != null && !primitive.isString) primitive.intOrNull else null
                if (parsed == null) {
                    return BackupImportResult.Failure("备份版本号格式无效")
                }
                if (parsed < 1 || parsed > BACKUP_SCHEMA_VERSION) {
                    return BackupImportResult.Failure("不支持的备份版本：v$parsed（当前支持 v1..v$BACKUP_SCHEMA_VERSION）")
                }
                parsed
            } else {
                1
            }

            if (configElement !is JsonObject) {
                return BackupImportResult.Failure("备份中的 config 字段必须为 JSON 对象")
            }

            return try {
                val decoded = json.decodeFromJsonElement(PickerConfig.serializer(), configElement)
                BackupImportResult.Success(config = decoded.sanitized(), schemaVersion = schemaVersion)
            } catch (t: Throwable) {
                BackupImportResult.Failure("配置字段解析失败：${t.message ?: "格式错误"}")
            }
        }

        val hasKnownKey = root.keys.any { it in KNOWN_CONFIG_KEYS }
        if (!hasKnownKey) {
            return BackupImportResult.Failure("文件不包含有效的模块配置字段")
        }

        return try {
            val decoded = json.decodeFromJsonElement(PickerConfig.serializer(), root)
            BackupImportResult.Success(config = decoded.sanitized(), schemaVersion = 1)
        } catch (t: Throwable) {
            BackupImportResult.Failure("配置字段解析失败：${t.message ?: "格式错误"}")
        }
    }
}
