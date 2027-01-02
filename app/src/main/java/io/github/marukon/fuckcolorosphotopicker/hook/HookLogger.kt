package io.github.marukon.fuckcolorosphotopicker.hook

import android.content.Context
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.marukon.fuckcolorosphotopicker.data.LogLevel

object HookLogger {
    private const val TAG = "FuckColorOSPicker"

    @Volatile
    private var moduleRef: XposedModule? = null

    fun init(module: XposedModule) {
        moduleRef = module
    }

    fun i(message: String, source: String = "module", contextHint: Context? = null) {
        val line = "[$TAG] $message"
        try {
            moduleRef?.log(Log.INFO, TAG, message) ?: Log.i(TAG, line)
        } catch (_: Throwable) {
            Log.i(TAG, line)
        }
        HookTelemetryReporter.enqueueLog(LogLevel.INFO, source, message, contextHint)
    }

    fun w(message: String, source: String = "module", contextHint: Context? = null) {
        val line = "[$TAG] $message"
        try {
            moduleRef?.log(Log.WARN, TAG, message) ?: Log.w(TAG, line)
        } catch (_: Throwable) {
            Log.w(TAG, line)
        }
        HookTelemetryReporter.enqueueLog(LogLevel.WARN, source, message, contextHint)
    }

    fun e(
        message: String,
        t: Throwable? = null,
        source: String = "module",
        contextHint: Context? = null
    ) {
        try {
            if (t != null) {
                moduleRef?.log(Log.ERROR, TAG, message, t) ?: Log.e(TAG, message, t)
            } else {
                moduleRef?.log(Log.ERROR, TAG, message) ?: Log.e(TAG, message)
            }
        } catch (_: Throwable) {
            Log.e(TAG, message, t)
        }
        val detail = if (t != null) {
            val errMsg = t.message?.takeIf { it.isNotBlank() }
            if (errMsg != null) "$message (${t.javaClass.simpleName}: $errMsg)" else "$message (${t.javaClass.simpleName})"
        } else {
            message
        }
        HookTelemetryReporter.enqueueLog(LogLevel.ERROR, source, detail, contextHint)
    }
}
