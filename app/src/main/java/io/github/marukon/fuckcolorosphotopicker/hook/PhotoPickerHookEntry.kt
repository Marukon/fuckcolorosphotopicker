package io.github.marukon.fuckcolorosphotopicker.hook

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

class PhotoPickerHookEntry : XposedModule() {

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        super.onModuleLoaded(param)
        HookLogger.init(this)
        initRemotePrefs()
        HookLogger.i("onModuleLoaded: process=${param.processName}, remotePrefs=${remotePrefs != null}")
    }

    override fun onPackageReady(param: PackageReadyParam) {
        super.onPackageReady(param)
        HookLogger.init(this)
        if (remotePrefs == null) {
            initRemotePrefs()
        }

        when (param.packageName) {
            "io.github.marukon.fuckcolorosphotopicker" -> {
                hookSelfActiveFlag(param.classLoader)
            }
            ConfigManager.COLOROS_PHOTOPICKER_PKG -> {
                hookColorOSPhotopicker(param.classLoader)
            }
            "android", "system" -> {
                HookLogger.i("Loaded in ${param.packageName} (no-op; hooking com.android.photopicker directly)")
            }
            else -> {
                hookInstrumentationStartActivity(param.packageName)
            }
        }
    }

    private fun initRemotePrefs() {
        try {
            remotePrefs = getRemotePreferences(ConfigManager.REMOTE_PREFS_GROUP)
        } catch (t: Throwable) {
            HookLogger.e("getRemotePreferences unavailable in this process", t)
            remotePrefs = null
        }
    }

    private fun currentConfig(): PickerConfig {
        return ConfigManager.readFromRemotePrefs(remotePrefs)
    }

    private fun hookSelfActiveFlag(classLoader: ClassLoader) {
        try {
            val clazz = Class.forName(
                "io.github.marukon.fuckcolorosphotopicker.data.ConfigManager",
                false,
                classLoader
            )
            val method = clazz.getDeclaredMethod("isSelfHooked")
            hook(method)
                .setPriority(XposedInterface.PRIORITY_HIGHEST)
                .intercept { true }
            HookLogger.i("Hooked ConfigManager.isSelfHooked successfully")
        } catch (t: Throwable) {
            HookLogger.e("Failed to hook ConfigManager.isSelfHooked", t)
        }
    }

    /**
     * Primary hook (LibXposed API 102, zero background, zero bootloop risk):
     * ColorOS 17 routes ACTION_PICK_IMAGES (priority 105) and ACTION_GET_CONTENT (alias priority 110)
     * into com.android.photopicker.MainActivity. Forward with FLAG_ACTIVITY_FORWARD_RESULT.
     */
    private fun hookColorOSPhotopicker(classLoader: ClassLoader) {
        try {
            val mainActivityClass = Class.forName(
                "com.android.photopicker.MainActivity",
                false,
                classLoader
            )
            val onCreate = mainActivityClass.getDeclaredMethod("onCreate", Bundle::class.java)
            hook(onCreate)
                .setPriority(XposedInterface.PRIORITY_HIGHEST)
                .intercept { chain ->
                    val activity = chain.thisObject as Activity
                    val incoming = activity.intent
                    val config = currentConfig()
                    val target = tryBuildRedirectIntent(incoming, config, "photopicker")

                    val result = chain.proceed()

                    if (target != null && !activity.isFinishing) {
                        try {
                            val resolved = target.resolveActivity(activity.packageManager)
                            if (resolved == null) {
                                HookLogger.i(
                                    "[photopicker] target not found, fallback to default picker: " +
                                        "component=${target.component}, action=${target.action}"
                                )
                            } else {
                                target.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                                target.removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                activity.startActivity(target)
                                activity.finish()
                                HookLogger.i(
                                    "[photopicker] forwarded -> component=${target.component}, " +
                                        "action=${target.action}, type=${target.type}"
                                )
                            }
                        } catch (t: Throwable) {
                            HookLogger.e("[photopicker] failed to forward intent", t)
                        }
                    }
                    result
                }
            HookLogger.i("Hooked com.android.photopicker.MainActivity.onCreate successfully")
        } catch (t: Throwable) {
            HookLogger.e("Failed to hook com.android.photopicker.MainActivity", t)
        }
    }

    /**
     * Secondary fallback hook when user explicitly adds specific apps to LSPosed scope.
     */
    private fun hookInstrumentationStartActivity(packageName: String) {
        try {
            val methods = Instrumentation::class.java.declaredMethods.filter {
                it.name == "execStartActivity" && it.parameterTypes.any { p -> p == Intent::class.java }
            }
            for (method in methods) {
                hook(method)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .intercept { chain ->
                        try {
                            val args = chain.args
                            val intentIdx = args.indexOfFirst { it is Intent }
                            if (intentIdx >= 0) {
                                val intent = args[intentIdx] as Intent
                                val config = currentConfig()
                                val target = tryBuildRedirectIntent(intent, config, "app:$packageName")
                                if (target != null) {
                                    intent.action = target.action
                                    intent.type = target.type
                                    intent.component = target.component
                                    intent.`package` = target.`package`
                                    target.extras?.let { intent.putExtras(it) }
                                    target.categories?.forEach { intent.addCategory(it) }
                                    HookLogger.i(
                                        "[app:$packageName] rewritten -> component=${intent.component}, " +
                                            "action=${intent.action}, type=${intent.type}"
                                    )
                                }
                            }
                        } catch (t: Throwable) {
                            HookLogger.e("Error in execStartActivity hook for $packageName", t)
                        }
                        chain.proceed()
                    }
            }
            HookLogger.i("Hooked ${methods.size} execStartActivity overloads in $packageName")
        } catch (t: Throwable) {
            HookLogger.e("Failed to hook Instrumentation in $packageName", t)
        }
    }

    private fun tryBuildRedirectIntent(
        incoming: Intent?,
        config: PickerConfig,
        sourceTag: String
    ): Intent? {
        if (incoming == null) return null
        val action = incoming.action
        val mime = incoming.type
        if (!IntentRewriter.shouldInterceptAction(action, mime, config)) return null

        val pickMax = if (incoming.hasExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX)) {
            incoming.getIntExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX, 1)
        } else {
            null
        }
        val allowMultiple = incoming.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) ||
            IntentRewriter.shouldAllowMultiple(pickMax)

        HookLogger.i(
            "[$sourceTag] incoming: mode=${config.resolvedMode()}, action=$action, " +
                "type=$mime, component=${incoming.component}, pickMax=$pickMax, allowMultiple=$allowMultiple"
        )

        if (IntentRewriter.isDiagnosticOnly(config)) return null

        val normalizedMime = IntentRewriter.normalizeMimeType(mime)
        return when (config.resolvedMode()) {
            PickerMode.LOG_ONLY -> null
            PickerMode.AOSP_PICKER -> {
                val isGetContent = action == IntentRewriter.ACTION_GET_CONTENT
                Intent(incoming).apply {
                    component = ComponentName(
                        ConfigManager.AOSP_MEDIA_MODULE_PKG,
                        if (isGetContent) {
                            ConfigManager.AOSP_GET_CONTENT_ACTIVITY_CLS
                        } else {
                            ConfigManager.AOSP_PICKER_ACTIVITY_CLS
                        }
                    )
                    `package` = ConfigManager.AOSP_MEDIA_MODULE_PKG
                    if (isGetContent && type.isNullOrBlank()) {
                        type = normalizedMime
                    }
                }
            }
            PickerMode.GOOGLE_PHOTOS -> {
                Intent(IntentRewriter.ACTION_GET_CONTENT).apply {
                    type = normalizedMime
                    addCategory(Intent.CATEGORY_OPENABLE)
                    component = ComponentName(
                        ConfigManager.GOOGLE_PHOTOS_PKG,
                        ConfigManager.GOOGLE_PHOTOS_PICKER_CLS
                    )
                    if (allowMultiple) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
            }
            PickerMode.ASK_EVERY_TIME -> {
                val inner = Intent(IntentRewriter.ACTION_GET_CONTENT).apply {
                    type = normalizedMime
                    addCategory(Intent.CATEGORY_OPENABLE)
                    if (allowMultiple) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                Intent(Intent.ACTION_CHOOSER).apply {
                    putExtra(Intent.EXTRA_INTENT, inner)
                    putExtra(Intent.EXTRA_TITLE, "选择照片来源")
                }
            }
        }
    }
}
