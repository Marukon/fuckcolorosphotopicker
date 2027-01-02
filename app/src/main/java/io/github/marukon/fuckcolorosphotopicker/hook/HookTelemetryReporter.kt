package io.github.marukon.fuckcolorosphotopicker.hook

import android.content.Context
import android.os.Bundle
import io.github.marukon.fuckcolorosphotopicker.data.DiagnosticSanitizer
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthRecord
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthState
import io.github.marukon.fuckcolorosphotopicker.data.HookTargetKey
import io.github.marukon.fuckcolorosphotopicker.data.LogLevel
import io.github.marukon.fuckcolorosphotopicker.data.TelemetryBuffer
import io.github.marukon.fuckcolorosphotopicker.data.TelemetryProvider
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

object HookTelemetryReporter {
    private const val MAX_PENDING_LOGS = 40

    private data class PendingLog(
        val timestampMs: Long,
        val level: LogLevel,
        val source: String,
        val message: String
    )

    private val lock = Any()
    private val pendingHealth = LinkedHashMap<String, HookHealthRecord>()
    private val pendingLogs = ArrayDeque<PendingLog>(MAX_PENDING_LOGS)

    private val executor = ThreadPoolExecutor(
        0,
        1,
        5L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(64),
        ThreadFactory { runnable ->
            Thread(runnable, "fcop-telemetry").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        },
        ThreadPoolExecutor.DiscardOldestPolicy()
    ).apply {
        allowCoreThreadTimeOut(true)
    }

    fun reportHealth(
        target: HookTargetKey,
        state: HookHealthState,
        hookTarget: String,
        errorMessage: String? = null,
        contextHint: Context? = null
    ) {
        try {
            val record = DiagnosticSanitizer.sanitizeHealthRecord(
                HookHealthRecord(
                    targetKey = target.key,
                    state = state,
                    hookTarget = hookTarget,
                    errorMessage = errorMessage,
                    timestampMs = System.currentTimeMillis()
                )
            )
            synchronized(lock) {
                pendingHealth[record.targetKey] = record
            }
            scheduleFlush(contextHint)
        } catch (_: Throwable) {
            // Never disrupt hooked processes.
        }
    }

    fun enqueueLog(
        level: LogLevel,
        source: String,
        message: String,
        contextHint: Context? = null
    ) {
        try {
            val sanitizedMsg = DiagnosticSanitizer.sanitizeText(message)
            if (sanitizedMsg.isBlank()) return
            val entry = PendingLog(
                timestampMs = System.currentTimeMillis(),
                level = level,
                source = DiagnosticSanitizer.sanitizeSource(source),
                message = sanitizedMsg
            )
            synchronized(lock) {
                if (pendingLogs.size >= MAX_PENDING_LOGS) {
                    pendingLogs.removeFirst()
                }
                pendingLogs.addLast(entry)
            }
            scheduleFlush(contextHint)
        } catch (_: Throwable) {
            // Never disrupt hooked processes.
        }
    }

    fun flushAsync(contextHint: Context? = null) {
        try {
            val hasPending = synchronized(lock) {
                pendingHealth.isNotEmpty() || pendingLogs.isNotEmpty()
            }
            if (hasPending) {
                scheduleFlush(contextHint)
            }
        } catch (_: Throwable) {
        }
    }

    private fun scheduleFlush(contextHint: Context?) {
        val appContext = runCatching { contextHint?.applicationContext ?: contextHint }.getOrNull()
        runCatching {
            executor.execute {
                flushInternal(appContext)
            }
        }
    }

    private fun flushInternal(contextHint: Context?) {
        val ctx = contextHint ?: resolveProcessContext() ?: return
        val resolver = runCatching { ctx.contentResolver }.getOrNull() ?: return

        val healthToSend: List<HookHealthRecord>
        val logsToSend: List<PendingLog>
        synchronized(lock) {
            healthToSend = pendingHealth.values.toList()
            logsToSend = pendingLogs.take(TelemetryBuffer.MAX_BATCH_SIZE)
        }

        if (healthToSend.isNotEmpty()) {
            for (record in healthToSend) {
                val bundle = Bundle().apply {
                    putString(TelemetryProvider.EXTRA_TARGET_KEY, record.targetKey)
                    putString(TelemetryProvider.EXTRA_STATE, record.state.name)
                    putString(TelemetryProvider.EXTRA_HOOK_TARGET, record.hookTarget)
                    if (record.errorMessage != null) {
                        putString(TelemetryProvider.EXTRA_ERROR_MESSAGE, record.errorMessage)
                    }
                    putLong(TelemetryProvider.EXTRA_TIMESTAMP_MS, record.timestampMs)
                }
                val delivered = runCatching {
                    val res = resolver.call(
                        TelemetryProvider.CONTENT_URI,
                        TelemetryProvider.METHOD_REPORT_HEALTH,
                        null,
                        bundle
                    )
                    res?.getBoolean(TelemetryProvider.RESULT_OK, false) == true
                }.getOrDefault(false)

                if (delivered) {
                    synchronized(lock) {
                        val current = pendingHealth[record.targetKey]
                        if (current != null && current.timestampMs <= record.timestampMs) {
                            pendingHealth.remove(record.targetKey)
                        }
                    }
                }
            }
        }

        if (logsToSend.isNotEmpty()) {
            val levels = ArrayList<String>(logsToSend.size)
            val sources = ArrayList<String>(logsToSend.size)
            val messages = ArrayList<String>(logsToSend.size)
            val timestamps = LongArray(logsToSend.size)
            logsToSend.forEachIndexed { index, item ->
                levels.add(item.level.name)
                sources.add(item.source)
                messages.add(item.message)
                timestamps[index] = item.timestampMs
            }

            val bundle = Bundle().apply {
                putStringArrayList(TelemetryProvider.EXTRA_LOG_LEVELS, levels)
                putStringArrayList(TelemetryProvider.EXTRA_LOG_SOURCES, sources)
                putStringArrayList(TelemetryProvider.EXTRA_LOG_MESSAGES, messages)
                putLongArray(TelemetryProvider.EXTRA_LOG_TIMESTAMPS, timestamps)
            }
            val delivered = runCatching {
                val res = resolver.call(
                    TelemetryProvider.CONTENT_URI,
                    TelemetryProvider.METHOD_APPEND_LOGS,
                    null,
                    bundle
                )
                res?.getBoolean(TelemetryProvider.RESULT_OK, false) == true
            }.getOrDefault(false)

            if (delivered) {
                synchronized(lock) {
                    repeat(minOf(logsToSend.size, pendingLogs.size)) {
                        pendingLogs.removeFirst()
                    }
                }
            }
        }
    }

    private fun resolveProcessContext(): Context? {
        return runCatching {
            val activityThread = Class.forName("android.app.ActivityThread")
            val currentApp = activityThread.getMethod("currentApplication").invoke(null) as? Context
            if (currentApp != null) return@runCatching currentApp

            val thread = activityThread.getMethod("currentActivityThread").invoke(null)
            if (thread != null) {
                activityThread.getMethod("getSystemContext").invoke(thread) as? Context
            } else {
                null
            }
        }.getOrNull()
    }
}
