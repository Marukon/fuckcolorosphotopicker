package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.provider.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class PickerMode(val label: String, val description: String) {
    LOG_ONLY("仅记录日志", "不修改 Intent，仅在 LSPosed 日志中输出选图调用信息，方便排查 ColorOS 17"),
    GOOGLE_PHOTOS("Google 相册", "将选图请求重定向到 com.google.android.apps.photos"),
    AOSP_PICKER("原生照片选择器", "尝试定向到 com.android.photopicker"),
    ASK_EVERY_TIME("每次弹窗选择", "改写为 ACTION_GET_CONTENT 并强制弹出选择器")
}

@Serializable
data class PickerConfig(
    val mode: String = PickerMode.LOG_ONLY.name,
    val interceptLegacyGetContent: Boolean = false,
    val interceptActionPick: Boolean = false
) {
    fun resolvedMode(): PickerMode =
        PickerMode.entries.firstOrNull { it.name == mode } ?: PickerMode.LOG_ONLY
}

object ConfigManager {
    const val SETTINGS_GLOBAL_KEY = "io_github_marukon_fuckcolorosphotopicker_config"
    const val GOOGLE_PHOTOS_PKG = "com.google.android.apps.photos"
    const val AOSP_PICKER_PKG = "com.android.photopicker"
    const val COLOROS_GALLERY_PKG = "com.coloros.gallery3d"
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
