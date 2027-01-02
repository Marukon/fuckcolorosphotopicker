package io.github.marukon.fuckcolorosphotopicker.ui

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.hook.IntentRewriter

internal enum class ScopeReadinessState {
    DISCONNECTED,
    CONNECTING,
    MISSING_REQUIRED_SCOPE,
    PARTIAL_READY,
    FULLY_READY
}

internal data class ServiceSnapshot(
    val connected: Boolean = false,
    val apiVersion: Int? = null,
    val frameworkName: String? = null,
    val photoScopeReady: Boolean = false,
    val fileScopeReady: Boolean = false,
    val systemScopeReady: Boolean = false
) {
    fun overallReadiness(isSelfHooked: Boolean): ScopeReadinessState {
        if (!connected) {
            return if (isSelfHooked) ScopeReadinessState.CONNECTING else ScopeReadinessState.DISCONNECTED
        }
        return when {
            photoScopeReady && fileScopeReady && systemScopeReady -> ScopeReadinessState.FULLY_READY
            photoScopeReady || fileScopeReady || systemScopeReady -> ScopeReadinessState.PARTIAL_READY
            else -> ScopeReadinessState.MISSING_REQUIRED_SCOPE
        }
    }

    fun photoReadiness(isSelfHooked: Boolean): ScopeReadinessState {
        if (!connected) {
            return if (isSelfHooked) ScopeReadinessState.CONNECTING else ScopeReadinessState.DISCONNECTED
        }
        return if (photoScopeReady) {
            ScopeReadinessState.FULLY_READY
        } else {
            ScopeReadinessState.MISSING_REQUIRED_SCOPE
        }
    }

    fun fileReadiness(isSelfHooked: Boolean): ScopeReadinessState {
        if (!connected) {
            return if (isSelfHooked) ScopeReadinessState.CONNECTING else ScopeReadinessState.DISCONNECTED
        }
        return when {
            fileScopeReady && systemScopeReady -> ScopeReadinessState.FULLY_READY
            fileScopeReady || systemScopeReady -> ScopeReadinessState.PARTIAL_READY
            else -> ScopeReadinessState.MISSING_REQUIRED_SCOPE
        }
    }
}

internal data class TargetAvailability(
    val googlePhotosReady: Boolean,
    val aospPickerReady: Boolean,
    val documentsUiReady: Boolean
) {
    fun photoModeBadge(mode: PickerMode): Pair<String?, Boolean> = when (mode) {
        PickerMode.GOOGLE_PHOTOS -> (if (googlePhotosReady) "可用" else "未安装") to googlePhotosReady
        PickerMode.AOSP_PICKER -> (if (aospPickerReady) "可用" else "未检测到") to aospPickerReady
        PickerMode.ASK_EVERY_TIME, PickerMode.DISABLED -> null to true
    }

    fun fileModeBadge(mode: FilePickerMode): Pair<String?, Boolean> = when (mode) {
        FilePickerMode.AOSP_DOCUMENTSUI -> (if (documentsUiReady) "可用" else "未检测到") to documentsUiReady
        FilePickerMode.ASK_EVERY_TIME, FilePickerMode.DISABLED -> null to true
    }
}

internal data class RequiredScopeItem(
    val packageName: String,
    val label: String,
    val note: String
)

internal val REQUIRED_SCOPES: List<RequiredScopeItem> = listOf(
    RequiredScopeItem(
        packageName = ConfigManager.COLOROS_PHOTOPICKER_PKG,
        label = "照片和视频",
        note = "照片选择器拦截"
    ),
    RequiredScopeItem(
        packageName = ConfigManager.COLOROS_FILEMANAGER_PKG,
        label = "文件管理",
        note = "应用层文件拦截"
    ),
    RequiredScopeItem(
        packageName = "android",
        label = "系统框架",
        note = "系统层文件拦截（需重启）"
    )
)

internal data class ScopeApprovalGuidance(
    val requiresReboot: Boolean,
    val restartTargets: List<String>,
    val title: String,
    val message: String
)

internal fun buildScopeApprovalGuidance(approvedScopes: List<String>): ScopeApprovalGuidance? {
    val cleaned = approvedScopes
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    if (cleaned.isEmpty()) return null

    val requiresReboot = cleaned.any { it == "android" || it == "system" }
    val restartTargets = cleaned
        .filterNot { it == "android" || it == "system" }
        .map { pkg ->
            when (pkg) {
                ConfigManager.COLOROS_PHOTOPICKER_PKG -> "照片和视频 ($pkg)"
                ConfigManager.COLOROS_FILEMANAGER_PKG -> "文件管理 ($pkg)"
                else -> pkg
            }
        }

    return when {
        requiresReboot && restartTargets.isNotEmpty() -> ScopeApprovalGuidance(
            requiresReboot = true,
            restartTargets = restartTargets,
            title = "作用域已批准，请重启设备",
            message = "已启用系统框架 (android) 与应用作用域（${restartTargets.joinToString("、")}）。请重启设备使系统层生效，并重启对应目标应用。"
        )
        requiresReboot -> ScopeApprovalGuidance(
            requiresReboot = true,
            restartTargets = emptyList(),
            title = "系统框架已批准，请重启设备",
            message = "已勾选系统框架 (android)，需重启设备后系统层文件拦截才会生效。"
        )
        else -> ScopeApprovalGuidance(
            requiresReboot = false,
            restartTargets = restartTargets,
            title = "作用域已批准，请重启目标应用",
            message = "请强行停止或重新打开 ${restartTargets.joinToString("、")}，使新勾选的作用域立即生效。"
        )
    }
}

