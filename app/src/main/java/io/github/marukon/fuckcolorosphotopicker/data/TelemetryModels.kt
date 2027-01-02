package io.github.marukon.fuckcolorosphotopicker.data

import kotlinx.serialization.Serializable

@Serializable
enum class HookTargetKey(val key: String) {
    PHOTOPICKER(ConfigManager.COLOROS_PHOTOPICKER_PKG),
    FILEMANAGER(ConfigManager.COLOROS_FILEMANAGER_PKG),
    SYSTEM_SERVER("system_server");

    companion object {
        val knownKeys: Set<String> = entries.map { it.key }.toSet()

        fun fromKey(raw: String?): HookTargetKey? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.key == raw }
        }
    }
}

@Serializable
enum class HookHealthState {
    BOUND,
    FALLBACK,
    FAILED,
    UNKNOWN
}

@Serializable
data class HookHealthRecord(
    val targetKey: String,
    val state: HookHealthState,
    val hookTarget: String,
    val errorMessage: String? = null,
    val timestampMs: Long
)

@Serializable
enum class LogLevel {
    INFO,
    WARN,
    ERROR;

    companion object {
        fun fromName(raw: String?): LogLevel {
            if (raw.isNullOrBlank()) return INFO
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INFO
        }
    }
}

@Serializable
data class ModuleLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val source: String,
    val message: String
)

@Serializable
data class TelemetrySnapshot(
    val healthByTarget: Map<String, HookHealthRecord> = emptyMap(),
    val logs: List<ModuleLogEntry> = emptyList()
)

enum class OverallModuleStatus {
    HEALTHY,
    HOOK_FAILED,
    HOOK_FALLBACK,
    SCOPES_MISSING,
    CONNECTING,
    INACTIVE
}

data class EvaluatedModuleHealth(
    val status: OverallModuleStatus,
    val failedHooks: List<HookHealthRecord>,
    val fallbackHooks: List<HookHealthRecord>
)

object DiagnosticSanitizer {
    const val MAX_MESSAGE_LENGTH = 512
    const val MAX_TARGET_LENGTH = 160
    const val MAX_SOURCE_LENGTH = 48

    private val URI_PATTERN = Regex("""(?i)\b(?:content|file)://[^\s,'"\])}>]+""")
    private val STORAGE_PATH_PATTERN = Regex(
        """(?i)/(?:storage|sdcard|mnt|data/media|data/user/\d+|emulated)/[^\s,'"\])}>]+"""
    )

    fun sanitizeText(raw: String?, maxLength: Int = MAX_MESSAGE_LENGTH): String {
        if (raw.isNullOrEmpty()) return ""
        var cleaned = raw
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()
        cleaned = URI_PATTERN.replace(cleaned, "<redacted-uri>")
        cleaned = STORAGE_PATH_PATTERN.replace(cleaned, "<redacted-path>")
        if (cleaned.length > maxLength) {
            cleaned = cleaned.take(maxLength - 3) + "..."
        }
        return cleaned
    }

    fun sanitizeNullable(raw: String?, maxLength: Int = MAX_MESSAGE_LENGTH): String? {
        val cleaned = sanitizeText(raw, maxLength)
        return cleaned.ifBlank { null }
    }

    fun sanitizeSource(raw: String?): String {
        val cleaned = sanitizeText(raw, MAX_SOURCE_LENGTH)
        return cleaned.ifBlank { "module" }
    }

    fun sanitizeHealthRecord(record: HookHealthRecord): HookHealthRecord {
        return record.copy(
            targetKey = record.targetKey.trim().take(MAX_SOURCE_LENGTH),
            hookTarget = sanitizeText(record.hookTarget, MAX_TARGET_LENGTH),
            errorMessage = sanitizeNullable(record.errorMessage, MAX_MESSAGE_LENGTH)
        )
    }

    fun sanitizeLogEntry(entry: ModuleLogEntry): ModuleLogEntry {
        return entry.copy(
            source = sanitizeSource(entry.source),
            message = sanitizeText(entry.message, MAX_MESSAGE_LENGTH)
        )
    }
}

object HookHealthEvaluator {
    fun evaluate(
        connected: Boolean,
        isSelfHooked: Boolean,
        photoScopeReady: Boolean,
        fileScopeReady: Boolean,
        systemScopeReady: Boolean,
        healthByTarget: Map<String, HookHealthRecord>
    ): EvaluatedModuleHealth {
        val activeTargets = buildList {
            if (photoScopeReady) add(HookTargetKey.PHOTOPICKER.key)
            if (fileScopeReady) add(HookTargetKey.FILEMANAGER.key)
            if (systemScopeReady) add(HookTargetKey.SYSTEM_SERVER.key)
        }
        val activeRecords = activeTargets.mapNotNull { healthByTarget[it] }
        val failed = activeRecords.filter { it.state == HookHealthState.FAILED }
        val fallback = activeRecords.filter { it.state == HookHealthState.FALLBACK }

        val allScopesReady = photoScopeReady && fileScopeReady && systemScopeReady
        val status = when {
            !connected && !isSelfHooked -> OverallModuleStatus.INACTIVE
            !connected && isSelfHooked -> OverallModuleStatus.CONNECTING
            failed.isNotEmpty() -> OverallModuleStatus.HOOK_FAILED
            fallback.isNotEmpty() -> OverallModuleStatus.HOOK_FALLBACK
            !allScopesReady -> OverallModuleStatus.SCOPES_MISSING
            else -> OverallModuleStatus.HEALTHY
        }

        return EvaluatedModuleHealth(
            status = status,
            failedHooks = failed,
            fallbackHooks = fallback
        )
    }
}
