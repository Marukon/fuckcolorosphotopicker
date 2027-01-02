package io.github.marukon.fuckcolorosphotopicker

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
}
