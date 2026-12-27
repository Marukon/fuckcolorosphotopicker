package io.github.marukon.fuckcolorosphotopicker.hook

import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

data class ResolvedMediaSpec(
    val mimeType: String,
    val extraMimeTypes: Array<String>?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResolvedMediaSpec) return false
        return mimeType == other.mimeType && extraMimeTypes.contentEquals(other.extraMimeTypes)
    }

    override fun hashCode(): Int {
        var result = mimeType.hashCode()
        result = 31 * result + (extraMimeTypes?.contentHashCode() ?: 0)
        return result
    }
}

object IntentRewriter {
    const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
    const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
    const val ACTION_PICK = "android.intent.action.PICK"
    const val EXTRA_PICK_IMAGES_MAX = "android.provider.extra.PICK_IMAGES_MAX"
    const val EXTRA_BYPASS = "io.github.marukon.fuckcolorosphotopicker.BYPASS"

    private val MEDIA_BOTH = arrayOf("image/*", "video/*")

    fun isMediaMime(mime: String?): Boolean {
        if (mime.isNullOrBlank()) return false
        val normalized = mime.trim().lowercase()
        return normalized.startsWith("image/") || normalized.startsWith("video/")
    }

    fun shouldInterceptAction(
        action: String?,
        mimeType: String?,
        config: PickerConfig,
        extraMimeTypes: Array<String>? = null,
        bypass: Boolean = false
    ): Boolean {
        if (bypass || action.isNullOrBlank()) return false
        if (action == ACTION_PICK_IMAGES) return true

        val actionEnabled = (config.interceptLegacyGetContent && action == ACTION_GET_CONTENT) ||
            (config.interceptActionPick && action == ACTION_PICK)
        if (!actionEnabled) return false

        val extras = extraMimeTypes?.filter { it.isNotBlank() }.orEmpty()
        if (extras.isNotEmpty()) {
            return extras.all { isMediaMime(it) }
        }
        return isMediaMime(mimeType)
    }

    fun shouldAllowMultiple(pickImagesMax: Int?): Boolean {
        return pickImagesMax != null && pickImagesMax > 1
    }

    fun normalizeMimeType(mimeType: String?): String {
        return if (mimeType.isNullOrBlank()) "image/*" else mimeType
    }

    fun resolveMediaSpec(
        action: String?,
        mimeType: String?,
        extraMimeTypes: Array<String>?
    ): ResolvedMediaSpec {
        val cleanedExtras = extraMimeTypes?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (cleanedExtras.isNotEmpty()) {
            val single = cleanedExtras.singleOrNull()
            return if (single != null) {
                ResolvedMediaSpec(mimeType = single, extraMimeTypes = null)
            } else {
                ResolvedMediaSpec(mimeType = "*/*", extraMimeTypes = cleanedExtras.toTypedArray())
            }
        }
        if (action == ACTION_PICK_IMAGES && (mimeType.isNullOrBlank() || mimeType == "*/*")) {
            return ResolvedMediaSpec(mimeType = "*/*", extraMimeTypes = MEDIA_BOTH.copyOf())
        }
        if (!mimeType.isNullOrBlank() && mimeType != "*/*") {
            return ResolvedMediaSpec(mimeType = mimeType, extraMimeTypes = null)
        }
        return ResolvedMediaSpec(mimeType = "image/*", extraMimeTypes = null)
    }

    fun isDiagnosticOnly(config: PickerConfig): Boolean {
        return config.resolvedMode() == PickerMode.LOG_ONLY
    }
}
