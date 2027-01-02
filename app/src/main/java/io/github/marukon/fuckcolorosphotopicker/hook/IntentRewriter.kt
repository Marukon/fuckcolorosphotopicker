package io.github.marukon.fuckcolorosphotopicker.hook

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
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

data class AospPickerIntentSpec(
    val action: String,
    val mimeType: String,
    val categories: Set<String>,
    val targetPackage: String,
    val targetClass: String,
    val extraMimeTypes: Array<String>? = null,
    val allowMultiple: Boolean = false,
    val localOnly: Boolean = false,
    val pickImagesMax: Int? = null,
    val pickImagesLaunchTab: Int? = null,
    val pickImagesAccentColor: Long? = null,
    val pickImagesInOrder: Boolean? = null
) {
    val dataUri: String? = null
    val hasClipData: Boolean = false
    val hasSelector: Boolean = false
    val flags: Int = 0

    fun allowlistedExtras(): Map<String, Any> = buildMap {
        if (extraMimeTypes != null) {
            put(IntentRewriter.EXTRA_MIME_TYPES, extraMimeTypes)
        }
        if (allowMultiple) {
            put(IntentRewriter.EXTRA_ALLOW_MULTIPLE, true)
        }
        if (localOnly) {
            put(IntentRewriter.EXTRA_LOCAL_ONLY, true)
        }
        if (pickImagesMax != null) {
            put(IntentRewriter.EXTRA_PICK_IMAGES_MAX, pickImagesMax)
        }
        if (pickImagesLaunchTab != null) {
            put(IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB, pickImagesLaunchTab)
        }
        if (pickImagesAccentColor != null) {
            put(IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR, pickImagesAccentColor)
        }
        if (pickImagesInOrder != null) {
            put(IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER, pickImagesInOrder)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AospPickerIntentSpec) return false
        return action == other.action &&
            mimeType == other.mimeType &&
            categories == other.categories &&
            targetPackage == other.targetPackage &&
            targetClass == other.targetClass &&
            extraMimeTypes.contentEquals(other.extraMimeTypes) &&
            allowMultiple == other.allowMultiple &&
            localOnly == other.localOnly &&
            pickImagesMax == other.pickImagesMax &&
            pickImagesLaunchTab == other.pickImagesLaunchTab &&
            pickImagesAccentColor == other.pickImagesAccentColor &&
            pickImagesInOrder == other.pickImagesInOrder
    }

    override fun hashCode(): Int {
        var result = action.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + categories.hashCode()
        result = 31 * result + targetPackage.hashCode()
        result = 31 * result + targetClass.hashCode()
        result = 31 * result + (extraMimeTypes?.contentHashCode() ?: 0)
        result = 31 * result + allowMultiple.hashCode()
        result = 31 * result + localOnly.hashCode()
        result = 31 * result + (pickImagesMax ?: 0)
        result = 31 * result + (pickImagesLaunchTab ?: 0)
        result = 31 * result + (pickImagesAccentColor?.hashCode() ?: 0)
        result = 31 * result + (pickImagesInOrder?.hashCode() ?: 0)
        return result
    }
}

data class FilePickerIntentSpec(
    val action: String,
    val mimeType: String? = null,
    val categories: Set<String> = emptySet(),
    val extraMimeTypes: Array<String>? = null,
    val allowMultiple: Boolean = false,
    val localOnly: Boolean = false,
    val title: String? = null
) {
    val dataUri: String? = null
    val hasClipData: Boolean = false
    val hasSelector: Boolean = false
    val flags: Int = 0

    fun allowlistedExtras(): Map<String, Any> = buildMap {
        if (extraMimeTypes != null) {
            put(IntentRewriter.EXTRA_MIME_TYPES, extraMimeTypes)
        }
        if (allowMultiple) {
            put(IntentRewriter.EXTRA_ALLOW_MULTIPLE, true)
        }
        if (localOnly) {
            put(IntentRewriter.EXTRA_LOCAL_ONLY, true)
        }
        if (title != null) {
            put(IntentRewriter.EXTRA_TITLE, title)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FilePickerIntentSpec) return false
        return action == other.action &&
            mimeType == other.mimeType &&
            categories == other.categories &&
            extraMimeTypes.contentEquals(other.extraMimeTypes) &&
            allowMultiple == other.allowMultiple &&
            localOnly == other.localOnly &&
            title == other.title
    }

    override fun hashCode(): Int {
        var result = action.hashCode()
        result = 31 * result + (mimeType?.hashCode() ?: 0)
        result = 31 * result + categories.hashCode()
        result = 31 * result + (extraMimeTypes?.contentHashCode() ?: 0)
        result = 31 * result + allowMultiple.hashCode()
        result = 31 * result + localOnly.hashCode()
        result = 31 * result + (title?.hashCode() ?: 0)
        return result
    }
}