internal data class UnavailableTargetWarning(
    val targetLabel: String,
    val title: String,
    val message: String
)

internal fun checkPhotoModeAvailability(
    mode: PickerMode,
    availability: TargetAvailability
): UnavailableTargetWarning? = when (mode) {
    PickerMode.GOOGLE_PHOTOS -> if (!availability.googlePhotosReady) {
        UnavailableTargetWarning(
            targetLabel = mode.label,
            title = "Google 相册未安装",
            message = "当前未检测到可用的 Google 相册。如果仍要保存此目标，选图时会自动回退到 ColorOS 默认选择器。"
        )
    } else {
        null
    }
    PickerMode.AOSP_PICKER -> if (!availability.aospPickerReady) {
        UnavailableTargetWarning(
            targetLabel = mode.label,
            title = "未检测到原生照片选择器",
            message = "当前未检测到 MediaProvider 原生照片选择器。如果仍要保存此目标，选图时会自动回退到 ColorOS 默认选择器。"
        )
    } else {
        null
    }
    PickerMode.ASK_EVERY_TIME, PickerMode.DISABLED -> null
}

internal fun checkFileModeAvailability(
    mode: FilePickerMode,
    availability: TargetAvailability
): UnavailableTargetWarning? = when (mode) {
    FilePickerMode.AOSP_DOCUMENTSUI -> if (!availability.documentsUiReady) {
        UnavailableTargetWarning(
            targetLabel = mode.label,
            title = "未检测到原生文件选择器",
            message = "当前未检测到系统 DocumentsUI 文件选择器。如果仍要保存此目标，文件选择时会自动回退到 ColorOS 默认选择器。"
        )
    } else {
        null
    }
    FilePickerMode.ASK_EVERY_TIME, FilePickerMode.DISABLED -> null
}

internal enum class TestIntentKind(
    val label: String,
    val action: String,
    val mimeType: String?,
    val isPhoto: Boolean
) {
    PICK_IMAGES(
        label = "PICK_IMAGES",
        action = IntentRewriter.ACTION_PICK_IMAGES,
        mimeType = null,
        isPhoto = true
    ),
    GET_CONTENT_MEDIA(
        label = "GET_CONTENT (image/*)",
        action = IntentRewriter.ACTION_GET_CONTENT,
        mimeType = "image/*",
        isPhoto = true
    ),
    ACTION_PICK_IMAGE(
        label = "ACTION_PICK (image/*)",
        action = IntentRewriter.ACTION_PICK,
        mimeType = "image/*",
        isPhoto = true
    ),
    OPEN_DOCUMENT(
        label = "OPEN_DOCUMENT",
        action = IntentRewriter.ACTION_OPEN_DOCUMENT,
        mimeType = "*/*",
        isPhoto = false
    ),
    OPEN_DOCUMENT_TREE(
        label = "OPEN_DOCUMENT_TREE",
        action = IntentRewriter.ACTION_OPEN_DOCUMENT_TREE,
        mimeType = null,
        isPhoto = false
    ),
    CREATE_DOCUMENT(
        label = "CREATE_DOCUMENT",
        action = IntentRewriter.ACTION_CREATE_DOCUMENT,
        mimeType = "text/plain",
        isPhoto = false
    ),
    GET_CONTENT_FILE(
        label = "GET_CONTENT (*/*)",
        action = IntentRewriter.ACTION_GET_CONTENT,
        mimeType = "*/*",
        isPhoto = false
    )
}

internal data class PreflightExpectation(
    val kind: TestIntentKind,
    val expectedRoute: String,
    val willIntercept: Boolean
)

