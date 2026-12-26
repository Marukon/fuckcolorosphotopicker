package io.github.marukon.fuckcolorosphotopicker.hook

import android.util.Log
import io.github.libxposed.api.XposedModule

object HookLogger {
    private const val TAG = "FuckColorOSPhotoPicker"

    @Volatile
    private var moduleRef: XposedModule? = null

    fun init(module: XposedModule) {
        moduleRef = module
    }

    fun i(message: String) {
        val line = "[$TAG] $message"
        try {
            moduleRef?.log(Log.INFO, TAG, message) ?: Log.i(TAG, line)
        } catch (_: Throwable) {
            Log.i(TAG, line)
        }
    }

    fun e(message: String, t: Throwable? = null) {
        try {
            if (t != null) {
                moduleRef?.log(Log.ERROR, TAG, message, t) ?: Log.e(TAG, message, t)
            } else {
                moduleRef?.log(Log.ERROR, TAG, message) ?: Log.e(TAG, message)
            }
        } catch (_: Throwable) {
            Log.e(TAG, message, t)
        }
    }
}