object IntentRewriter {
    const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
    const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
    const val ACTION_PICK = "android.intent.action.PICK"
    const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"
    const val ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE"
    const val ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"

    const val CATEGORY_OPENABLE = "android.intent.category.OPENABLE"
    const val CATEGORY_DEFAULT = "android.intent.category.DEFAULT"

    const val EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES"
    const val EXTRA_ALLOW_MULTIPLE = "android.intent.extra.ALLOW_MULTIPLE"
    const val EXTRA_LOCAL_ONLY = "android.intent.extra.LOCAL_ONLY"
    const val EXTRA_TITLE = "android.intent.extra.TITLE"
    const val EXTRA_PICK_IMAGES_MAX = "android.provider.extra.PICK_IMAGES_MAX"
    const val EXTRA_PICK_IMAGES_LAUNCH_TAB = "android.provider.extra.PICK_IMAGES_LAUNCH_TAB"
    const val EXTRA_PICK_IMAGES_ACCENT_COLOR = "android.provider.extra.PICK_IMAGES_ACCENT_COLOR"
    const val EXTRA_PICK_IMAGES_IN_ORDER = "android.provider.extra.PICK_IMAGES_IN_ORDER"
    const val EXTRA_BYPASS = "io.github.marukon.fuckcolorosphotopicker.BYPASS"

    const val FLAG_GRANT_READ_URI_PERMISSION = 0x00000001
    const val FLAG_GRANT_WRITE_URI_PERMISSION = 0x00000002
    const val FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 0x00000040
    const val FLAG_GRANT_PREFIX_URI_PERMISSION = 0x00000080
    const val FLAG_ACTIVITY_FORWARD_RESULT = 0x02000000
    const val FLAG_ACTIVITY_NEW_TASK = 0x10000000

    const val URI_GRANT_FLAGS =
        FLAG_GRANT_READ_URI_PERMISSION or
            FLAG_GRANT_WRITE_URI_PERMISSION or
            FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            FLAG_GRANT_PREFIX_URI_PERMISSION

    val AOSP_PICKER_OPTION_EXTRA_KEYS = setOf(
        EXTRA_PICK_IMAGES_MAX,
        EXTRA_PICK_IMAGES_LAUNCH_TAB,
        EXTRA_PICK_IMAGES_ACCENT_COLOR,
        EXTRA_PICK_IMAGES_IN_ORDER
    )

    val FILE_PICKER_OPTION_EXTRA_KEYS = setOf(
        EXTRA_MIME_TYPES,
        EXTRA_ALLOW_MULTIPLE,
        EXTRA_LOCAL_ONLY,
        EXTRA_TITLE
    )

    private val FILE_PICKER_SAFE_CATEGORIES = setOf(
        CATEGORY_OPENABLE,
        CATEGORY_DEFAULT
    )

    private val MEDIA_BOTH = arrayOf("image/*", "video/*")
    private val FILE_PICKER_ACTIONS = setOf(
        ACTION_OPEN_DOCUMENT,
        ACTION_OPEN_DOCUMENT_TREE,
        ACTION_CREATE_DOCUMENT,
        ACTION_GET_CONTENT
    )

    private val INTERMEDIATE_PACKAGES = setOf(
        "com.android.photopicker",
        "com.coloros.filemanager",
        "com.android.documentsui",
        "com.google.android.documentsui"
    )

    fun pickEffectiveCaller(candidates: List<String?>): String? {
        val cleaned = candidates.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        return cleaned.firstOrNull { it !in INTERMEDIATE_PACKAGES }
            ?: cleaned.firstOrNull()
    }

    fun isMediaMime(mime: String?): Boolean {
        if (mime.isNullOrBlank()) return false
        val normalized = mime.trim().lowercase()
        return normalized.startsWith("image/") || normalized.startsWith("video/")
    }

    fun isPureMediaRequest(mimeType: String?, extraMimeTypes: Array<String>?): Boolean {
        val extras = extraMimeTypes?.filter { it.isNotBlank() }.orEmpty()
        if (extras.isNotEmpty()) {
            return extras.all { isMediaMime(it) }
        }
        return isMediaMime(mimeType)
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

        return isPureMediaRequest(mimeType, extraMimeTypes)
    }

    fun isFilePickerAction(action: String?): Boolean {
        return action != null && action in FILE_PICKER_ACTIONS
    }

    fun shouldInterceptFilePicker(
        action: String?,
        config: PickerConfig,
        bypass: Boolean = false
    ): Boolean {
        if (bypass || !isFilePickerAction(action)) return false
        return config.resolvedFileMode() != FilePickerMode.DISABLED || config.debugLog
    }

