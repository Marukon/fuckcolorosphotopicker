package io.github.marukon.fuckcolorosphotopicker.data

import android.os.Build
import io.github.marukon.fuckcolorosphotopicker.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Serializable
data class DeviceDiagnosticInfo(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val buildDisplay: String,
    val oplusRomVersion: String? = null,
    val oppoRomVersion: String? = null,
    val oplusDisplayVersion: String? = null
)

@Serializable
data class ModuleDiagnosticInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val lsposedConnected: Boolean,
    val isSelfHooked: Boolean,
    val frameworkName: String? = null,
    val apiVersion: Int? = null
)

@Serializable
data class ScopeDiagnosticInfo(
    val photoScopeReady: Boolean,
    val fileScopeReady: Boolean,
    val systemScopeReady: Boolean
)

@Serializable
data class TargetAvailabilityInfo(
    val googlePhotosReady: Boolean,
    val aospPickerReady: Boolean,
    val documentsUiReady: Boolean
)

@Serializable
data class SanitizedConfigInfo(
    val photoMode: String,
    val filePickerMode: String,
    val interceptLegacyGetContent: Boolean,
    val interceptActionPick: Boolean,
    val debugLog: Boolean,
    val perAppRuleCount: Int
)

@Serializable
data class DiagnosticBundle(
    val schemaVersion: Int = 1,
    val exportedAtIso: String,
    val exportedAtMs: Long,
    val device: DeviceDiagnosticInfo,
    val module: ModuleDiagnosticInfo,
    val scopes: ScopeDiagnosticInfo,
    val targetAvailability: TargetAvailabilityInfo,
    val config: SanitizedConfigInfo,
    val hookHealth: List<HookHealthRecord>,
    val recentLogs: List<ModuleLogEntry>
)

object DiagnosticBundleBuilder {
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun build(
        device: DeviceDiagnosticInfo,
        module: ModuleDiagnosticInfo,
        scopes: ScopeDiagnosticInfo,
        targetAvailability: TargetAvailabilityInfo,
        config: PickerConfig,
        telemetry: TelemetrySnapshot,
        exportedAtMs: Long = System.currentTimeMillis()
    ): DiagnosticBundle {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val orderedHealth = HookTargetKey.entries.map { target ->
            telemetry.healthByTarget[target.key]?.let { DiagnosticSanitizer.sanitizeHealthRecord(it) }
                ?: HookHealthRecord(
                    targetKey = target.key,
                    state = HookHealthState.UNKNOWN,
                    hookTarget = "",
                    errorMessage = null,
                    timestampMs = 0L
                )
        }

        val sanitizedLogs = telemetry.logs
            .takeLast(TelemetryBuffer.MAX_LOG_ENTRIES)
            .map { DiagnosticSanitizer.sanitizeLogEntry(it) }

        return DiagnosticBundle(
            exportedAtIso = isoFormatter.format(Date(exportedAtMs)),
            exportedAtMs = exportedAtMs,
            device = device.copy(
                buildDisplay = DiagnosticSanitizer.sanitizeText(device.buildDisplay, 160),
                oplusRomVersion = DiagnosticSanitizer.sanitizeNullable(device.oplusRomVersion, 128),
                oppoRomVersion = DiagnosticSanitizer.sanitizeNullable(device.oppoRomVersion, 128),
                oplusDisplayVersion = DiagnosticSanitizer.sanitizeNullable(device.oplusDisplayVersion, 128)
            ),
            module = module.copy(
                frameworkName = DiagnosticSanitizer.sanitizeNullable(module.frameworkName, 96)
            ),
            scopes = scopes,
            targetAvailability = targetAvailability,
            config = SanitizedConfigInfo(
                photoMode = config.resolvedMode().name,
                filePickerMode = config.resolvedFileMode().name,
                interceptLegacyGetContent = config.interceptLegacyGetContent,
                interceptActionPick = config.interceptActionPick,
                debugLog = config.debugLog,
                perAppRuleCount = config.perAppPhotoModes.size
            ),
            hookHealth = orderedHealth,
            recentLogs = sanitizedLogs
        )
    }

    fun formatJson(bundle: DiagnosticBundle): String {
        return prettyJson.encodeToString(DiagnosticBundle.serializer(), bundle)
    }

    fun collectDeviceInfo(): DeviceDiagnosticInfo {
        return DeviceDiagnosticInfo(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY.orEmpty(),
            oplusRomVersion = readSystemProperty("ro.build.version.oplusrom"),
            oppoRomVersion = readSystemProperty("ro.build.version.opporom"),
            oplusDisplayVersion = readSystemProperty("ro.oplus.display.version")
                ?: readSystemProperty("ro.rom.different.version")
        )
    }

    fun collectModuleInfo(
        lsposedConnected: Boolean,
        isSelfHooked: Boolean,
        frameworkName: String?,
        apiVersion: Int?
    ): ModuleDiagnosticInfo {
        return ModuleDiagnosticInfo(
            packageName = BuildConfig.MODULE_PACKAGE_NAME,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            lsposedConnected = lsposedConnected,
            isSelfHooked = isSelfHooked,
            frameworkName = frameworkName,
            apiVersion = apiVersion
        )
    }

    fun suggestedFileName(nowMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        return "fuckcolorospicker-diagnostic-${formatter.format(Date(nowMs))}.json"
    }

    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            val value = getMethod.invoke(null, key, "") as? String
            value?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
