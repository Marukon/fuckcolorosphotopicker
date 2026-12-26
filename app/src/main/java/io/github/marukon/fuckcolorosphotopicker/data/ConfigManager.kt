package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.provider.Settings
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
    const val SETTINGS_GLOBAL_KEY = "io_github_marukon_fuckcolorosphotopicker_config"

    const val GOOGLE_PHOTOS_PKG = "com.google.android.apps.photos"
    const val GOOGLE_PHOTOS_PICKER_CLS = "com.google.android.apps.photos.picker.external.ExternalPickerActivity"

    const val COLOROS_PHOTOPICKER_PKG = "com.android.photopicker"
    const val COLOROS_GALLERY_PKG = "com.coloros.gallery3d"

    const val AOSP_MEDIA_MODULE_PKG = "com.android.providers.media.module"
    const val AOSP_PICKER_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerActivity"
    const val AOSP_GET_CONTENT_ACTIVITY_CLS = "com.android.providers.media.photopicker.PhotoPickerGetContentActivity"

    private const val PREFS_NAME = "picker_config"
    private const val KEY_JSON = "config_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Hooked by LSPosed self-hook to return true when active. */
    @JvmStatic
    fun isSelfHooked(): Boolean = false

    fun load(context: Context): PickerConfig {
        val raw = readFromSettingsGlobal(context)
            ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null)
        return decode(raw)
    }

    fun save(context: Context, config: PickerConfig): Boolean {
        val encoded = json.encodeToString(PickerConfig.serializer(), config)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, encoded)
            .apply()
        return writeToSettingsGlobal(context, encoded)
    }

    fun readFromSettingsGlobal(context: Context): String? {
        return try {
            Settings.Global.getString(context.contentResolver, SETTINGS_GLOBAL_KEY)
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeToSettingsGlobal(context: Context, value: String): Boolean {
        return try {
            Settings.Global.putString(context.contentResolver, SETTINGS_GLOBAL_KEY, value)
        } catch (_: Throwable) {
            false
        }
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
