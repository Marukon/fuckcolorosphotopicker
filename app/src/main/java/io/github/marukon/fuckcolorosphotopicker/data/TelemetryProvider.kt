package io.github.marukon.fuckcolorosphotopicker.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import io.github.marukon.fuckcolorosphotopicker.BuildConfig

class UidRateLimiter(
    private val maxCallsPerWindow: Int = DEFAULT_MAX_CALLS,
    private val windowMs: Long = DEFAULT_WINDOW_MS
) {
    private val callTimestamps = HashMap<Int, ArrayDeque<Long>>()

    @Synchronized
    fun allow(uid: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val queue = callTimestamps.getOrPut(uid) { ArrayDeque() }
        val cutoff = nowMs - windowMs
        while (queue.isNotEmpty() && queue.first() < cutoff) {
            queue.removeFirst()
        }
        if (queue.size >= maxCallsPerWindow) {
            return false
        }
        queue.addLast(nowMs)
        if (callTimestamps.size > MAX_TRACKED_UIDS) {
            val staleUids = callTimestamps.entries
                .filter { it.value.isEmpty() || it.value.last() < cutoff }
                .map { it.key }
            staleUids.forEach { callTimestamps.remove(it) }
        }
        return true
    }

    companion object {
        const val DEFAULT_MAX_CALLS = 60
        const val DEFAULT_WINDOW_MS = 60_000L
        private const val MAX_TRACKED_UIDS = 64
    }
}

class TelemetryProvider : ContentProvider() {
    private val rateLimiter = UidRateLimiter()

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val result = Bundle()
        val ctx = context ?: return result.apply { putBoolean(RESULT_OK, false) }
        if (extras == null) {
            result.putBoolean(RESULT_OK, false)
            return result
        }

        val callingUid = Binder.getCallingUid()
        if (!rateLimiter.allow(callingUid)) {
            result.putBoolean(RESULT_OK, false)
            return result
        }

        when (method) {
            METHOD_REPORT_HEALTH -> {
                val targetKey = extras.getString(EXTRA_TARGET_KEY)
                val targetEnum = HookTargetKey.fromKey(targetKey)
                if (targetEnum == null || !isAuthorizedHealthReporter(callingUid, targetEnum)) {
                    result.putBoolean(RESULT_OK, false)
                    return result
                }

                val stateName = extras.getString(EXTRA_STATE)
                val state = HookHealthState.entries.firstOrNull { it.name == stateName }
                    ?: return result.apply { putBoolean(RESULT_OK, false) }
                val hookTarget = extras.getString(EXTRA_HOOK_TARGET).orEmpty()
                val errorMessage = extras.getString(EXTRA_ERROR_MESSAGE)
                val timestampMs = extras.getLong(EXTRA_TIMESTAMP_MS, System.currentTimeMillis())
                    .takeIf { it > 0L } ?: System.currentTimeMillis()

                val recorded = TelemetryStore.recordHealth(
                    ctx,
                    HookHealthRecord(
                        targetKey = targetEnum.key,
                        state = state,
                        hookTarget = hookTarget,
                        errorMessage = errorMessage,
                        timestampMs = timestampMs
                    )
                )
                result.putBoolean(RESULT_OK, recorded)
            }

            METHOD_APPEND_LOGS -> {
                val levels = extras.getStringArrayList(EXTRA_LOG_LEVELS).orEmpty()
                val sources = extras.getStringArrayList(EXTRA_LOG_SOURCES).orEmpty()
                val messages = extras.getStringArrayList(EXTRA_LOG_MESSAGES).orEmpty()
                val timestamps = extras.getLongArray(EXTRA_LOG_TIMESTAMPS)

                val count = minOf(messages.size, TelemetryBuffer.MAX_BATCH_SIZE)
                val entries = ArrayList<ModuleLogEntry>(count)
                val now = System.currentTimeMillis()
                for (i in 0 until count) {
                    val msg = messages[i]
                    if (msg.isNullOrBlank()) continue
                    val level = LogLevel.fromName(levels.getOrNull(i))
                    val source = sources.getOrNull(i) ?: callingPackage ?: "uid:$callingUid"
                    val ts = timestamps?.getOrNull(i)?.takeIf { it > 0L } ?: now
                    entries.add(
                        ModuleLogEntry(
                            id = 0L,
                            timestampMs = ts,
                            level = level,
                            source = source,
                            message = msg
                        )
                    )
                }
                val added = TelemetryStore.appendLogs(ctx, entries)
                result.putBoolean(RESULT_OK, added > 0)
                result.putInt(RESULT_ADDED_COUNT, added)
            }

            else -> {
                result.putBoolean(RESULT_OK, false)
            }
        }
        return result
    }

    private fun isAuthorizedHealthReporter(callingUid: Int, target: HookTargetKey): Boolean {
        if (callingUid == Process.SYSTEM_UID || callingUid == Process.myUid()) {
            return true
        }
        val callerPkg = callingPackage ?: return false
        return when (target) {
            HookTargetKey.SYSTEM_SERVER -> false
            HookTargetKey.PHOTOPICKER -> callerPkg == ConfigManager.COLOROS_PHOTOPICKER_PKG
            HookTargetKey.FILEMANAGER -> callerPkg == ConfigManager.COLOROS_FILEMANAGER_PKG
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "${BuildConfig.MODULE_PACKAGE_NAME}.telemetry"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")

        const val METHOD_REPORT_HEALTH = "report_health"
        const val METHOD_APPEND_LOGS = "append_logs"

        const val EXTRA_TARGET_KEY = "target_key"
        const val EXTRA_STATE = "state"
        const val EXTRA_HOOK_TARGET = "hook_target"
        const val EXTRA_ERROR_MESSAGE = "error_message"
        const val EXTRA_TIMESTAMP_MS = "timestamp_ms"

        const val EXTRA_LOG_LEVELS = "log_levels"
        const val EXTRA_LOG_SOURCES = "log_sources"
        const val EXTRA_LOG_MESSAGES = "log_messages"
        const val EXTRA_LOG_TIMESTAMPS = "log_timestamps"

        const val RESULT_OK = "ok"
        const val RESULT_ADDED_COUNT = "added_count"
    }
}
