package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.BackupImportResult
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

    @Test
    fun resolvesPerAppFileModesAndInterceptsWhenGlobalDisabled() {
        val cfg = PickerConfig(filePickerMode = FilePickerMode.DISABLED.name)
            .withAppFileMode("com.tencent.mm", FilePickerMode.AOSP_DOCUMENTSUI)
            .withAppFileMode("org.telegram.messenger", FilePickerMode.ASK_EVERY_TIME)

        assertEquals(FilePickerMode.AOSP_DOCUMENTSUI, cfg.resolvedFileModeForApp("com.tencent.mm"))
        assertEquals(FilePickerMode.ASK_EVERY_TIME, cfg.resolvedFileModeForApp("org.telegram.messenger"))
        assertEquals(FilePickerMode.DISABLED, cfg.resolvedFileModeForApp("com.other.app"))
        assertEquals(FilePickerMode.DISABLED, cfg.resolvedFileModeForApp(null))

        assertEquals(FilePickerMode.AOSP_DOCUMENTSUI, cfg.appFileOverrideMode("com.tencent.mm"))
        assertNull(cfg.appFileOverrideMode("com.other.app"))

        assertTrue(
            IntentRewriter.shouldInterceptFilePicker(
                IntentRewriter.ACTION_OPEN_DOCUMENT,
                cfg,
                callerPackage = "com.tencent.mm"
            )
        )
        assertTrue(
            IntentRewriter.shouldInterceptFilePicker(
                IntentRewriter.ACTION_OPEN_DOCUMENT,
                cfg,
                callerPackage = "org.telegram.messenger"
            )
        )
        assertFalse(
            IntentRewriter.shouldInterceptFilePicker(
                IntentRewriter.ACTION_OPEN_DOCUMENT,
                cfg,
                callerPackage = "com.other.app"
            )
        )
        assertFalse(
            IntentRewriter.shouldInterceptFilePicker(
                IntentRewriter.ACTION_OPEN_DOCUMENT,
                cfg,
                bypass = true,
                callerPackage = "com.tencent.mm"
            )
        )

        assertFalse(IntentRewriter.isFileRedirectDisabled(cfg, "com.tencent.mm"))
        assertFalse(IntentRewriter.isFileRedirectDisabled(cfg, "org.telegram.messenger"))
        assertTrue(IntentRewriter.isFileRedirectDisabled(cfg, "com.other.app"))

        val cleared = cfg.withAppFileMode("com.tencent.mm", null)
        assertNull(cleared.appFileOverrideMode("com.tencent.mm"))
        assertEquals(FilePickerMode.DISABLED, cleared.resolvedFileModeForApp("com.tencent.mm"))
    }

    @Test
    fun respectsPerAppFileModesInSystemHijackBlocking() {
        val globalNativeWithConflict = PickerConfig(filePickerMode = FilePickerMode.AOSP_DOCUMENTSUI.name)
            .withAppFileMode("com.tencent.mm", FilePickerMode.DISABLED)
            .withAppFileMode("com.example.chooser", FilePickerMode.ASK_EVERY_TIME)

        // When callerPackage is unknown in system_server, defer to activity hook if conflicting overrides exist
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(globalNativeWithConflict))

        // When callerPackage is known, evaluate per-app override directly
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(globalNativeWithConflict, callerPackage = "com.tencent.mm"))
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(globalNativeWithConflict, callerPackage = "com.example.chooser"))
        assertTrue(IntentRewriter.shouldBlockSystemFileManagerHijack(globalNativeWithConflict, callerPackage = "com.other.app"))

        // If all overrides are also AOSP_DOCUMENTSUI, global blocking remains safe even without callerPackage
        val nonConflicting = PickerConfig(filePickerMode = FilePickerMode.AOSP_DOCUMENTSUI.name)
            .withAppFileMode("com.tencent.mm", FilePickerMode.AOSP_DOCUMENTSUI)
        assertTrue(IntentRewriter.shouldBlockSystemFileManagerHijack(nonConflicting))

        // When global is DISABLED but caller has AOSP_DOCUMENTSUI override
        val globalDisabledWithNativeApp = PickerConfig(filePickerMode = FilePickerMode.DISABLED.name)
            .withAppFileMode("com.tencent.mm", FilePickerMode.AOSP_DOCUMENTSUI)
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(globalDisabledWithNativeApp))
        assertTrue(IntentRewriter.shouldBlockSystemFileManagerHijack(globalDisabledWithNativeApp, callerPackage = "com.tencent.mm"))
        assertFalse(IntentRewriter.shouldBlockSystemFileManagerHijack(globalDisabledWithNativeApp, callerPackage = "com.other.app"))
    }

    @Test
    fun appliesBatchPhotoAndFileModeUpdatesInOneStep() {
        val targets = listOf("com.app.one", "com.app.two", "com.app.three")
        val updatedPhoto = PickerConfig().withBatchPhotoMode(targets, PickerMode.AOSP_PICKER)
        assertEquals(3, updatedPhoto.perAppPhotoModes.size)
        targets.forEach { pkg ->
            assertEquals(PickerMode.AOSP_PICKER, updatedPhoto.appOverrideMode(pkg))
        }

        val resetPhoto = updatedPhoto.withBatchPhotoMode(listOf("com.app.one", "com.app.two"), null)
        assertEquals(1, resetPhoto.perAppPhotoModes.size)
        assertNull(resetPhoto.appOverrideMode("com.app.one"))
        assertEquals(PickerMode.AOSP_PICKER, resetPhoto.appOverrideMode("com.app.three"))

        val updatedFile = PickerConfig().withBatchFileMode(targets, FilePickerMode.ASK_EVERY_TIME)
        assertEquals(3, updatedFile.perAppFileModes.size)
        targets.forEach { pkg ->
            assertEquals(FilePickerMode.ASK_EVERY_TIME, updatedFile.appFileOverrideMode(pkg))
        }

        val resetFile = updatedFile.withBatchFileMode(targets, null)
        assertTrue(resetFile.perAppFileModes.isEmpty())
    }

    @Test
    fun decodesLegacyJsonWithoutPerAppFileModes() {
        val legacyJson = """
            {
              "mode": "AOSP_PICKER",
              "filePickerMode": "ASK_EVERY_TIME",
              "interceptLegacyGetContent": false,
              "interceptActionPick": true,
              "debugLog": true,
              "perAppPhotoModes": {
                "com.tencent.mm": "DISABLED"
              },
              "unknownFutureField": 123
            }
        """.trimIndent()

        val decoded = ConfigManager.decode(legacyJson)
        assertEquals(PickerMode.AOSP_PICKER, decoded.resolvedMode())
        assertEquals(FilePickerMode.ASK_EVERY_TIME, decoded.resolvedFileMode())
        assertFalse(decoded.interceptLegacyGetContent)
        assertTrue(decoded.interceptActionPick)
        assertTrue(decoded.debugLog)
        assertEquals(PickerMode.DISABLED, decoded.appOverrideMode("com.tencent.mm"))
        assertTrue(decoded.perAppFileModes.isEmpty())
    }

    @Test
    fun roundTripsVersionedBackupJsonAndNormalizesInvalidModes() {
        val original = PickerConfig(
            mode = PickerMode.AOSP_PICKER.name,
            filePickerMode = FilePickerMode.ASK_EVERY_TIME.name,
            interceptLegacyGetContent = false,
            interceptActionPick = true,
            debugLog = true,
            perAppPhotoModes = mapOf(
                "com.tencent.mm" to PickerMode.DISABLED.name,
                "com.openai.chatgpt" to PickerMode.GOOGLE_PHOTOS.name
            ),
            perAppFileModes = mapOf(
                "com.android.chrome" to FilePickerMode.AOSP_DOCUMENTSUI.name,
                "org.telegram.messenger" to FilePickerMode.DISABLED.name
            )
        )

        val exported = ConfigManager.exportBackupJson(original, exportedAt = 1700000000000L)
        assertTrue(exported.contains("\"schemaVersion\": 1"))
        assertTrue(exported.contains("\n"))

        val imported = ConfigManager.importBackupJson(exported)
        assertTrue(imported is BackupImportResult.Success)
        val success = imported as BackupImportResult.Success
        assertEquals(1, success.schemaVersion)
        assertEquals(original, success.config)

        val dirtyBackup = """
            {
              "schemaVersion": 1,
              "config": {
                "mode": "UNKNOWN_PHOTO_MODE",
                "filePickerMode": "UNKNOWN_FILE_MODE",
                "perAppPhotoModes": {
                  "com.legacy.app": "LOG_ONLY",
                  "com.bad.app": "NO_SUCH_MODE",
                  "com.valid.app": "ASK_EVERY_TIME"
                },
                "perAppFileModes": {
                  "com.bad.file": "NO_SUCH_FILE_MODE",
                  "com.valid.file": "DISABLED"
                }
              }
            }
        """.trimIndent()
        val normalized = ConfigManager.importBackupJson(dirtyBackup)
        assertTrue(normalized is BackupImportResult.Success)
        val cleanCfg = (normalized as BackupImportResult.Success).config
        assertEquals(PickerMode.GOOGLE_PHOTOS, cleanCfg.resolvedMode())
        assertEquals(FilePickerMode.AOSP_DOCUMENTSUI, cleanCfg.resolvedFileMode())
        assertEquals(
            mapOf(
                "com.legacy.app" to PickerMode.DISABLED.name,
                "com.valid.app" to PickerMode.ASK_EVERY_TIME.name
            ),
            cleanCfg.perAppPhotoModes
        )
        assertEquals(
            mapOf("com.valid.file" to FilePickerMode.DISABLED.name),
            cleanCfg.perAppFileModes
        )
    }

    @Test
    fun rejectsMalformedOrIncompatibleBackupJson() {
        val invalidInputs = listOf(
            null,
            "",
            "   ",
            "not json at all",
            "[1, 2, 3]",
            "{\"unrelated\": true}",
            "{\"schemaVersion\": 99, \"config\": {}}",
            "{\"schemaVersion\": 0, \"config\": {}}",
            "{\"schemaVersion\": \"1\", \"config\": {}}",
            "{\"schemaVersion\": 1, \"config\": \"not_an_object\"}"
        )
        for (input in invalidInputs) {
            val result = ConfigManager.importBackupJson(input)
            assertTrue("Expected failure for input: $input", result is BackupImportResult.Failure)
        }
    }
}