    fun shouldBlockSystemFileManagerHijack(
        config: PickerConfig,
        bypass: Boolean = false
    ): Boolean {
        if (bypass) return false
        return config.resolvedFileMode() == FilePickerMode.AOSP_DOCUMENTSUI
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

    fun buildAospPickerSpec(
        action: String?,
        mediaSpec: ResolvedMediaSpec,
        allowMultiple: Boolean,
        localOnly: Boolean = false,
        incomingExtras: Map<String, Any?> = emptyMap()
    ): AospPickerIntentSpec {
        val isGetContent = action == ACTION_GET_CONTENT
        val isPick = action == ACTION_PICK
        val targetAction = when {
            isGetContent -> ACTION_GET_CONTENT
            isPick -> ACTION_PICK_IMAGES
            else -> ACTION_PICK_IMAGES
        }
        val targetClass = if (isGetContent) {
            ConfigManager.AOSP_GET_CONTENT_ACTIVITY_CLS
        } else {
            ConfigManager.AOSP_PICKER_ACTIVITY_CLS
        }
        val categories = if (isGetContent) {
            setOf(CATEGORY_OPENABLE)
        } else {
            emptySet()
        }

        return AospPickerIntentSpec(
            action = targetAction,
            mimeType = mediaSpec.mimeType,
            categories = categories,
            targetPackage = ConfigManager.AOSP_MEDIA_MODULE_PKG,
            targetClass = targetClass,
            extraMimeTypes = mediaSpec.extraMimeTypes?.copyOf(),
            allowMultiple = allowMultiple,
            localOnly = localOnly,
            pickImagesMax = incomingExtras[EXTRA_PICK_IMAGES_MAX] as? Int,
            pickImagesLaunchTab = incomingExtras[EXTRA_PICK_IMAGES_LAUNCH_TAB] as? Int,
            pickImagesAccentColor = incomingExtras[EXTRA_PICK_IMAGES_ACCENT_COLOR] as? Long,
            pickImagesInOrder = incomingExtras[EXTRA_PICK_IMAGES_IN_ORDER] as? Boolean
        )
    }

    fun buildFilePickerSpec(
        action: String?,
        mimeType: String? = null,
        categories: Set<String>? = null,
        incomingExtras: Map<String, Any?> = emptyMap()
    ): FilePickerIntentSpec? {
        if (action == null || !isFilePickerAction(action)) return null

        val isTree = action == ACTION_OPEN_DOCUMENT_TREE
        val normalizedMime = if (isTree) {
            null
        } else {
            mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "*/*"
        }

        val safeCategories = buildSet {
            categories?.forEach { category ->
                if (category in FILE_PICKER_SAFE_CATEGORIES) {
                    if (!isTree || category != CATEGORY_OPENABLE) {
                        add(category)
                    }
                }
            }
        }

        val cleanedExtraMimes = if (isTree) {
            null
        } else {
            val rawExtraMimes = incomingExtras[EXTRA_MIME_TYPES]
            (rawExtraMimes as? Array<*>)
                ?.takeIf { arr -> arr.all { it is String } }
                ?.map { (it as String).trim() }
                ?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() }
                ?.toTypedArray()
        }

        val allowMultiple = (incomingExtras[EXTRA_ALLOW_MULTIPLE] as? Boolean) == true
        val localOnly = (incomingExtras[EXTRA_LOCAL_ONLY] as? Boolean) == true
        val title = if (action == ACTION_CREATE_DOCUMENT) {
            (incomingExtras[EXTRA_TITLE] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }

        return FilePickerIntentSpec(
            action = action,
            mimeType = normalizedMime,
            categories = safeCategories,
            extraMimeTypes = cleanedExtraMimes,
            allowMultiple = allowMultiple,
            localOnly = localOnly,
            title = title
        )
    }

    fun stripUriGrantFlags(flags: Int): Int {
        return flags and URI_GRANT_FLAGS.inv()
    }

    fun sanitizeNestedChooserFlags(flags: Int): Int {
        return flags and (FLAG_ACTIVITY_NEW_TASK or URI_GRANT_FLAGS).inv()
    }

    fun sanitizeForwardFlags(flags: Int): Int {
        return (flags and (FLAG_ACTIVITY_NEW_TASK or URI_GRANT_FLAGS).inv()) or
            FLAG_ACTIVITY_FORWARD_RESULT
    }

    fun isPhotoRedirectDisabled(config: PickerConfig, callerPackage: String? = null): Boolean {
        return config.resolvedModeForApp(callerPackage) == PickerMode.DISABLED
    }

    fun isFileRedirectDisabled(config: PickerConfig): Boolean {
        return config.resolvedFileMode() == FilePickerMode.DISABLED
    }
}
