package io.github.marukon.fuckcolorosphotopicker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.hook.IntentRewriter
import io.github.marukon.fuckcolorosphotopicker.hook.resolveExecStartActivityParamIndices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastPathActionGateTest {

    @Test
    fun isCandidateActionAcceptsOnlyTheThreeMediaPickerActions() {
        assertTrue(IntentRewriter.isCandidateAction(IntentRewriter.ACTION_PICK_IMAGES))
        assertTrue(IntentRewriter.isCandidateAction(IntentRewriter.ACTION_GET_CONTENT))
        assertTrue(IntentRewriter.isCandidateAction(IntentRewriter.ACTION_PICK))

        val nonCandidates = listOf(
            null,
            "",
            "   ",
            "android.intent.action.VIEW",
            "android.intent.action.MAIN",
            "android.intent.action.SEND",
            "android.intent.action.SEND_MULTIPLE",
            IntentRewriter.ACTION_OPEN_DOCUMENT,
            IntentRewriter.ACTION_OPEN_DOCUMENT_TREE,
            IntentRewriter.ACTION_CREATE_DOCUMENT
        )
        for (action in nonCandidates) {
            assertFalse("Expected isCandidateAction($action) to be false", IntentRewriter.isCandidateAction(action))
        }
    }

    @Test
    fun isAnyCandidateActionAcceptsPhotoAndFilePickerActionsAndRejectsNonPickerActions() {
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_PICK_IMAGES))
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_GET_CONTENT))
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_PICK))
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_OPEN_DOCUMENT))
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_OPEN_DOCUMENT_TREE))
        assertTrue(IntentRewriter.isAnyCandidateAction(IntentRewriter.ACTION_CREATE_DOCUMENT))

        val nonPickerActions = listOf(
            null,
            "",
            "android.intent.action.VIEW",
            "android.intent.action.MAIN",
            "android.intent.action.SEND"
        )
        for (action in nonPickerActions) {
            assertFalse("Expected isAnyCandidateAction($action) to be false", IntentRewriter.isAnyCandidateAction(action))
        }
    }

    @Test
    fun resolvesExecStartActivityParamIndicesOnceAndSkipsIncompleteOverloads() {
        val standardSignature = arrayOf<Class<*>>(
            Context::class.java,
            IBinder::class.java,
            IBinder::class.java,
            Activity::class.java,
            Intent::class.java,
            Int::class.javaPrimitiveType!!,
            Bundle::class.java
        )
        val resolved = resolveExecStartActivityParamIndices(standardSignature)
        assertNotNull(resolved)
        assertEquals(4, resolved!!.intentIdx)
        assertEquals(0, resolved.contextIdx)

        val activitySubtypeSignature = arrayOf<Class<*>>(
            String::class.java,
            Activity::class.java,
            Intent::class.java
        )
        val subtypeResolved = resolveExecStartActivityParamIndices(activitySubtypeSignature)
        assertNotNull(subtypeResolved)
        assertEquals(2, subtypeResolved!!.intentIdx)
        assertEquals(1, subtypeResolved.contextIdx)

        val missingIntent = arrayOf<Class<*>>(
            Context::class.java,
            IBinder::class.java,
            Array<Intent>::class.java
        )
        assertNull(resolveExecStartActivityParamIndices(missingIntent))

        val missingContext = arrayOf<Class<*>>(
            IBinder::class.java,
            Intent::class.java,
            Bundle::class.java
        )
        assertNull(resolveExecStartActivityParamIndices(missingContext))
    }

    @Test
    fun nonPickerActionsNeverReadConfigOrIntentExtras() {
        val nonPickerActions = listOf(
            null,
            "android.intent.action.VIEW",
            "android.intent.action.MAIN",
            "android.intent.action.SEND"
        )

        for (action in nonPickerActions) {
            val intercepted = IntentRewriter.shouldInterceptPhotoIntentFastPath(
                action = action,
                loadConfig = { throw AssertionError("Config must not be read for non-picker action: $action") },
                readBypass = { throw AssertionError("EXTRA_BYPASS must not be read for non-picker action: $action") },
                readMimeType = { throw AssertionError("Intent type must not be read for non-picker action: $action") },
                readExtraMimeTypes = { throw AssertionError("EXTRA_MIME_TYPES must not be read for non-picker action: $action") }
            )
            assertFalse(intercepted)
        }
    }

    @Test
    fun disabledGetContentAndPickExitAfterConfigCheckWithoutReadingExtras() {
        val disabledConfig = PickerConfig(
            interceptLegacyGetContent = false,
            interceptActionPick = false
        )

        var configReads = 0
        val getContentResult = IntentRewriter.shouldInterceptPhotoIntentFastPath(
            action = IntentRewriter.ACTION_GET_CONTENT,
            loadConfig = {
                configReads++
                disabledConfig
            },
            readBypass = { throw AssertionError("EXTRA_BYPASS must not be read when ACTION_GET_CONTENT is disabled") },
            readMimeType = { throw AssertionError("Intent type must not be read when ACTION_GET_CONTENT is disabled") },
            readExtraMimeTypes = { throw AssertionError("EXTRA_MIME_TYPES must not be read when ACTION_GET_CONTENT is disabled") }
        )
        assertFalse(getContentResult)
        assertEquals(1, configReads)

        val pickResult = IntentRewriter.shouldInterceptPhotoIntentFastPath(
            action = IntentRewriter.ACTION_PICK,
            loadConfig = {
                configReads++
                disabledConfig
            },
            readBypass = { throw AssertionError("EXTRA_BYPASS must not be read when ACTION_PICK is disabled") },
            readMimeType = { throw AssertionError("Intent type must not be read when ACTION_PICK is disabled") },
            readExtraMimeTypes = { throw AssertionError("EXTRA_MIME_TYPES must not be read when ACTION_PICK is disabled") }
        )
        assertFalse(pickResult)
        assertEquals(2, configReads)
    }

    @Test
    fun enabledPickerActionsRespectBypassAndMimeTypes() {
        val enabledConfig = PickerConfig(
            interceptLegacyGetContent = true,
            interceptActionPick = true
        )

        assertTrue(
            IntentRewriter.shouldInterceptPhotoIntentFastPath(
                action = IntentRewriter.ACTION_PICK_IMAGES,
                loadConfig = { enabledConfig },
                readBypass = { false },
                readMimeType = { null },
                readExtraMimeTypes = { null }
            )
        )

        assertFalse(
            IntentRewriter.shouldInterceptPhotoIntentFastPath(
                action = IntentRewriter.ACTION_PICK_IMAGES,
                loadConfig = { enabledConfig },
                readBypass = { true },
                readMimeType = { throw AssertionError("MIME should not be read when bypassed") },
                readExtraMimeTypes = { throw AssertionError("EXTRA_MIME_TYPES should not be read when bypassed") }
            )
        )

        assertTrue(
            IntentRewriter.shouldInterceptPhotoIntentFastPath(
                action = IntentRewriter.ACTION_GET_CONTENT,
                loadConfig = { enabledConfig },
                readBypass = { false },
                readMimeType = { "*/*" },
                readExtraMimeTypes = { arrayOf("image/*", "video/*") }
            )
        )

        assertFalse(
            IntentRewriter.shouldInterceptPhotoIntentFastPath(
                action = IntentRewriter.ACTION_PICK,
                loadConfig = { enabledConfig },
                readBypass = { false },
                readMimeType = { "application/pdf" },
                readExtraMimeTypes = { null }
            )
        )
    }

    private data class FakeIntent(
        val action: String?,
        val type: String? = null,
        private val extras: Map<String, Any?> = emptyMap()
    ) {
        var extraAccessCount: Int = 0
            private set

        fun getBooleanExtra(key: String, defaultValue: Boolean): Boolean {
            extraAccessCount++
            // Simulate BaseBundle.unparcel() work on first extra lookup
            var hash = 0
            for ((k, v) in extras) {
                hash = 31 * hash + k.hashCode() + (v?.hashCode() ?: 0)
            }
            if (hash == Int.MIN_VALUE) return defaultValue
            return extras[key] as? Boolean ?: defaultValue
        }

        @Suppress("UNCHECKED_CAST")
        fun getStringArrayExtra(key: String): Array<String>? {
            extraAccessCount++
            return extras[key] as? Array<String>
        }
    }

    private class FakeContext

    @Test
    fun benchmarkNonPickerHotPathBaselineVsPatched() {
        val iterations = 100_000
        val warmup = 10_000
        val actions = arrayOf(
            "android.intent.action.VIEW",
            "android.intent.action.MAIN",
            "android.intent.action.SEND",
            null
        )
        val sampleExtras = mapOf(
            "extra_1" to "value_1",
            "extra_2" to 42,
            "extra_3" to true,
            "extra_4" to "payload_for_activity_navigation"
        )
        val intents = Array(actions.size) { i ->
            FakeIntent(action = actions[i], type = "text/plain", extras = sampleExtras)
        }
        val fakeContext = FakeContext()
        val argsTemplates = Array(intents.size) { i ->
            arrayOf<Any?>(fakeContext, "contextThread", "token", "target", intents[i], -1, "options")
        }
        val config = PickerConfig()
        var baselineConfigReads = 0
        var patchedConfigReads = 0

        fun runBaseline(args: Array<Any?>): Boolean {
            val intentIdx = args.indexOfFirst { it is FakeIntent }
            val contextIdx = args.indexOfFirst { it is FakeContext }
            if (intentIdx < 0 || contextIdx < 0) return false
            val intent = args[intentIdx] as FakeIntent
            baselineConfigReads++
            val cfg = config
            val bypass = intent.getBooleanExtra(IntentRewriter.EXTRA_BYPASS, false)
            val extraMimes = intent.getStringArrayExtra(IntentRewriter.EXTRA_MIME_TYPES)
            return IntentRewriter.shouldInterceptAction(intent.action, intent.type, cfg, extraMimes, bypass)
        }

        val precomputedIntentIdx = 4
        val precomputedContextIdx = 0
        fun runPatched(args: Array<Any?>): Boolean {
            val intent = args[precomputedIntentIdx] as? FakeIntent ?: return false
            if (!IntentRewriter.isAnyCandidateAction(intent.action)) return false
            args[precomputedContextIdx] as? FakeContext ?: return false
            patchedConfigReads++
            val cfg = config
            if (!IntentRewriter.isActionEnabledByConfig(intent.action, cfg)) return false
            val bypass = intent.getBooleanExtra(IntentRewriter.EXTRA_BYPASS, false)
            if (bypass) return false
            val extraMimes = intent.getStringArrayExtra(IntentRewriter.EXTRA_MIME_TYPES)
            return IntentRewriter.shouldInterceptAction(intent.action, intent.type, cfg, extraMimes, bypass)
        }

        // Warmup JIT
        repeat(warmup) { i ->
            val args = argsTemplates[i and 3]
            runBaseline(args)
            runPatched(args)
        }

        // Reset counters before measurement
        val baselineIntents = Array(actions.size) { i ->
            FakeIntent(action = actions[i], type = "text/plain", extras = sampleExtras)
        }
        val baselineArgs = Array(baselineIntents.size) { i ->
            arrayOf<Any?>(fakeContext, "contextThread", "token", "target", baselineIntents[i], -1, "options")
        }
        val patchedIntents = Array(actions.size) { i ->
            FakeIntent(action = actions[i], type = "text/plain", extras = sampleExtras)
        }
        val patchedArgs = Array(patchedIntents.size) { i ->
            arrayOf<Any?>(fakeContext, "contextThread", "token", "target", patchedIntents[i], -1, "options")
        }
        baselineConfigReads = 0
        patchedConfigReads = 0

        var baselineIntercepts = 0
        val baselineStartNs = System.nanoTime()
        for (i in 0 until iterations) {
            if (runBaseline(baselineArgs[i and 3])) baselineIntercepts++
        }
        val baselineElapsedNs = System.nanoTime() - baselineStartNs

        var patchedIntercepts = 0
        val patchedStartNs = System.nanoTime()
        for (i in 0 until iterations) {
            if (runPatched(patchedArgs[i and 3])) patchedIntercepts++
        }
        val patchedElapsedNs = System.nanoTime() - patchedStartNs

        val baselineExtraAccesses = baselineIntents.sumOf { it.extraAccessCount }
        val patchedExtraAccesses = patchedIntents.sumOf { it.extraAccessCount }

        val baselineAvgNs = baselineElapsedNs.toDouble() / iterations
        val patchedAvgNs = patchedElapsedNs.toDouble() / iterations
        println(
            "Non-picker hot-path benchmark ($iterations iterations): " +
                "baseline=${"%.2f".format(baselineElapsedNs / 1_000_000.0)} ms (${"%.1f".format(baselineAvgNs)} ns/op, " +
                "configReads=$baselineConfigReads, extraAccesses=$baselineExtraAccesses) vs " +
                "patched=${"%.2f".format(patchedElapsedNs / 1_000_000.0)} ms (${"%.1f".format(patchedAvgNs)} ns/op, " +
                "configReads=$patchedConfigReads, extraAccesses=$patchedExtraAccesses)"
        )

        assertEquals(0, baselineIntercepts)
        assertEquals(0, patchedIntercepts)
        assertEquals(iterations, baselineConfigReads)
        assertEquals(iterations * 2, baselineExtraAccesses)
        assertEquals(0, patchedConfigReads)
        assertEquals(0, patchedExtraAccesses)
        assertTrue(
            "Expected patched runtime ($patchedElapsedNs ns) to be lower than baseline ($baselineElapsedNs ns)",
            patchedElapsedNs < baselineElapsedNs
        )
    }
}
