package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.content.SharedPreferences
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
    val perAppPhotoModes: Map<String, String> = emptyMap()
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

    fun resolvedFileMode(): FilePickerMode {
        return FilePickerMode.entries.firstOrNull { it.name == filePickerMode }
            ?: FilePickerMode.AOSP_DOCUMENTSUI
    }

    companion object {
        fun resolvePhotoModeName(raw: String?): PickerMode? {
            if (raw.isNullOrBlank()) return null
            if (raw == "LOG_ONLY") return PickerMode.DISABLED
            return PickerMode.entries.firstOrNull { it.name == raw }
        }
    }
}

object ConfigManager {
    const val REMOTE_PREFS_GROUP = "config"
    const val KEY_JSON = "config_json"
    const val KEY_PENDING_SYNC = "pending_sync"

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

    internal const val LOCAL_PREFS_NAME = "picker_config_cache"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedRaw: String? = null

    @Volatile
    private var cachedConfig: PickerConfig = PickerConfig()

    @JvmStatic
    fun isSelfHooked(): Boolean = false

    fun encode(config: PickerConfig): String {
        return json.encodeToString(PickerConfig.serializer(), config)
    }

    fun decodeOrNull(raw: String?): PickerConfig? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString(PickerConfig.serializer(), raw)
        } catch (_: Throwable) {
            null
        }
    }

    fun loadFromApp(context: Context): PickerConfig {
        val localPrefs = context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
        val localRaw = localPrefs.getString(KEY_JSON, null)
        if (localPrefs.getBoolean(KEY_PENDING_SYNC, false)) {
            return decode(localRaw)
        }
        val remotePrefs = try {
            PickerApp.getService()?.getRemotePreferences(REMOTE_PREFS_GROUP)
        } catch (_: Throwable) {
            null
        }
        val remoteRaw = try {
            remotePrefs?.getString(KEY_JSON, null)
        } catch (_: Throwable) {
            null
        }
        return decodeOrNull(remoteRaw) ?: decode(localRaw)
    }

    fun saveFromApp(context: Context, config: PickerConfig): Boolean {
        val encoded = encode(config)
        val localPrefs = context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
        localPrefs.edit()
            .putString(KEY_JSON, encoded)
            .putBoolean(KEY_PENDING_SYNC, true)
            .apply()

        val service = PickerApp.getService() ?: return false
        val synced = try {
            val remotePrefs = service.getRemotePreferences(REMOTE_PREFS_GROUP)
            remotePrefs.edit()
                .putString(KEY_JSON, encoded)
                .commit()
        } catch (_: Throwable) {
            false
        }
        if (synced) {
            localPrefs.edit()
                .putBoolean(KEY_PENDING_SYNC, false)
                .apply()
        }
        return synced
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
        return decodeOrNull(raw) ?: PickerConfig()
    }
}
