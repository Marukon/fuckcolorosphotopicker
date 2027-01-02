package io.github.marukon.fuckcolorosphotopicker.hook

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam
import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.HookHealthState
import io.github.marukon.fuckcolorosphotopicker.data.HookTargetKey
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

class PhotoPickerHookEntry : XposedModule() {

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    private val systemServerHooked = AtomicBoolean(false)

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        super.onModuleLoaded(param)
        HookLogger.init(this)
        initRemotePrefs()
        HookLogger.i("onModuleLoaded: process=${param.processName}, remotePrefs=${remotePrefs != null}")
    }

    override fun onSystemServerStarting(param: SystemServerStartingParam) {
        super.onSystemServerStarting(param)
        HookLogger.init(this)
        if (remotePrefs == null) {
            initRemotePrefs()
        }
        hookSystemServerFilePickerPolicy(param.classLoader)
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
            ConfigManager.COLOROS_FILEMANAGER_PKG -> {
                hookColorOSFileManager(param.classLoader)
            }
            "android", "system" -> {
                hookSystemServerFilePickerPolicy(param.classLoader)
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

    private fun resolveCallerPackage(activity: Activity): String? {
        val candidates = buildList<String?> {
            add(runCatching { activity.callingPackage }.getOrNull())
            add(runCatching { activity.callingActivity?.packageName }.getOrNull())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(runCatching { activity.launchedFromPackage }.getOrNull())
            }
            val ref = runCatching { activity.referrer }.getOrNull()
            if (ref != null && ref.scheme == "android-app") {
                add(ref.host)
            }
        }
        return IntentRewriter.pickEffectiveCaller(candidates)
    }

    private fun hookSelfActiveFlag(classLoader: ClassLoader) {
        try {
            val clazz = Class.forName(
                "io.github.marukon.fuckcolorosphotopicker.data.ConfigManager",
                false,
                classLoader
            )
            val method = clazz.getDeclaredMethod("isSelfHooked").apply { isAccessible = true }
            hook(method)
                .setPriority(XposedInterface.PRIORITY_HIGHEST)
                .intercept { true }
            HookLogger.i("Hooked ConfigManager.isSelfHooked successfully")
        } catch (t: Throwable) {
            HookLogger.e("Failed to hook ConfigManager.isSelfHooked", t)
        }
    }

    private fun findOnCreateMethod(startClass: Class<*>): Method? {
        var current: Class<*>? = startClass
        while (current != null && current != Any::class.java) {
            try {
                return current.getDeclaredMethod("onCreate", Bundle::class.java).apply {
                    isAccessible = true
                }
            } catch (_: NoSuchMethodException) {
                current = current.superclass
            }
        }
        return null
    }

    private fun hookSystemServerFilePickerPolicy(classLoader: ClassLoader) {
        if (!systemServerHooked.compareAndSet(false, true)) return
        val policyClassName = "com.android.server.pm.OplusDefaultAppPolicyManager"
        try {
            val policyClass = Class.forName(
                policyClassName,
                false,
                classLoader
            )
            val methods = policyClass.declaredMethods.filter {
                it.name == "interceptPickerIntent" && it.parameterTypes.any { p -> p == Intent::class.java }
            }
            if (methods.isEmpty()) {
                val reason = "Method interceptPickerIntent not found on $policyClassName"
                HookLogger.e(reason, source = HookTargetKey.SYSTEM_SERVER.key)
                HookTelemetryReporter.reportHealth(
                    target = HookTargetKey.SYSTEM_SERVER,
                    state = HookHealthState.FAILED,
                    hookTarget = "$policyClassName.interceptPickerIntent",
                    errorMessage = reason
                )
                return
            }
            for (method in methods) {
                method.isAccessible = true
                hook(method)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .intercept { chain ->
                        val result = chain.proceed()
                        try {
                            HookTelemetryReporter.flushAsync()
                            val resolveInfo = result as? ResolveInfo ?: return@intercept result
                            val pkg = resolveInfo.activityInfo?.packageName
                            if (pkg != ConfigManager.COLOROS_FILEMANAGER_PKG) {
                                return@intercept result
                            }
                            val intent = chain.args.firstOrNull { it is Intent } as? Intent
                            val bypass = intent?.getBooleanExtra(IntentRewriter.EXTRA_BYPASS, false) == true
                            val config = currentConfig()
                            if (config.debugLog) {
                                HookLogger.i(
                                    "[system_server] interceptPickerIntent hit filemanager: " +
                                        "action=${intent?.action}, type=${intent?.type}, " +
                                        "fileMode=${config.resolvedFileMode()}, bypass=$bypass",
                                    source = HookTargetKey.SYSTEM_SERVER.key
                                )
                            }
                            if (IntentRewriter.shouldBlockSystemFileManagerHijack(config, bypass)) {
                                HookLogger.i(
                                    "[system_server] blocked ColorOS filemanager override -> " +
                                        "native documentsui (action=${intent?.action})",
                                    source = HookTargetKey.SYSTEM_SERVER.key
                                )
                                return@intercept null
                            }
                        } catch (t: Throwable) {
                            HookLogger.e(
                                "[system_server] error in interceptPickerIntent hook",
                                t,
                                source = HookTargetKey.SYSTEM_SERVER.key
                            )
                        }
                        result
                    }
            }
            val targetName = "OplusDefaultAppPolicyManager.interceptPickerIntent (${methods.size})"
            HookLogger.i("Hooked $targetName", source = HookTargetKey.SYSTEM_SERVER.key)
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.SYSTEM_SERVER,
                state = HookHealthState.BOUND,
                hookTarget = targetName
            )
        } catch (t: Throwable) {
            val reason = formatThrowable(t)
            HookLogger.e("OplusDefaultAppPolicyManager unavailable", t, source = HookTargetKey.SYSTEM_SERVER.key)
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.SYSTEM_SERVER,
                state = HookHealthState.FAILED,
                hookTarget = policyClassName,
                errorMessage = reason
            )
        }
    }

    private fun hookColorOSPhotopicker(classLoader: ClassLoader) {
        val targetClassName = "com.android.photopicker.MainActivity"
        try {
            val mainActivityClass = Class.forName(
                targetClassName,
                false,
                classLoader
            )
            val onCreate = findOnCreateMethod(mainActivityClass)
            if (onCreate == null) {
                val reason = "Could not locate onCreate(Bundle) on $targetClassName"
                HookLogger.e(reason, source = "photopicker")
                HookTelemetryReporter.reportHealth(
                    target = HookTargetKey.PHOTOPICKER,
                    state = HookHealthState.FAILED,
                    hookTarget = "$targetClassName.onCreate",
                    errorMessage = reason
                )
                return
            }

            hook(onCreate)
                .setPriority(XposedInterface.PRIORITY_HIGHEST)
                .intercept { chain ->
                    val activity = chain.thisObject as Activity
                    HookTelemetryReporter.flushAsync(activity.applicationContext)
                    val incoming = activity.intent
                    val callerPackage = resolveCallerPackage(activity)
                    val config = currentConfig()
                    val target = tryBuildPhotoRedirectIntent(
                        incoming = incoming,
                        config = config,
                        callerPackage = callerPackage,
                        pm = activity.packageManager,
                        sourceTag = "photopicker",
                        contextHint = activity.applicationContext
                    )

                    val result = chain.proceed()
                    forwardAndFinish(activity, target, "photopicker")
                    result
                }
            val hookTarget = "${onCreate.declaringClass.name}.onCreate"
            HookLogger.i("Hooked $hookTarget successfully", source = "photopicker")
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.PHOTOPICKER,
                state = HookHealthState.BOUND,
                hookTarget = hookTarget
            )
        } catch (t: Throwable) {
            val reason = formatThrowable(t)
            HookLogger.e("Failed to hook $targetClassName", t, source = "photopicker")
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.PHOTOPICKER,
                state = HookHealthState.FAILED,
                hookTarget = targetClassName,
                errorMessage = reason
            )
        }
    }

    private fun hookColorOSFileManager(classLoader: ClassLoader) {
        var primaryFailureReason: String? = null
        val primaryClass = try {
            Class.forName(ConfigManager.COLOROS_FILEMANAGER_PICKER_CLS, false, classLoader)
        } catch (t: Throwable) {
            primaryFailureReason = "Primary class ${ConfigManager.COLOROS_FILEMANAGER_PICKER_CLS} unavailable: ${formatThrowable(t)}"
            null
        }

        if (primaryClass != null) {
            val onCreate = findOnCreateMethod(primaryClass)
            if (onCreate != null) {
                try {
                    hook(onCreate)
                        .setPriority(XposedInterface.PRIORITY_HIGHEST)
                        .intercept { chain ->
                            val activity = chain.thisObject as Activity
                            HookTelemetryReporter.flushAsync(activity.applicationContext)
                            val target = tryBuildFileRedirectIntent(
                                incoming = activity.intent,
                                config = currentConfig(),
                                callerPackage = resolveCallerPackage(activity),
                                pm = activity.packageManager,
                                sourceTag = "filemanager",
                                contextHint = activity.applicationContext
                            )
                            val result = chain.proceed()
                            forwardAndFinish(activity, target, "filemanager")
                            result
                        }
                    val hookTarget = "${onCreate.declaringClass.name}.onCreate"
                    HookLogger.i("Hooked $hookTarget successfully", source = "filemanager")
                    HookTelemetryReporter.reportHealth(
                        target = HookTargetKey.FILEMANAGER,
                        state = HookHealthState.BOUND,
                        hookTarget = hookTarget
                    )
                    return
                } catch (t: Throwable) {
                    primaryFailureReason = "Failed to hook PickerActivity (${formatThrowable(t)})"
                    HookLogger.e(
                        "Failed to hook PickerActivity, falling back to Activity.onCreate",
                        t,
                        source = "filemanager"
                    )
                }
            } else {
                primaryFailureReason = "Could not locate onCreate(Bundle) on ${ConfigManager.COLOROS_FILEMANAGER_PICKER_CLS}"
            }
        }

        try {
            val onCreate = Activity::class.java.getDeclaredMethod("onCreate", Bundle::class.java).apply {
                isAccessible = true
            }
            hook(onCreate)
                .setPriority(XposedInterface.PRIORITY_HIGHEST)
                .intercept { chain ->
                    val activity = chain.thisObject as Activity
                    HookTelemetryReporter.flushAsync(activity.applicationContext)
                    val incoming = activity.intent
                    val target = if (IntentRewriter.isFilePickerAction(incoming?.action)) {
                        tryBuildFileRedirectIntent(
                            incoming = incoming,
                            config = currentConfig(),
                            callerPackage = resolveCallerPackage(activity),
                            pm = activity.packageManager,
                            sourceTag = "filemanager:${activity.javaClass.simpleName}",
                            contextHint = activity.applicationContext
                        )
                    } else {
                        null
                    }
                    val result = chain.proceed()
                    forwardAndFinish(activity, target, "filemanager")
                    result
                }
            val fallbackReason = primaryFailureReason
                ?: "Primary PickerActivity hook unavailable; using Activity.onCreate fallback"
            HookLogger.w(
                "Hooked Activity.onCreate fallback inside com.coloros.filemanager ($fallbackReason)",
                source = "filemanager"
            )
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.FILEMANAGER,
                state = HookHealthState.FALLBACK,
                hookTarget = "android.app.Activity.onCreate (fallback)",
                errorMessage = fallbackReason
            )
        } catch (t: Throwable) {
            val reason = formatThrowable(t)
            HookLogger.e("Failed to hook com.coloros.filemanager", t, source = "filemanager")
            HookTelemetryReporter.reportHealth(
                target = HookTargetKey.FILEMANAGER,
                state = HookHealthState.FAILED,
                hookTarget = ConfigManager.COLOROS_FILEMANAGER_PICKER_CLS,
                errorMessage = reason
            )
        }
    }

    private fun forwardAndFinish(activity: Activity, target: Intent?, sourceTag: String) {
        if (target == null || activity.isFinishing) return
        val appContext = runCatching { activity.applicationContext }.getOrNull()
        try {
            target.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
            target.removeFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            check(target.selector == null) { "Refusing to forward Intent with non-null selector" }
            check(target.clipData == null) { "Refusing to forward Intent with non-null clipData" }
            activity.startActivity(target)
            activity.finish()
            suppressTransition(activity)
            HookLogger.i(
                "[$sourceTag] forwarded -> component=${target.component}, " +
                    "pkg=${target.`package`}, action=${target.action}, type=${target.type}",
                source = sourceTag,
                contextHint = appContext
            )
        } catch (t: Throwable) {
            HookLogger.e(
                "[$sourceTag] failed to forward intent (component=${target.component}, pkg=${target.`package`}, action=${target.action})",
                t,
                source = sourceTag,
                contextHint = appContext
            )
        }
    }

    private fun formatThrowable(t: Throwable): String {
        val msg = t.message?.takeIf { it.isNotBlank() }
        return if (msg != null) "${t.javaClass.simpleName}: $msg" else t.javaClass.simpleName
    }

    private fun hookInstrumentationStartActivity(packageName: String) {
        try {
            val methods = Instrumentation::class.java.declaredMethods.filter {
                it.name == "execStartActivity" && it.parameterTypes.any { p -> p == Intent::class.java }
            }
            for (method in methods) {
                method.isAccessible = true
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
                                val config = currentConfig()
                                val target = tryBuildPhotoRedirectIntent(
                                    incoming = intent,
                                    config = config,
                                    callerPackage = packageName,
                                    pm = context.packageManager,
                                    sourceTag = "app:$packageName",
                                    contextHint = context.applicationContext
                                ) ?: tryBuildFileRedirectIntent(
                                    incoming = intent,
                                    config = config,
                                    callerPackage = packageName,
                                    pm = context.packageManager,
                                    sourceTag = "app:$packageName",
                                    contextHint = context.applicationContext
                                )
                                if (target != null) {
                                    applyIntentRewrite(intent, target)
                                    HookLogger.i(
                                        "[app:$packageName] rewritten -> component=${intent.component}, " +
                                            "action=${intent.action}, type=${intent.type}",
                                        source = "app:$packageName",
                                        contextHint = context.applicationContext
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

    private fun applyIntentRewrite(dest: Intent, src: Intent) {
        dest.action = src.action
        dest.setDataAndType(src.data, src.type)
        dest.selector = null
        dest.clipData = null
        dest.removeFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        dest.component = src.component
        dest.`package` = src.`package`
        dest.categories?.toList()?.forEach { dest.removeCategory(it) }
        src.categories?.forEach { dest.addCategory(it) }
        dest.replaceExtras(src.extras ?: Bundle())
    }

    @Suppress("DEPRECATION")
    private fun suppressTransition(activity: Activity) {
        try {
            activity.overridePendingTransition(0, 0)
        } catch (_: Throwable) {
        }
    }

    private fun tryBuildPhotoRedirectIntent(
        incoming: Intent?,
        config: PickerConfig,
        callerPackage: String?,
        pm: PackageManager,
        sourceTag: String,
        contextHint: Context? = null
    ): Intent? {
        if (incoming == null) return null
        val bypass = incoming.getBooleanExtra(IntentRewriter.EXTRA_BYPASS, false)
        val action = incoming.action
        val mime = incoming.type
        val extraMimes = incoming.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
        if (!IntentRewriter.shouldInterceptAction(action, mime, config, extraMimes, bypass)) {
            return null
        }

        val effectiveMode = config.resolvedModeForApp(callerPackage)
        val pickMax = if (incoming.hasExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX)) {
            incoming.getIntExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX, 1)
        } else {
            null
        }
        val allowMultiple = incoming.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) ||
            IntentRewriter.shouldAllowMultiple(pickMax)
        val localOnly = incoming.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)

        if (config.debugLog) {
            HookLogger.i(
                "[$sourceTag] photo incoming: caller=$callerPackage, effectiveMode=$effectiveMode, " +
                    "action=$action, type=$mime, extraMimes=${extraMimes?.joinToString()}, " +
                    "pickMax=$pickMax, allowMultiple=$allowMultiple",
                source = sourceTag,
                contextHint = contextHint
            )
        }

        if (effectiveMode == PickerMode.DISABLED) return null

        val mediaSpec = IntentRewriter.resolveMediaSpec(action, mime, extraMimes)
        val candidate = when (effectiveMode) {
            PickerMode.DISABLED -> null
            PickerMode.AOSP_PICKER -> buildAospPickerIntent(incoming, action, mediaSpec, allowMultiple, localOnly, pm)
            PickerMode.GOOGLE_PHOTOS -> buildGooglePhotosIntent(mediaSpec, allowMultiple, localOnly, pm)
            PickerMode.ASK_EVERY_TIME -> buildPhotoChooserIntent(mediaSpec, allowMultiple, localOnly)
        }

        if (candidate != null && candidate.resolveActivity(pm) == null) {
            HookLogger.w(
                "[$sourceTag] photo target unresolvable, fallback to default: " +
                    "mode=$effectiveMode, component=${candidate.component}, pkg=${candidate.`package`}",
                source = sourceTag,
                contextHint = contextHint
            )
            return null
        }
        return candidate
    }

    private fun tryBuildFileRedirectIntent(
        incoming: Intent?,
        config: PickerConfig,
        callerPackage: String?,
        pm: PackageManager,
        sourceTag: String,
        contextHint: Context? = null
    ): Intent? {
        if (incoming == null) return null
        val bypass = incoming.getBooleanExtra(IntentRewriter.EXTRA_BYPASS, false)
        val action = incoming.action
        val mime = incoming.type
        val extraMimes = incoming.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
        if (!IntentRewriter.shouldInterceptFilePicker(action, config, bypass)) {
            return null
        }

        if (config.debugLog) {
            HookLogger.i(
                "[$sourceTag] file incoming: caller=$callerPackage, fileMode=${config.resolvedFileMode()}, " +
                    "action=$action, type=$mime, extraMimes=${extraMimes?.joinToString()}",
                source = sourceTag,
                contextHint = contextHint
            )
        }

        if (action == IntentRewriter.ACTION_GET_CONTENT &&
            config.interceptLegacyGetContent &&
            !IntentRewriter.isPhotoRedirectDisabled(config, callerPackage) &&
            IntentRewriter.isPureMediaRequest(mime, extraMimes)
        ) {
            val photoTarget = tryBuildPhotoRedirectIntent(
                incoming,
                config,
                callerPackage,
                pm,
                sourceTag,
                contextHint
            )
            if (photoTarget != null) return photoTarget
        }

        if (IntentRewriter.isFileRedirectDisabled(config)) return null

        val fileMode = config.resolvedFileMode()
        val candidate = when (fileMode) {
            FilePickerMode.DISABLED -> null
            FilePickerMode.AOSP_DOCUMENTSUI -> buildDocumentsUiIntent(incoming, pm)
            FilePickerMode.ASK_EVERY_TIME -> buildFileChooserIntent(incoming)
        }

        if (candidate == null && fileMode == FilePickerMode.AOSP_DOCUMENTSUI) {
            HookLogger.w(
                "[$sourceTag] file target unresolvable, fallback to default: " +
                    "mode=$fileMode, action=$action, pkg=${ConfigManager.AOSP_DOCUMENTSUI_PKG}",
                source = sourceTag,
                contextHint = contextHint
            )
            return null
        }

        if (candidate != null && candidate.resolveActivity(pm) == null) {
            HookLogger.w(
                "[$sourceTag] file target unresolvable, fallback to default: " +
                    "mode=$fileMode, component=${candidate.component}, pkg=${candidate.`package`}",
                source = sourceTag,
                contextHint = contextHint
            )
            return null
        }
        return candidate
    }

    private fun buildDocumentsUiIntent(incoming: Intent, pm: PackageManager): Intent? {
        val packages = listOf(
            ConfigManager.AOSP_DOCUMENTSUI_PKG,
            ConfigManager.GOOGLE_DOCUMENTSUI_PKG
        )
        for (pkg in packages) {
            val explicit = Intent(incoming).apply {
                component = ComponentName(pkg, ConfigManager.DOCUMENTSUI_PICK_ACTIVITY_CLS)
                `package` = pkg
                putExtra(IntentRewriter.EXTRA_BYPASS, true)
            }
            if (explicit.resolveActivity(pm) != null) {
                return explicit
            }
            val byPkg = Intent(incoming).apply {
                component = null
                `package` = pkg
                putExtra(IntentRewriter.EXTRA_BYPASS, true)
            }
            if (byPkg.resolveActivity(pm) != null) {
                return byPkg
            }
        }
        return null
    }

    private fun buildFileChooserIntent(incoming: Intent): Intent {
        val inner = Intent(incoming).apply {
            component = null
            `package` = null
            putExtra(IntentRewriter.EXTRA_BYPASS, true)
        }
        return Intent(Intent.ACTION_CHOOSER).apply {
            putExtra(Intent.EXTRA_INTENT, inner)
            putExtra(Intent.EXTRA_TITLE, ChooserStrings.fileChooserTitle())
        }
    }

    @Suppress("DEPRECATION")
    private fun extractAospPickerOptionExtras(incoming: Intent): Map<String, Any?> {
        val bundle = runCatching { incoming.extras }.getOrNull() ?: return emptyMap()
        val result = HashMap<String, Any?>(IntentRewriter.AOSP_PICKER_OPTION_EXTRA_KEYS.size)
        for (key in IntentRewriter.AOSP_PICKER_OPTION_EXTRA_KEYS) {
            runCatching {
                if (bundle.containsKey(key)) {
                    result[key] = bundle.get(key)
                }
            }
        }
        return result
    }

    private fun buildAospPickerIntent(
        incoming: Intent,
        action: String?,
        mediaSpec: ResolvedMediaSpec,
        allowMultiple: Boolean,
        localOnly: Boolean,
        pm: PackageManager
    ): Intent {
        val spec = IntentRewriter.buildAospPickerSpec(
            action = action,
            mediaSpec = mediaSpec,
            allowMultiple = allowMultiple,
            localOnly = localOnly,
            incomingExtras = extractAospPickerOptionExtras(incoming)
        )

        fun baseIntent(): Intent = Intent(spec.action).apply {
            type = spec.mimeType
            spec.categories.forEach { addCategory(it) }
            if (spec.extraMimeTypes != null) {
                putExtra(Intent.EXTRA_MIME_TYPES, spec.extraMimeTypes)
            }
            if (spec.allowMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            if (spec.localOnly) {
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }
            spec.pickImagesMax?.let { putExtra(IntentRewriter.EXTRA_PICK_IMAGES_MAX, it) }
            spec.pickImagesLaunchTab?.let { putExtra(IntentRewriter.EXTRA_PICK_IMAGES_LAUNCH_TAB, it) }
            spec.pickImagesAccentColor?.let { putExtra(IntentRewriter.EXTRA_PICK_IMAGES_ACCENT_COLOR, it) }
            spec.pickImagesInOrder?.let { putExtra(IntentRewriter.EXTRA_PICK_IMAGES_IN_ORDER, it) }
        }

        val explicit = baseIntent().apply {
            component = ComponentName(spec.targetPackage, spec.targetClass)
            `package` = spec.targetPackage
        }

        if (explicit.resolveActivity(pm) != null) {
            return explicit
        }

        return baseIntent().apply {
            `package` = spec.targetPackage
        }
    }

    private fun buildGooglePhotosIntent(
        mediaSpec: ResolvedMediaSpec,
        allowMultiple: Boolean,
        localOnly: Boolean,
        pm: PackageManager
    ): Intent {
        fun baseIntent(): Intent = Intent(IntentRewriter.ACTION_GET_CONTENT).apply {
            type = mediaSpec.mimeType
            addCategory(Intent.CATEGORY_OPENABLE)
            if (mediaSpec.extraMimeTypes != null) {
                putExtra(Intent.EXTRA_MIME_TYPES, mediaSpec.extraMimeTypes)
            }
            if (allowMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            if (localOnly) {
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }
        }

        val explicit = baseIntent().apply {
            component = ComponentName(
                ConfigManager.GOOGLE_PHOTOS_PKG,
                ConfigManager.GOOGLE_PHOTOS_PICKER_CLS
            )
        }
        if (explicit.resolveActivity(pm) != null) {
            return explicit
        }

        return baseIntent().apply {
            `package` = ConfigManager.GOOGLE_PHOTOS_PKG
        }
    }

    private fun buildPhotoChooserIntent(
        mediaSpec: ResolvedMediaSpec,
        allowMultiple: Boolean,
        localOnly: Boolean
    ): Intent {
        val inner = Intent(IntentRewriter.ACTION_GET_CONTENT).apply {
            type = mediaSpec.mimeType
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(IntentRewriter.EXTRA_BYPASS, true)
            if (mediaSpec.extraMimeTypes != null) {
                putExtra(Intent.EXTRA_MIME_TYPES, mediaSpec.extraMimeTypes)
            }
            if (allowMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            if (localOnly) {
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }
        }
        return Intent(Intent.ACTION_CHOOSER).apply {
            putExtra(Intent.EXTRA_INTENT, inner)
            putExtra(Intent.EXTRA_TITLE, ChooserStrings.photoChooserTitle())
        }
    }
}
