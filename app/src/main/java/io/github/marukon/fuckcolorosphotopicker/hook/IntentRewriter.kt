package io.github.marukon.fuckcolorosphotopicker.hook

import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

object IntentRewriter {
    const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
    const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
    const val ACTION_PICK = "android.intent.action.PICK"
    const val EXTRA_PICK_IMAGES_MAX = "android.provider.extra.PICK_IMAGES_MAX"

    fun shouldInterceptAction(action: String?, mimeType: String?, config: PickerConfig): Boolean {
        if (action == null) return false
        if (action == ACTION_PICK_IMAGES) return true
        val isMediaMime = mimeType.isNullOrBlank() ||
            mimeType.startsWith("image/") ||
            mimeType.startsWith("video/") ||
            mimeType == "*/*"
        if (!isMediaMime) return false
        return (config.interceptLegacyGetContent && action == ACTION_GET_CONTENT) ||
            (config.interceptActionPick && action == ACTION_PICK)
    }

    fun shouldAllowMultiple(pickImagesMax: Int?): Boolean {
        return pickImagesMax != null && pickImagesMax > 1
    }

    fun normalizeMimeType(mimeType: String?): String {
        return if (mimeType.isNullOrBlank()) "image/*" else mimeType
    }

    fun isDiagnosticOnly(config: PickerConfig): Boolean {
        return config.resolvedMode() == PickerMode.LOG_ONLY
    }
}