internal fun computePreflightExpectation(
    kind: TestIntentKind,
    config: PickerConfig,
    snapshot: ServiceSnapshot,
    availability: TargetAvailability,
    callerPackage: String? = null
): PreflightExpectation {
    if (kind.isPhoto) {
        val shouldIntercept = IntentRewriter.shouldInterceptAction(
            action = kind.action,
            mimeType = kind.mimeType,
            config = config
        )
        if (!shouldIntercept) {
            val reason = when (kind) {
                TestIntentKind.ACTION_PICK_IMAGE -> "未开启旧版图库拦截 → 系统默认"
                TestIntentKind.GET_CONTENT_MEDIA -> "未开启传统内容选择拦截 → 系统默认"
                else -> "当前动作不拦截 → 系统默认"
            }
            return PreflightExpectation(kind = kind, expectedRoute = reason, willIntercept = false)
        }
        if (!snapshot.connected) {
            return PreflightExpectation(
                kind = kind,
                expectedRoute = "LSPosed 未连接 → 系统默认",
                willIntercept = false
            )
        }
        if (!snapshot.photoScopeReady) {
            return PreflightExpectation(
                kind = kind,
                expectedRoute = "未勾选照片作用域 → 系统默认",
                willIntercept = false
            )
        }
        return when (val effectiveMode = config.resolvedModeForApp(callerPackage)) {
            PickerMode.DISABLED -> PreflightExpectation(
                kind = kind,
                expectedRoute = "规则为保持系统默认 → 系统默认",
                willIntercept = false
            )
            PickerMode.GOOGLE_PHOTOS -> if (availability.googlePhotosReady) {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "转发至 ${effectiveMode.shortLabel}",
                    willIntercept = true
                )
            } else {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "Google 相册不可用 → 回退至 ColorOS 默认",
                    willIntercept = false
                )
            }
            PickerMode.AOSP_PICKER -> if (availability.aospPickerReady) {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "转发至 ${effectiveMode.shortLabel}",
                    willIntercept = true
                )
            } else {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "原生照片选择器不可用 → 回退至 ColorOS 默认",
                    willIntercept = false
                )
            }
            PickerMode.ASK_EVERY_TIME -> PreflightExpectation(
                kind = kind,
                expectedRoute = "弹出系统选择器列表",
                willIntercept = true
            )
        }
    }

    val isFileAction = IntentRewriter.shouldInterceptFilePicker(kind.action, config)
    if (!isFileAction || IntentRewriter.isFileRedirectDisabled(config)) {
        return PreflightExpectation(
            kind = kind,
            expectedRoute = "文件模式为保持系统默认 → 系统默认",
            willIntercept = false
        )
    }
    if (!snapshot.connected) {
        return PreflightExpectation(
            kind = kind,
            expectedRoute = "LSPosed 未连接 → 系统默认",
            willIntercept = false
        )
    }
    if (!snapshot.fileScopeReady && !snapshot.systemScopeReady) {
        return PreflightExpectation(
            kind = kind,
            expectedRoute = "缺少文件与系统作用域 → 系统默认",
            willIntercept = false
        )
    }

    return when (config.resolvedFileMode()) {
        FilePickerMode.DISABLED -> PreflightExpectation(
            kind = kind,
            expectedRoute = "文件模式为保持系统默认 → 系统默认",
            willIntercept = false
        )
        FilePickerMode.AOSP_DOCUMENTSUI -> {
            if (!availability.documentsUiReady) {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "原生文件选择器不可用 → 回退至 ColorOS 默认",
                    willIntercept = false
                )
            } else if (snapshot.fileScopeReady && snapshot.systemScopeReady &&
                IntentRewriter.shouldBlockSystemFileManagerHijack(config)
            ) {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "双层拦截至 Android 原生文件选择",
                    willIntercept = true
                )
            } else if (snapshot.fileScopeReady) {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "应用层转发至原生文件选择（未勾系统框架）",
                    willIntercept = true
                )
            } else {
                PreflightExpectation(
                    kind = kind,
                    expectedRoute = "已勾系统框架，但缺少文件管理作用域",
                    willIntercept = false
                )
            }
        }
        FilePickerMode.ASK_EVERY_TIME -> if (snapshot.fileScopeReady) {
            PreflightExpectation(
                kind = kind,
                expectedRoute = "弹出系统文件选择器列表",
                willIntercept = true
            )
        } else {
            PreflightExpectation(
                kind = kind,
                expectedRoute = "缺少文件管理作用域 → 可能回退至系统默认",
                willIntercept = false
            )
        }
    }
}

internal fun formatPickerResultText(
    resultOk: Boolean,
    itemCount: Int,
    uriAuthority: String?,
    preflight: PreflightExpectation?
): String {
    val labelPrefix = preflight?.let { "${it.kind.label}：" } ?: ""
    val expectedLine = preflight?.let { "\n预期：${it.expectedRoute}" } ?: ""
    if (!resultOk) {
        return "${labelPrefix}已取消选择$expectedLine"
    }
    if (itemCount <= 0) {
        return "${labelPrefix}返回成功但无数据$expectedLine"
    }
    val authorityLabel = uriAuthority?.takeIf { it.isNotBlank() } ?: "未知"
    return "${labelPrefix}返回 $itemCount 项 · 来源：$authorityLabel$expectedLine"
}

internal fun formatLaunchError(throwable: Throwable, testLabel: String? = null): String {
    return formatLaunchErrorByTypeName(throwable.javaClass.name, testLabel)
}

internal fun formatLaunchErrorByTypeName(exceptionClassName: String?, testLabel: String? = null): String {
    val target = testLabel?.takeIf { it.isNotBlank() } ?: "选择器测试"
    return when (exceptionClassName) {
        "android.content.ActivityNotFoundException" ->
            "未找到可处理「$target」的应用，请确认目标或系统选择器已安装并启用。"
        "java.lang.SecurityException" ->
            "系统拒绝启动「$target」，目标组件可能未导出或缺少权限。"
        else ->
            "无法启动「$target」，请检查选择器配置后重试。"
    }
}
