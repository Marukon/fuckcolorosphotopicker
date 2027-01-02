package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.DeviceDiagnosticInfo
import io.github.marukon.fuckcolorosphotopicker.data.DiagnosticBundleBuilder
import io.github.marukon.fuckcolorosphotopicker.data.DiagnosticSanitizer
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthEvaluator
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthRecord
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthState
import io.github.marukon.fuckcolorosphotopicker.data.HookTargetKey
import io.github.marukon.fuckcolorosphotopicker.data.LogLevel
import io.github.marukon.fuckcolorosphotopicker.data.ModuleDiagnosticInfo
import io.github.marukon.fuckcolorosphotopicker.data.ModuleLogEntry
import io.github.marukon.fuckcolorosphotopicker.data.OverallModuleStatus
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.ScopeDiagnosticInfo
import io.github.marukon.fuckcolorosphotopicker.data.TargetAvailabilityInfo
import io.github.marukon.fuckcolorosphotopicker.data.TelemetryBuffer
import io.github.marukon.fuckcolorosphotopicker.data.TelemetrySnapshot
import io.github.marukon.fuckcolorosphotopicker.data.UidRateLimiter
import io.github.marukon.fuckcolorosphotopicker.hook.ChooserStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class TelemetryAndI18nTest {

    @Test
    fun hookHealthEvaluatorWarnsOnFailedOrFallbackHookEvenWhenScopesReady() {
        val failedRecord = HookHealthRecord(
            targetKey = HookTargetKey.PHOTOPICKER.key,
            state = HookHealthState.FAILED,
            hookTarget = "com.android.photopicker.MainActivity.onCreate",
            errorMessage = "NoSuchMethodException: onCreate",
            timestampMs = 1_700_000_000_000L
        )
        val fallbackRecord = HookHealthRecord(
            targetKey = HookTargetKey.FILEMANAGER.key,
            state = HookHealthState.FALLBACK,
            hookTarget = "android.app.Activity.onCreate (fallback)",
            errorMessage = "Primary PickerActivity not found",
            timestampMs = 1_700_000_000_100L
        )
        val boundSystem = HookHealthRecord(
            targetKey = HookTargetKey.SYSTEM_SERVER.key,
            state = HookHealthState.BOUND,
            hookTarget = "OplusDefaultAppPolicyManager.interceptPickerIntent (1)",
            timestampMs = 1_700_000_000_200L
        )

        val failedEval = HookHealthEvaluator.evaluate(
            connected = true,
            isSelfHooked = true,
            photoScopeReady = true,
            fileScopeReady = true,
            systemScopeReady = true,
            healthByTarget = mapOf(
                failedRecord.targetKey to failedRecord,
                fallbackRecord.targetKey to fallbackRecord,
                boundSystem.targetKey to boundSystem
            )
        )
        assertEquals(OverallModuleStatus.HOOK_FAILED, failedEval.status)
        assertEquals(listOf(failedRecord), failedEval.failedHooks)
        assertEquals(listOf(fallbackRecord), failedEval.fallbackHooks)

        val fallbackOnlyEval = HookHealthEvaluator.evaluate(
            connected = true,
            isSelfHooked = true,
            photoScopeReady = true,
            fileScopeReady = true,
            systemScopeReady = true,
            healthByTarget = mapOf(
                fallbackRecord.targetKey to fallbackRecord,
                boundSystem.targetKey to boundSystem
            )
        )
        assertEquals(OverallModuleStatus.HOOK_FALLBACK, fallbackOnlyEval.status)
        assertTrue(fallbackOnlyEval.failedHooks.isEmpty())
        assertEquals(listOf(fallbackRecord), fallbackOnlyEval.fallbackHooks)

        val healthyEval = HookHealthEvaluator.evaluate(
            connected = true,
            isSelfHooked = true,
            photoScopeReady = true,
            fileScopeReady = true,
            systemScopeReady = true,
            healthByTarget = mapOf(boundSystem.targetKey to boundSystem)
        )
        assertEquals(OverallModuleStatus.HEALTHY, healthyEval.status)

        val missingScopesEval = HookHealthEvaluator.evaluate(
            connected = true,
            isSelfHooked = true,
            photoScopeReady = true,
            fileScopeReady = false,
            systemScopeReady = false,
            healthByTarget = emptyMap()
        )
        assertEquals(OverallModuleStatus.SCOPES_MISSING, missingScopesEval.status)

        val connectingEval = HookHealthEvaluator.evaluate(
            connected = false,
            isSelfHooked = true,
            photoScopeReady = false,
            fileScopeReady = false,
            systemScopeReady = false,
            healthByTarget = emptyMap()
        )
        assertEquals(OverallModuleStatus.CONNECTING, connectingEval.status)

        val inactiveEval = HookHealthEvaluator.evaluate(
            connected = false,
            isSelfHooked = false,
            photoScopeReady = false,
            fileScopeReady = false,
            systemScopeReady = false,
            healthByTarget = emptyMap()
        )
        assertEquals(OverallModuleStatus.INACTIVE, inactiveEval.status)
    }

    @Test
    fun telemetryBufferEnforcesRingBufferCapBatchBoundsAndTargetAllowlist() {
        val buffer = TelemetryBuffer(maxLogs = 5)
        assertFalse(
            buffer.recordHealth(
                HookHealthRecord(
                    targetKey = "com.evil.untrusted",
                    state = HookHealthState.FAILED,
                    hookTarget = "Evil",
                    timestampMs = 1L
                )
            )
        )
        assertTrue(
            buffer.recordHealth(
                HookHealthRecord(
                    targetKey = HookTargetKey.SYSTEM_SERVER.key,
                    state = HookHealthState.BOUND,
                    hookTarget = "OplusDefaultAppPolicyManager.interceptPickerIntent",
                    timestampMs = 100L
                )
            )
        )

        val batch = (1..25).map { idx ->
            ModuleLogEntry(
                id = 0L,
                timestampMs = idx.toLong(),
                level = if (idx % 2 == 0) LogLevel.ERROR else LogLevel.INFO,
                source = "photopicker",
                message = "log-$idx"
            )
        }
        val added = buffer.appendLogs(batch)
        assertEquals(TelemetryBuffer.MAX_BATCH_SIZE, added)

        val snap = buffer.snapshot()
        assertEquals(5, snap.logs.size)
        assertEquals(listOf("log-16", "log-17", "log-18", "log-19", "log-20"), snap.logs.map { it.message })
        assertEquals(1, snap.healthByTarget.size)

        buffer.clearLogs()
        val afterClear = buffer.snapshot()
        assertTrue(afterClear.logs.isEmpty())
        assertEquals(1, afterClear.healthByTarget.size)
    }

    @Test
    fun uidRateLimiterBlocksFloodingAndResetsAfterWindow() {
        val limiter = UidRateLimiter(maxCallsPerWindow = 3, windowMs = 10_000L)
        assertTrue(limiter.allow(uid = 10050, nowMs = 1_000L))
        assertTrue(limiter.allow(uid = 10050, nowMs = 2_000L))
        assertTrue(limiter.allow(uid = 10050, nowMs = 3_000L))
        assertFalse(limiter.allow(uid = 10050, nowMs = 4_000L))
        assertTrue(limiter.allow(uid = 10051, nowMs = 4_000L))
        assertTrue(limiter.allow(uid = 10050, nowMs = 12_000L))
    }

    @Test
    fun diagnosticSanitizerRedactsUrisAndFilePathsWhilePreservingMetadata() {
        val raw = "failed to forward intent uri=content://media/external/images/media/42 " +
            "file=file:///storage/emulated/0/DCIM/Camera/IMG_2027.jpg " +
            "path=/sdcard/Download/private_tax_2027.pdf component=com.google.android.apps.photos/.Picker"
        val sanitized = DiagnosticSanitizer.sanitizeText(raw)

        assertFalse(sanitized.contains("content://"))
        assertFalse(sanitized.contains("file://"))
        assertFalse(sanitized.contains("/storage/emulated/0"))
        assertFalse(sanitized.contains("/sdcard/Download"))
        assertFalse(sanitized.contains("private_tax_2027.pdf"))
        assertTrue(sanitized.contains("<redacted-uri>"))
        assertTrue(sanitized.contains("<redacted-path>"))
        assertTrue(sanitized.contains("component=com.google.android.apps.photos/.Picker"))
    }

    @Test
    fun diagnosticBundleIncludesRequiredSectionsAndSanitizesLogs() {
        val snapshot = TelemetrySnapshot(
            healthByTarget = mapOf(
                HookTargetKey.PHOTOPICKER.key to HookHealthRecord(
                    targetKey = HookTargetKey.PHOTOPICKER.key,
                    state = HookHealthState.FAILED,
                    hookTarget = "com.android.photopicker.MainActivity.onCreate",
                    errorMessage = "ClassNotFoundException at /storage/emulated/0/secret.jpg",
                    timestampMs = 1_700_000_000_000L
                )
            ),
            logs = listOf(
                ModuleLogEntry(
                    id = 1L,
                    timestampMs = 1_700_000_000_500L,
                    level = LogLevel.ERROR,
                    source = "photopicker",
                    message = "[photopicker] failed to forward content://com.android.providers.media/123"
                )
            )
        )

        val bundle = DiagnosticBundleBuilder.build(
            device = DeviceDiagnosticInfo(
                manufacturer = "OnePlus",
                brand = "OnePlus",
                model = "PJZ110",
                device = "OP5D0DL1",
                androidRelease = "16",
                sdkInt = 36,
                buildDisplay = "PJZ110_16.0.0.100",
                oplusRomVersion = "V16.0.0",
                oppoRomVersion = null,
                oplusDisplayVersion = "ColorOS 16"
            ),
            module = ModuleDiagnosticInfo(
                packageName = "io.github.marukon.fuckcolorosphotopicker",
                versionName = "0.5.0",
                versionCode = 106,
                lsposedConnected = true,
                isSelfHooked = true,
                frameworkName = "LSPosed",
                apiVersion = 102
            ),
            scopes = ScopeDiagnosticInfo(
                photoScopeReady = true,
                fileScopeReady = true,
                systemScopeReady = true
            ),
            targetAvailability = TargetAvailabilityInfo(
                googlePhotosReady = true,
                aospPickerReady = true,
                documentsUiReady = true
            ),
            config = PickerConfig(debugLog = true),
            telemetry = snapshot,
            exportedAtMs = 1_700_000_001_000L
        )

        val json = DiagnosticBundleBuilder.formatJson(bundle)
        assertTrue(json.contains("\"model\": \"PJZ110\""))
        assertTrue(json.contains("\"oplusRomVersion\": \"V16.0.0\""))
        assertTrue(json.contains("\"apiVersion\": 102"))
        assertTrue(json.contains("\"photoScopeReady\": true"))
        assertTrue(json.contains("\"googlePhotosReady\": true"))
        assertTrue(json.contains("\"state\": \"FAILED\""))
        assertTrue(json.contains("\"targetKey\": \"system_server\""))
        assertFalse(json.contains("content://com.android.providers.media"))
        assertFalse(json.contains("/storage/emulated/0/secret.jpg"))
        assertTrue(json.contains("<redacted-uri>"))
        assertTrue(json.contains("<redacted-path>"))
    }

    @Test
    fun chooserStringsRespectActiveLocale() {
        assertEquals("Choose photo source", ChooserStrings.photoChooserTitle(Locale.US))
        assertEquals("Choose file source", ChooserStrings.fileChooserTitle(Locale.ENGLISH))
        assertEquals("Choose photo source", ChooserStrings.photoChooserTitle(Locale.UK))

        assertEquals("选择照片来源", ChooserStrings.photoChooserTitle(Locale.SIMPLIFIED_CHINESE))
        assertEquals(
            "选择文件来源",
            ChooserStrings.fileChooserTitle(Locale.Builder().setLanguage("zh").setRegion("CN").build())
        )
        assertEquals("选择照片来源", ChooserStrings.photoChooserTitle(Locale.forLanguageTag("zh-Hans-CN")))
    }

    @Test
    fun englishAndSimplifiedChineseStringResourcesHaveMatchingKeys() {
        val enFile = File("src/main/res/values/strings.xml")
        val zhFile = File("src/main/res/values-zh-rCN/strings.xml")
        assertTrue("values/strings.xml should exist", enFile.exists())
        assertTrue("values-zh-rCN/strings.xml should exist", zhFile.exists())

        val nameRegex = Regex("""<string\s+name="([^"]+)">""")
        val enKeys = nameRegex.findAll(enFile.readText()).map { it.groupValues[1] }.toSet()
        val zhKeys = nameRegex.findAll(zhFile.readText()).map { it.groupValues[1] }.toSet()

        assertEquals("English and zh-rCN string keys must match exactly", enKeys, zhKeys)
        assertTrue("Expected localized UI strings in values/strings.xml", enKeys.size >= 80)
    }
}
