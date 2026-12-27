package io.github.marukon.fuckcolorosphotopicker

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
