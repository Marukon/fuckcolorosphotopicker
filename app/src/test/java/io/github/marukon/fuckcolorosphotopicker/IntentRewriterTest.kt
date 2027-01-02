package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.hook.IntentRewriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRewriterTest {
    @Test
    fun interceptsPickImagesUnlessBypassed() {
        val cfg = PickerConfig(mode = PickerMode.GOOGLE_PHOTOS.name)
        assertTrue(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_PICK_IMAGES, null, cfg))
        assertTrue(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_PICK_IMAGES, "image/*", cfg))
        assertFalse(
            IntentRewriter.shouldInterceptAction(
                IntentRewriter.ACTION_PICK_IMAGES,
                "image/*",
                cfg,
                bypass = true
            )
        )
    }

    @Test
    fun resolvesPerAppPhotoModesAndFallback() {
        val base = PickerConfig(mode = PickerMode.GOOGLE_PHOTOS.name)
            .withAppPhotoMode("com.tencent.mm", PickerMode.DISABLED)
            .withAppPhotoMode("com.openai.chatgpt", PickerMode.AOSP_PICKER)

        assertEquals(PickerMode.DISABLED, base.resolvedModeForApp("com.tencent.mm"))
        assertEquals(PickerMode.AOSP_PICKER, base.resolvedModeForApp("com.openai.chatgpt"))
        assertEquals(PickerMode.GOOGLE_PHOTOS, base.resolvedModeForApp("org.telegram.messenger"))
        assertEquals(PickerMode.GOOGLE_PHOTOS, base.resolvedModeForApp(null))

        assertTrue(IntentRewriter.isPhotoRedirectDisabled(base, "com.tencent.mm"))
        assertFalse(IntentRewriter.isPhotoRedirectDisabled(base, "com.openai.chatgpt"))

        val cleared = base.withAppPhotoMode("com.tencent.mm", null)
        assertNull(cleared.appOverrideMode("com.tencent.mm"))
        assertEquals(PickerMode.GOOGLE_PHOTOS, cleared.resolvedModeForApp("com.tencent.mm"))
    }

    @Test
    fun picksRealCallerSkippingIntermediateTrampolines() {
        assertEquals(
            "com.tencent.mm",
            IntentRewriter.pickEffectiveCaller(
                listOf("com.android.documentsui", "com.tencent.mm", "com.android.photopicker")
            )
        )
        assertEquals(
            "com.openai.chatgpt",
            IntentRewriter.pickEffectiveCaller(
                listOf("com.openai.chatgpt", "com.android.documentsui")
            )
        )
        assertEquals(
            "com.android.documentsui",
            IntentRewriter.pickEffectiveCaller(listOf(null, "", "com.android.documentsui"))
        )
    }

    @Test
    fun respectsLegacyGetContentAndExtraMimeTypes() {
        val disabled = PickerConfig(interceptLegacyGetContent = false)
        val enabled = PickerConfig(interceptLegacyGetContent = true)

        assertFalse(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_GET_CONTENT, "image/*", disabled))
        assertTrue(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_GET_CONTENT, "image/*", enabled))
        assertFalse(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_GET_CONTENT, "application/pdf", enabled))
        assertFalse(IntentRewriter.shouldInterceptAction(IntentRewriter.ACTION_GET_CONTENT, "*/*", enabled))

        assertTrue(
            IntentRewriter.shouldInterceptAction(
                IntentRewriter.ACTION_GET_CONTENT,
                "*/*",
                enabled,
                extraMimeTypes = arrayOf("image/*", "video/*")
            )
        )
        assertFalse(
            IntentRewriter.shouldInterceptAction(
                IntentRewriter.ACTION_GET_CONTENT,
                "*/*",
                enabled,
                extraMimeTypes = arrayOf("image/*", "application/pdf")
            )
        )
    }

    @Test
    fun handlesFilePickerInterceptionAndSystemHijackBlocking() {
        val nativeFileCfg = PickerConfig(filePickerMode = FilePickerMode.AOSP_DOCUMENTSUI.name)
        val chooserFileCfg = PickerConfig(filePickerMode = FilePickerMode.ASK_EVERY_TIME.name)
        val disabledFileCfg = PickerConfig(filePickerMode = FilePickerMode.DISABLED.name)

        assertTrue(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_OPEN_DOCUMENT, nativeFileCfg))
        assertTrue(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_OPEN_DOCUMENT_TREE, nativeFileCfg))
        assertTrue(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_CREATE_DOCUMENT, nativeFileCfg))
        assertTrue(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_GET_CONTENT, nativeFileCfg))
        assertFalse(IntentRewriter.shouldInterceptFilePicker("android.intent.action.MAIN", nativeFileCfg))
        assertFalse(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_OPEN_DOCUMENT, nativeFileCfg, bypass = true))
        assertFalse(IntentRewriter.shouldInterceptFilePicker(IntentRewriter.ACTION_OPEN_DOCUMENT, disabledFileCfg))

        assertTrue(IntentRewriter.shouldBlockSystemFileManagerHijack(nativeFileCfg))
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(nativeFileCfg, bypass = true))
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(chooserFileCfg))
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(disabledFileCfg))
    }

    @Test
    fun migratesLegacyLogOnlyModeGracefully() {
        val legacy = PickerConfig(mode = "LOG_ONLY")
        assertEquals(PickerMode.DISABLED, legacy.resolvedMode())
    }

    @Test
    fun resolvesMediaSpecForPickImagesAndExtraMimes() {
        val pickBoth = IntentRewriter.resolveMediaSpec(IntentRewriter.ACTION_PICK_IMAGES, null, null)
        assertEquals("*/*", pickBoth.mimeType)
        assertArrayEquals(arrayOf("image/*", "video/*"), pickBoth.extraMimeTypes)

        val pickImagesOnly = IntentRewriter.resolveMediaSpec(IntentRewriter.ACTION_PICK_IMAGES, "image/*", null)
        assertEquals("image/*", pickImagesOnly.mimeType)
        assertNull(pickImagesOnly.extraMimeTypes)

        val singleExtra = IntentRewriter.resolveMediaSpec(
            IntentRewriter.ACTION_GET_CONTENT,
            "*/*",
            arrayOf("video/*")
        )
        assertEquals("video/*", singleExtra.mimeType)
        assertNull(singleExtra.extraMimeTypes)
    }

    @Test
    fun checksAllowMultipleAndMimeNormalization() {
        assertFalse(IntentRewriter.shouldAllowMultiple(null))
        assertFalse(IntentRewriter.shouldAllowMultiple(1))
        assertTrue(IntentRewriter.shouldAllowMultiple(5))
        assertEquals("image/*", IntentRewriter.normalizeMimeType(null))
        assertEquals("video/*", IntentRewriter.normalizeMimeType("video/*"))
    }

    @Test
    fun buildsAllowlistedAospPickerSpecForPickImagesAndDropsUnknownOrWrongTypedExtras() {
        val mediaSpec = IntentRewriter.resolveMediaSpec(
            action = IntentRewriter.ACTION_PICK_IMAGES,
            mimeType = null,
            extraMimeTypes = null
        )
        val spec = IntentRewriter.buildAospPickerSpec(
            action = IntentRewriter.ACTION_PICK_IMAGES,
            mediaSpec = mediaSpec,
            allowMultiple = true,
            localOnly = true,
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to 5,
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to 1,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 0xFF1A73E8L,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to true,
                "com.evil.ARBITRARY_EXTRA" to "injected",
                "android.intent.extra.STREAM" to "content://com.android.photopicker.private/secret"
            )
        )

        assertEquals(IntentRewriter.ACTION_PICK_IMAGES, spec.action)
        assertEquals("*/*", spec.mimeType)
        assertTrue(spec.categories.isEmpty())
        assertEquals(ConfigManager.AOSP_MEDIA_MODULE_PKG, spec.targetPackage)
        assertEquals(ConfigManager.AOSP_PICKER_ACTIVITY_CLS, spec.targetClass)
        assertNull(spec.dataUri)
        assertFalse(spec.hasClipData)
        assertFalse(spec.hasSelector)
        assertEquals(0, spec.flags)

        val extras = spec.allowlistedExtras()
        assertArrayEquals(arrayOf("image/*", "video/*"), extras[IntentRewriter.EXTRA_MIME_TYPES] as Array<*>)
        assertEquals(true, extras[IntentRewriter.EXTRA_ALLOW_MULTIPLE])
        assertEquals(true, extras[IntentRewriter.EXTRA_LOCAL_ONLY])
        assertEquals(5, extras[IntentRewriter.EXTRA_PICK_IMAGES_MAX])
        assertEquals(1, extras[IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB])
        assertEquals(0xFF1A73E8L, extras[IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR])
        assertEquals(true, extras[IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER])
        assertFalse(extras.containsKey("com.evil.ARBITRARY_EXTRA"))
        assertFalse(extras.containsKey("android.intent.extra.STREAM"))

        val wrongTyped = IntentRewriter.buildAospPickerSpec(
            action = IntentRewriter.ACTION_PICK_IMAGES,
            mediaSpec = mediaSpec,
            allowMultiple = false,
            localOnly = false,
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to "5",
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to true,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 0x123456,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to "true"
            )
        )
        assertNull(wrongTyped.pickImagesMax)
        assertNull(wrongTyped.pickImagesLaunchTab)
        assertNull(wrongTyped.pickImagesAccentColor)
        assertNull(wrongTyped.pickImagesInOrder)
        assertEquals(setOf(IntentRewriter.EXTRA_MIME_TYPES), wrongTyped.allowlistedExtras().keys)
    }

    @Test
    fun buildsAllowlistedAospPickerSpecForGetContentAndActionPick() {
        val getContentMedia = IntentRewriter.resolveMediaSpec(
            action = IntentRewriter.ACTION_GET_CONTENT,
            mimeType = "*/*",
            extraMimeTypes = arrayOf("image/*", "video/*")
        )
        val getContentSpec = IntentRewriter.buildAospPickerSpec(
            action = IntentRewriter.ACTION_GET_CONTENT,
            mediaSpec = getContentMedia,
            allowMultiple = true,
            localOnly = true,
            incomingExtras = mapOf("untrusted" to "value")
        )

        assertEquals(IntentRewriter.ACTION_GET_CONTENT, getContentSpec.action)
        assertEquals("*/*", getContentSpec.mimeType)
        assertEquals(setOf(IntentRewriter.CATEGORY_OPENABLE), getContentSpec.categories)
        assertEquals(ConfigManager.AOSP_MEDIA_MODULE_PKG, getContentSpec.targetPackage)
        assertEquals(ConfigManager.AOSP_GET_CONTENT_ACTIVITY_CLS, getContentSpec.targetClass)
        assertNull(getContentSpec.dataUri)
        assertFalse(getContentSpec.hasClipData)
        assertFalse(getContentSpec.hasSelector)
        assertEquals(0, getContentSpec.flags)
        assertFalse(getContentSpec.allowlistedExtras().containsKey("untrusted"))
        assertEquals(true, getContentSpec.allowlistedExtras()[IntentRewriter.EXTRA_ALLOW_MULTIPLE])
        assertEquals(true, getContentSpec.allowlistedExtras()[IntentRewriter.EXTRA_LOCAL_ONLY])

        val pickMedia = IntentRewriter.resolveMediaSpec(
            action = IntentRewriter.ACTION_PICK,
            mimeType = "image/*",
            extraMimeTypes = null
        )
        val pickSpec = IntentRewriter.buildAospPickerSpec(
            action = IntentRewriter.ACTION_PICK,
            mediaSpec = pickMedia,
            allowMultiple = false,
            localOnly = false,
            incomingExtras = mapOf("untrusted" to 123)
        )

        assertEquals(IntentRewriter.ACTION_PICK_IMAGES, pickSpec.action)
        assertEquals("image/*", pickSpec.mimeType)
        assertTrue(pickSpec.categories.isEmpty())
        assertEquals(ConfigManager.AOSP_PICKER_ACTIVITY_CLS, pickSpec.targetClass)
        assertNull(pickSpec.dataUri)
        assertFalse(pickSpec.hasClipData)
        assertFalse(pickSpec.hasSelector)
        assertEquals(0, pickSpec.flags)
        assertTrue(pickSpec.allowlistedExtras().isEmpty())
    }

    @Test
    fun stripsAllUriGrantFlagsAndSanitizesForwardFlags() {
        val benignFlag = 0x00010000
        val dangerous = benignFlag or
            IntentRewriter.FLAG_ACTIVITY_NEW_TASK or
            IntentRewriter.FLAG_GRANT_READ_URI_PERMISSION or
            IntentRewriter.FLAG_GRANT_WRITE_URI_PERMISSION or
            IntentRewriter.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            IntentRewriter.FLAG_GRANT_PREFIX_URI_PERMISSION

        val stripped = IntentRewriter.stripUriGrantFlags(dangerous)
        assertEquals(0, stripped and IntentRewriter.URI_GRANT_FLAGS)
        assertEquals(benignFlag, stripped and benignFlag)
        assertEquals(IntentRewriter.FLAG_ACTIVITY_NEW_TASK, stripped and IntentRewriter.FLAG_ACTIVITY_NEW_TASK)

        val forwarded = IntentRewriter.sanitizeForwardFlags(dangerous)
        assertEquals(0, forwarded and IntentRewriter.URI_GRANT_FLAGS)
        assertEquals(0, forwarded and IntentRewriter.FLAG_ACTIVITY_NEW_TASK)
        assertEquals(IntentRewriter.FLAG_ACTIVITY_FORWARD_RESULT, forwarded and IntentRewriter.FLAG_ACTIVITY_FORWARD_RESULT)
        assertEquals(benignFlag, forwarded and benignFlag)
    }

    private fun extractFromMap(raw: Map<String, Any?>): Map<String, Any?> {
        return IntentRewriter.extractAospPickerOptionExtras(
            containsKey = raw::containsKey,
            getInt = { key, default -> raw[key] as? Int ?: default },
            getLong = { key, default -> raw[key] as? Long ?: default },
            getBoolean = { key, default -> raw[key] as? Boolean ?: default }
        )
    }

    @Test
    fun extractsTypedAospPickerOptionExtrasForValidAndBoundaryValues() {
        val extracted = extractFromMap(
            mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to 5,
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to 1,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 0xFF1A73E8L,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to true,
                "com.evil.ARBITRARY_EXTRA" to "ignored"
            )
        )
        assertEquals(5, extracted[IntentRewriter.EXTRA_PICK_IMAGES_MAX])
        assertEquals(1, extracted[IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB])
        assertEquals(0xFF1A73E8L, extracted[IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR])
        assertEquals(true, extracted[IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER])
        assertFalse(extracted.containsKey("com.evil.ARBITRARY_EXTRA"))

        val probeDefaultMatches = extractFromMap(
            mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to 0,
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to 1,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 0L,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to false
            )
        )
        assertEquals(0, probeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_MAX])
        assertEquals(1, probeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB])
        assertEquals(0L, probeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR])
        assertEquals(false, probeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER])

        val altProbeDefaultMatches = extractFromMap(
            mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to 1,
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to 0,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 1L,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to true
            )
        )
        assertEquals(1, altProbeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_MAX])
        assertEquals(0, altProbeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB])
        assertEquals(1L, altProbeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR])
        assertEquals(true, altProbeDefaultMatches[IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER])
    }

    @Test
    fun omitsMissingNullAndWrongTypedAospPickerOptionExtras() {
        val missing = extractFromMap(emptyMap())
        assertTrue(missing.isEmpty())

        val nulls = extractFromMap(
            mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to null,
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to null,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to null,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to null
            )
        )
        assertTrue(nulls.isEmpty())

        val wrongTyped = extractFromMap(
            mapOf(
                IntentRewriter.EXTRA_PICK_IMAGES_MAX to "5",
                IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB to true,
                IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR to 0x123456,
                IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER to "true"
            )
        )
        assertTrue(wrongTyped.isEmpty())

        val mediaSpec = IntentRewriter.resolveMediaSpec(
            action = IntentRewriter.ACTION_PICK_IMAGES,
            mimeType = null,
            extraMimeTypes = null
        )
        val spec = IntentRewriter.buildAospPickerSpec(
            action = IntentRewriter.ACTION_PICK_IMAGES,
            mediaSpec = mediaSpec,
            allowMultiple = false,
            localOnly = false,
            incomingExtras = wrongTyped
        )
        assertNull(spec.pickImagesMax)
        assertNull(spec.pickImagesLaunchTab)
        assertNull(spec.pickImagesAccentColor)
        assertNull(spec.pickImagesInOrder)
    }

    @Test
    fun isolatesExceptionsPerKeyDuringTypedExtraExtraction() {
        val extracted = IntentRewriter.extractAospPickerOptionExtras(
            containsKey = { true },
            getInt = { key, default ->
                if (key == IntentRewriter.EXTRA_PICK_IMAGES_MAX) {
                    throw RuntimeException("simulated unparcel error")
                }
                if (key == IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB) 2 else default
            },
            getLong = { _, _ -> 0xFF00FF00L },
            getBoolean = { _, _ -> true }
        )
        assertFalse(extracted.containsKey(IntentRewriter.EXTRA_PICK_IMAGES_MAX))
        assertEquals(2, extracted[IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB])
        assertEquals(0xFF00FF00L, extracted[IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR])
        assertEquals(true, extracted[IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER])
    }
}
