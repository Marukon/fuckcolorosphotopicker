package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import io.github.marukon.fuckcolorosphotopicker.PickerApp
import io.github.marukon.fuckcolorosphotopicker.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class PickerMode(
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int,
    @StringRes val descriptionRes: Int
) {
    GOOGLE_PHOTOS(
        R.string.picker_mode_google_photos_label,
        R.string.picker_mode_google_photos_short,
        R.string.picker_mode_google_photos_desc
    ),
    AOSP_PICKER(
        R.string.picker_mode_aosp_label,
        R.string.picker_mode_aosp_short,
        R.string.picker_mode_aosp_desc
    ),
    ASK_EVERY_TIME(
        R.string.picker_mode_ask_label,
        R.string.picker_mode_ask_short,
        R.string.picker_mode_ask_desc
    ),
    DISABLED(
        R.string.picker_mode_disabled_label,
        R.string.picker_mode_disabled_short,
        R.string.picker_mode_disabled_desc
    )
}

enum class FilePickerMode(
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int,
    @StringRes val descriptionRes: Int
) {
    AOSP_DOCUMENTSUI(
        R.string.file_mode_aosp_label,
        R.string.file_mode_aosp_short,
        R.string.file_mode_aosp_desc
    ),
    ASK_EVERY_TIME(
        R.string.file_mode_ask_label,
        R.string.file_mode_ask_short,
        R.string.file_mode_ask_desc
    ),
    DISABLED(
        R.string.file_mode_disabled_label,
        R.string.file_mode_disabled_short,
        R.string.file_mode_disabled_desc
    )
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

    private const val LOCAL_PREFS_NAME = "picker_config_cache"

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
}
