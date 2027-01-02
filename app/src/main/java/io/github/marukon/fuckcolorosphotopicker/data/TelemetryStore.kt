package io.github.marukon.fuckcolorosphotopicker.data

import android.content.Context
import kotlinx.serialization.json.Json

class TelemetryBuffer(
    private val maxLogs: Int = MAX_LOG_ENTRIES
) {
    private val healthMap = LinkedHashMap<String, HookHealthRecord>()
    private val logEntries = ArrayDeque<ModuleLogEntry>(maxLogs.coerceAtMost(256))
    private var nextId: Long = 1L

    fun load(snapshot: TelemetrySnapshot) {
        healthMap.clear()
        for ((key, record) in snapshot.healthByTarget) {
            if (key in HookTargetKey.knownKeys) {
                healthMap[key] = DiagnosticSanitizer.sanitizeHealthRecord(record)
            }
        }
        logEntries.clear()
        val trimmed = snapshot.logs.takeLast(maxLogs)
        for (entry in trimmed) {
            logEntries.addLast(DiagnosticSanitizer.sanitizeLogEntry(entry))
            if (entry.id >= nextId) {
                nextId = entry.id + 1L
            }
        }
    }

    fun recordHealth(record: HookHealthRecord): Boolean {
        if (record.targetKey !in HookTargetKey.knownKeys) return false
        val sanitized = DiagnosticSanitizer.sanitizeHealthRecord(record)
        healthMap[sanitized.targetKey] = sanitized
        return true
    }

    fun appendLogs(entries: List<ModuleLogEntry>): Int {
        if (entries.isEmpty()) return 0
        val bounded = entries.take(MAX_BATCH_SIZE)
        var added = 0
        for (raw in bounded) {
            val sanitized = DiagnosticSanitizer.sanitizeLogEntry(raw)
            if (sanitized.message.isBlank()) continue
            val assigned = sanitized.copy(id = nextId++)
            if (logEntries.size >= maxLogs) {
                logEntries.removeFirst()
            }
            logEntries.addLast(assigned)
            added++
        }
        return added
    }

    fun clearLogs() {
        logEntries.clear()
    }

    fun clearAll() {
        healthMap.clear()
        logEntries.clear()
    }

    fun snapshot(): TelemetrySnapshot {
        return TelemetrySnapshot(
            healthByTarget = LinkedHashMap(healthMap),
            logs = logEntries.toList()
        )
    }

    companion object {
        const val MAX_LOG_ENTRIES = 200
        const val MAX_BATCH_SIZE = 20
    }
}

object TelemetryStore {
    private const val PREFS_NAME = "telemetry_store"
    private const val KEY_SNAPSHOT_JSON = "telemetry_snapshot_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    fun loadSnapshot(context: Context): TelemetrySnapshot {
        synchronized(lock) {
            return readSnapshotLocked(context)
        }
    }

    fun recordHealth(context: Context, record: HookHealthRecord): Boolean {
        synchronized(lock) {
            val buffer = TelemetryBuffer()
            buffer.load(readSnapshotLocked(context))
            val ok = buffer.recordHealth(record)
            if (ok) {
                writeSnapshotLocked(context, buffer.snapshot())
            }
            return ok
        }
    }

    fun appendLogs(context: Context, entries: List<ModuleLogEntry>): Int {
        if (entries.isEmpty()) return 0
        synchronized(lock) {
            val buffer = TelemetryBuffer()
            buffer.load(readSnapshotLocked(context))
            val added = buffer.appendLogs(entries)
            if (added > 0) {
                writeSnapshotLocked(context, buffer.snapshot())
            }
            return added
        }
    }

    fun clearLogs(context: Context) {
        synchronized(lock) {
            val buffer = TelemetryBuffer()
            buffer.load(readSnapshotLocked(context))
            buffer.clearLogs()
            writeSnapshotLocked(context, buffer.snapshot())
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            writeSnapshotLocked(context, TelemetrySnapshot())
        }
    }

    private fun readSnapshotLocked(context: Context): TelemetrySnapshot {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SNAPSHOT_JSON, null)
        }.getOrNull()
        if (raw.isNullOrBlank()) return TelemetrySnapshot()
        return runCatching {
            json.decodeFromString(TelemetrySnapshot.serializer(), raw)
        }.getOrElse {
            TelemetrySnapshot()
        }
    }

    private fun writeSnapshotLocked(context: Context, snapshot: TelemetrySnapshot) {
        runCatching {
            val encoded = json.encodeToString(TelemetrySnapshot.serializer(), snapshot)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SNAPSHOT_JSON, encoded)
                .apply()
        }
    }
}
