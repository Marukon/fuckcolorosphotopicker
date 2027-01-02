package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.hook.IntentRewriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

        val nested = IntentRewriter.sanitizeNestedChooserFlags(dangerous)
        assertEquals(0, nested and IntentRewriter.URI_GRANT_FLAGS)
        assertEquals(0, nested and IntentRewriter.FLAG_ACTIVITY_NEW_TASK)
        assertEquals(0, nested and IntentRewriter.FLAG_ACTIVITY_FORWARD_RESULT)
        assertEquals(benignFlag, nested and benignFlag)
    }

    @Test
    fun buildsAllowlistedFilePickerSpecForOpenDocumentAndGetContent() {
        val openDoc = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_OPEN_DOCUMENT,
            mimeType = "  application/pdf ",
            categories = setOf(
                IntentRewriter.CATEGORY_OPENABLE,
                IntentRewriter.CATEGORY_DEFAULT,
                "android.intent.category.BROWSABLE",
                "com.evil.CUSTOM_CATEGORY"
            ),
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_MIME_TYPES to arrayOf("application/pdf", "  ", "text/plain"),
                IntentRewriter.EXTRA_ALLOW_MULTIPLE to true,
                IntentRewriter.EXTRA_LOCAL_ONLY to true,
                IntentRewriter.EXTRA_TITLE to "ignored-for-open-document.pdf",
                "com.evil.ARBITRARY_EXTRA" to "injected",
                "android.intent.extra.STREAM" to "content://com.coloros.filemanager.private/secret"
            )
        )
        assertNotNull(openDoc)
        openDoc!!
        assertEquals(IntentRewriter.ACTION_OPEN_DOCUMENT, openDoc.action)
        assertEquals("application/pdf", openDoc.mimeType)
        assertEquals(
            setOf(IntentRewriter.CATEGORY_OPENABLE, IntentRewriter.CATEGORY_DEFAULT),
            openDoc.categories
        )
        assertNull(openDoc.dataUri)
        assertFalse(openDoc.hasClipData)
        assertFalse(openDoc.hasSelector)
        assertEquals(0, openDoc.flags)
        assertNull(openDoc.title)

        val openDocExtras = openDoc.allowlistedExtras()
        assertArrayEquals(
            arrayOf("application/pdf", "text/plain"),
            openDocExtras[IntentRewriter.EXTRA_MIME_TYPES] as Array<*>
        )
        assertEquals(true, openDocExtras[IntentRewriter.EXTRA_ALLOW_MULTIPLE])
        assertEquals(true, openDocExtras[IntentRewriter.EXTRA_LOCAL_ONLY])
        assertFalse(openDocExtras.containsKey(IntentRewriter.EXTRA_TITLE))
        assertFalse(openDocExtras.containsKey("com.evil.ARBITRARY_EXTRA"))
        assertFalse(openDocExtras.containsKey("android.intent.extra.STREAM"))

        val getContent = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_GET_CONTENT,
            mimeType = "  ",
            categories = setOf(IntentRewriter.CATEGORY_OPENABLE),
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_ALLOW_MULTIPLE to false,
                IntentRewriter.EXTRA_LOCAL_ONLY to true,
                "android.intent.extra.INTENT" to "smuggled"
            )
        )
        assertNotNull(getContent)
        getContent!!
        assertEquals(IntentRewriter.ACTION_GET_CONTENT, getContent.action)
        assertEquals("*/*", getContent.mimeType)
        assertEquals(setOf(IntentRewriter.CATEGORY_OPENABLE), getContent.categories)
        assertNull(getContent.dataUri)
        assertFalse(getContent.hasClipData)
        assertFalse(getContent.hasSelector)
        assertEquals(0, getContent.flags)
        assertEquals(mapOf(IntentRewriter.EXTRA_LOCAL_ONLY to true), getContent.allowlistedExtras())
    }

    @Test
    fun buildsAllowlistedFilePickerSpecForCreateDocumentAndOpenDocumentTree() {
        val createDoc = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_CREATE_DOCUMENT,
            mimeType = "text/plain",
            categories = setOf(IntentRewriter.CATEGORY_OPENABLE),
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_TITLE to "  notes.txt  ",
                IntentRewriter.EXTRA_LOCAL_ONLY to true,
                "com.evil.EXTRA" to 42
            )
        )
        assertNotNull(createDoc)
        createDoc!!
        assertEquals(IntentRewriter.ACTION_CREATE_DOCUMENT, createDoc.action)
        assertEquals("text/plain", createDoc.mimeType)
        assertEquals(setOf(IntentRewriter.CATEGORY_OPENABLE), createDoc.categories)
        assertEquals("notes.txt", createDoc.title)
        assertTrue(createDoc.localOnly)
        assertNull(createDoc.dataUri)
        assertFalse(createDoc.hasClipData)
        assertFalse(createDoc.hasSelector)
        assertEquals(0, createDoc.flags)
        assertEquals(
            mapOf(
                IntentRewriter.EXTRA_LOCAL_ONLY to true,
                IntentRewriter.EXTRA_TITLE to "notes.txt"
            ),
            createDoc.allowlistedExtras()
        )

        val tree = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_OPEN_DOCUMENT_TREE,
            mimeType = "*/*",
            categories = setOf(
                IntentRewriter.CATEGORY_OPENABLE,
                IntentRewriter.CATEGORY_DEFAULT,
                "android.intent.category.BROWSABLE"
            ),
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_MIME_TYPES to arrayOf("application/pdf"),
                IntentRewriter.EXTRA_LOCAL_ONLY to true,
                IntentRewriter.EXTRA_TITLE to "should-drop",
                "com.evil.EXTRA" to "drop"
            )
        )
        assertNotNull(tree)
        tree!!
        assertEquals(IntentRewriter.ACTION_OPEN_DOCUMENT_TREE, tree.action)
        assertNull(tree.mimeType)
        assertEquals(setOf(IntentRewriter.CATEGORY_DEFAULT), tree.categories)
        assertNull(tree.extraMimeTypes)
        assertNull(tree.title)
        assertTrue(tree.localOnly)
        assertNull(tree.dataUri)
        assertFalse(tree.hasClipData)
        assertFalse(tree.hasSelector)
        assertEquals(0, tree.flags)
        assertEquals(mapOf(IntentRewriter.EXTRA_LOCAL_ONLY to true), tree.allowlistedExtras())
    }

    @Test
    fun rejectsUnsupportedActionsAndDropsWrongTypedFilePickerExtras() {
        assertNull(IntentRewriter.buildFilePickerSpec(null))
        assertNull(IntentRewriter.buildFilePickerSpec("android.intent.action.VIEW"))
        assertNull(IntentRewriter.buildFilePickerSpec(IntentRewriter.ACTION_PICK_IMAGES))

        val wrongTyped = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_CREATE_DOCUMENT,
            mimeType = null,
            categories = null,
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_MIME_TYPES to "application/pdf",
                IntentRewriter.EXTRA_ALLOW_MULTIPLE to "true",
                IntentRewriter.EXTRA_LOCAL_ONLY to 1,
                IntentRewriter.EXTRA_TITLE to 12345,
                "com.evil.EXTRA" to "value"
            )
        )
        assertNotNull(wrongTyped)
        wrongTyped!!
        assertEquals("*/*", wrongTyped.mimeType)
        assertTrue(wrongTyped.categories.isEmpty())
        assertNull(wrongTyped.extraMimeTypes)
        assertFalse(wrongTyped.allowMultiple)
        assertFalse(wrongTyped.localOnly)
        assertNull(wrongTyped.title)
        assertTrue(wrongTyped.allowlistedExtras().isEmpty())

        val mixedArray = IntentRewriter.buildFilePickerSpec(
            action = IntentRewriter.ACTION_OPEN_DOCUMENT,
            mimeType = "*/*",
            incomingExtras = mapOf(
                IntentRewriter.EXTRA_MIME_TYPES to arrayOf<Any>("application/pdf", 123)
            )
        )
        assertNotNull(mixedArray)
        assertNull(mixedArray!!.extraMimeTypes)
    }
}
