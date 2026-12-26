package io.github.marukon.fuckcolorosphotopicker.hook

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode

class PhotoPickerHookEntry : XposedModule() {

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        super.onModuleLoaded(param)
        HookLogger.init(this)
        HookLogger.i("onModuleLoaded: process=${param.processName}, isSystemServer=${param.isSystemServer}")
    }

    override fun onSystemServerStarting(param: SystemServerStartingParam) {
        super.onSystemServerStarting(param)
        HookLogger.init(this)
        HookLogger.i("onSystemServerStarting: module loaded in system_server (diagnostic log mode)")
        hookSystemServerDiagnostics(param.classLoader)
    }

    override fun onPackageReady(param: PackageReadyParam) {
        super.onPackageReady(param)
        HookLogger.init(this)

        if (param.packageName == "io.github.marukon.fuckcolorosphotopicker") {
            hookSelfActiveFlag(param.classLoader)
        }

        if (param.packageName == "android" || param.packageName == "system") {
            hookSystemServerDiagnostics(param.classLoader)
            return
        }

        hookInstrumentationStartActivity(param.packageName)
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
                            val contextIdx = args.indexOfFirst { it is Context }
                            if (intentIdx >= 0 && contextIdx >= 0) {
                                val intent = args[intentIdx] as Intent
                                val context = args[contextIdx] as Context
                                handleOutgoingIntent(packageName, context, intent)
                            }
                        } catch (t: Throwable) {
                            HookLogger.e("Error inspecting execStartActivity in $packageName", t)
                        }
                        chain.proceed()
                    }
            }
            HookLogger.i("Hooked ${methods.size} execStartActivity overloads in $packageName")
        } catch (t: Throwable) {
            HookLogger.e("Failed to hook Instrumentation in $packageName", t)
        }
    }

    private fun hookSystemServerDiagnostics(classLoader: ClassLoader) {
        val candidates = listOf(
            "com.android.server.wm.ActivityStarter",
            "com.android.server.pm.ResolveIntentHelper"
        )
        for (className in candidates) {
            try {
                val clazz = Class.forName(className, false, classLoader)
                val methods = clazz.declaredMethods.filter {
                    it.name.contains("resolveIntent", ignoreCase = true) ||
                        it.name == "execute"
                }
                for (method in methods) {
                    if (method.parameterTypes.none { it == Intent::class.java }) continue
                    hook(method)
                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                        .intercept { chain ->
                            val intent = chain.args.firstOrNull { it is Intent } as? Intent
                            if (intent != null && (
                                    intent.action == IntentRewriter.ACTION_PICK_IMAGES ||
                                        intent.`package` == ConfigManager.COLOROS_GALLERY_PKG ||
                                        intent.component?.packageName == ConfigManager.COLOROS_GALLERY_PKG
                                    )
                            ) {
                                HookLogger.i(
                                    "[system_server] $className.${method.name}: " +
                                        "action=${intent.action}, type=${intent.type}, " +
                                        "pkg=${intent.`package`}, component=${intent.component}"
                                )
                            }
                            chain.proceed()
                        }
                }
                HookLogger.i("Hooked diagnostics on $className (${methods.size} candidates)")
            } catch (t: Throwable) {
                HookLogger.i("Skipped diagnostic class $className: ${t.message}")
            }
        }
    }

    private fun handleOutgoingIntent(packageName: String, context: Context, intent: Intent) {
        val config = ConfigManager.load(context)
        val action = intent.action
        val mime = intent.type
        if (!IntentRewriter.shouldInterceptAction(action, mime, config)) return

        val pickMax = if (intent.hasExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX)) {
            intent.getIntExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX, 1)
        } else {
            null
        }

        HookLogger.i(
            "[app:$packageName] intercept candidate: mode=${config.resolvedMode()}, " +
                "action=$action, type=$mime, pkg=${intent.`package`}, " +
                "component=${intent.component}, pickMax=$pickMax"
        )

        if (IntentRewriter.isDiagnosticOnly(config)) return

        val normalizedMime = IntentRewriter.normalizeMimeType(mime)
        when (config.resolvedMode()) {
            PickerMode.LOG_ONLY -> return
            PickerMode.GOOGLE_PHOTOS -> {
                intent.action = IntentRewriter.ACTION_GET_CONTENT
                intent.type = normalizedMime
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                intent.component = null
                intent.`package` = ConfigManager.GOOGLE_PHOTOS_PKG
                if (IntentRewriter.shouldAllowMultiple(pickMax)) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                HookLogger.i("[app:$packageName] redirected -> Google Photos ($normalizedMime)")
            }
            PickerMode.AOSP_PICKER -> {
                intent.component = null
                intent.`package` = ConfigManager.AOSP_PICKER_PKG
                HookLogger.i("[app:$packageName] redirected -> ${ConfigManager.AOSP_PICKER_PKG}")
            }
            PickerMode.ASK_EVERY_TIME -> {
                val inner = Intent(IntentRewriter.ACTION_GET_CONTENT).apply {
                    type = normalizedMime
                    addCategory(Intent.CATEGORY_OPENABLE)
                    if (IntentRewriter.shouldAllowMultiple(pickMax)) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                intent.action = Intent.ACTION_CHOOSER
                intent.type = null
                intent.component = null
                intent.`package` = null
                intent.putExtra(Intent.EXTRA_INTENT, inner)
                intent.putExtra(Intent.EXTRA_TITLE, "选择照片来源")
                HookLogger.i("[app:$packageName] redirected -> Intent.ACTION_CHOOSER ($normalizedMime)")
            }
        }
    }
}
