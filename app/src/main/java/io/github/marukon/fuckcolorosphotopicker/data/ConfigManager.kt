package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.content.SharedPreferences
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class PickerMode(val label: String, val description: String) {
    LOG_ONLY("仅记录日志", "不修改选图行为，仅在 LSPosed 日志中输出调用详情"),
    AOSP_PICKER("Android 原生照片选择器", "转发到 com.android.providers.media.module 原生选择器"),
    GOOGLE_PHOTOS("Google 相册", "转发到 Google Photos ExternalPickerActivity"),
    ASK_EVERY_TIME("每次弹窗选择", "改写为 ACTION_GET_CONTENT 并弹出系统选择框")
}

@Serializable
data class PickerConfig(
    val mode: String = PickerMode.GOOGLE_PHOTOS.name,
    val interceptLegacyGetContent: Boolean = true,
    val interceptActionPick: Boolean = false
) {
    fun resolvedMode(): PickerMode =
        PickerMode.entries.firstOrNull { it.name == mode } ?: PickerMode.GOOGLE_PHOTOS
}

object ConfigManager {
    const val REMOTE_PREFS_GROUP = "config"
    const val KEY_JSON = "config_json"

    const val GOOGLE_PHOTOS_PKG = "com.google.android.apps.photos"
    const val GOOGLE_PHOTOS_PICKER_CLS = "com.google.android.apps.photos.picker.external.ExternalPickerActivity"

    const val COLOROS_PHOTOPICKER_PKG = "com.android.photopicker"
    const val COLOROS_GALLERY_PKG = "com.coloros.gallery3d"

    const val AOSP_MEDIA_MODULE_PKG = "com.android.providers.media.module"
    const val AOSP_PICKER_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerActivity"
    const val AOSP_GET_CONTENT_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerGetContentActivity"

    private const val LOCAL_PREFS_NAME = "picker_config_cache"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Hooked by LSPosed self-hook as secondary check in addition to XposedService connection. */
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

    /**
     * Saves config to LibXposed API 102 RemotePreferences (no WRITE_SECURE_SETTINGS needed).
     * Returns true if synced to LSPosed remote preferences, false if only cached locally.
     */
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
        return decode(raw)
    }

    fun decode(raw: String?): PickerConfig {
        if (raw.isNullOrBlank()) return PickerConfig()
        return try {
            json.decodeFromString(PickerConfig.serializer(), raw)
        } catch (_: Throwable) {
            PickerConfig()
        }
    }
}
