package io.github.marukon.fuckcolorosphotopicker

import io.github.marukon.fuckcolorosphotopicker.data.ConfigManager
import io.github.marukon.fuckcolorosphotopicker.data.FilePickerMode
import io.github.marukon.fuckcolorosphotopicker.data.PickerConfig
import io.github.marukon.fuckcolorosphotopicker.data.PickerMode
import io.github.marukon.fuckcolorosphotopicker.ui.REQUIRED_SCOPES
import io.github.marukon.fuckcolorosphotopicker.ui.ScopeReadinessState
import io.github.marukon.fuckcolorosphotopicker.ui.ServiceSnapshot
import io.github.marukon.fuckcolorosphotopicker.ui.TargetAvailability
import io.github.marukon.fuckcolorosphotopicker.ui.TestIntentKind
import io.github.marukon.fuckcolorosphotopicker.ui.buildScopeApprovalGuidance
import io.github.marukon.fuckcolorosphotopicker.ui.checkFileModeAvailability
import io.github.marukon.fuckcolorosphotopicker.ui.checkPhotoModeAvailability
import io.github.marukon.fuckcolorosphotopicker.ui.computePreflightExpectation
import io.github.marukon.fuckcolorosphotopicker.ui.formatLaunchError
import io.github.marukon.fuckcolorosphotopicker.ui.formatLaunchErrorByTypeName
import io.github.marukon.fuckcolorosphotopicker.ui.formatPickerResultText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessAndPreflightTest {

    @Test
    fun classifiesOverallPhotoAndFileReadinessConsistently() {
        val disconnected = ServiceSnapshot(connected = false)
        assertEquals(ScopeReadinessState.DISCONNECTED, disconnected.overallReadiness(isSelfHooked = false))
        assertEquals(ScopeReadinessState.DISCONNECTED, disconnected.photoReadiness(isSelfHooked = false))
        assertEquals(ScopeReadinessState.DISCONNECTED, disconnected.fileReadiness(isSelfHooked = false))

        assertEquals(ScopeReadinessState.CONNECTING, disconnected.overallReadiness(isSelfHooked = true))
        assertEquals(ScopeReadinessState.CONNECTING, disconnected.photoReadiness(isSelfHooked = true))
        assertEquals(ScopeReadinessState.CONNECTING, disconnected.fileReadiness(isSelfHooked = true))

        val noScopes = ServiceSnapshot(connected = true)
        assertEquals(ScopeReadinessState.MISSING_REQUIRED_SCOPE, noScopes.overallReadiness(false))
        assertEquals(ScopeReadinessState.MISSING_REQUIRED_SCOPE, noScopes.photoReadiness(false))
        assertEquals(ScopeReadinessState.MISSING_REQUIRED_SCOPE, noScopes.fileReadiness(false))

        val fileOnly = ServiceSnapshot(connected = true, fileScopeReady = true)
        assertEquals(ScopeReadinessState.PARTIAL_READY, fileOnly.overallReadiness(false))
        assertEquals(ScopeReadinessState.MISSING_REQUIRED_SCOPE, fileOnly.photoReadiness(false))
        assertEquals(ScopeReadinessState.PARTIAL_READY, fileOnly.fileReadiness(false))

        val allReady = ServiceSnapshot(
            connected = true,
            photoScopeReady = true,
            fileScopeReady = true,
            systemScopeReady = true
        )
        assertEquals(ScopeReadinessState.FULLY_READY, allReady.overallReadiness(false))
        assertEquals(ScopeReadinessState.FULLY_READY, allReady.photoReadiness(false))
        assertEquals(ScopeReadinessState.FULLY_READY, allReady.fileReadiness(false))
    }

    @Test
    fun requiredScopesChecklistIncludesAllThreeCorePackages() {
        val packages = REQUIRED_SCOPES.map { it.packageName }
        assertEquals(
            listOf(
                ConfigManager.COLOROS_PHOTOPICKER_PKG,
                ConfigManager.COLOROS_FILEMANAGER_PKG,
                "android"
            ),
            packages
        )
    }

    @Test
    fun buildsPostApprovalGuidanceForAppScopesAndAndroidReboot() {
        assertNull(buildScopeApprovalGuidance(emptyList()))
        assertNull(buildScopeApprovalGuidance(listOf("   ")))

        val appOnly = buildScopeApprovalGuidance(listOf(ConfigManager.COLOROS_PHOTOPICKER_PKG))
        assertNotNull(appOnly)
        assertFalse(appOnly!!.requiresReboot)
        assertTrue(appOnly.title.contains("重启目标应用"))
        assertTrue(appOnly.message.contains(ConfigManager.COLOROS_PHOTOPICKER_PKG))

        val androidOnly = buildScopeApprovalGuidance(listOf("android"))
        assertNotNull(androidOnly)
        assertTrue(androidOnly!!.requiresReboot)
        assertTrue(androidOnly.title.contains("重启设备"))
        assertTrue(androidOnly.message.contains("android"))

        val combined = buildScopeApprovalGuidance(
            listOf(ConfigManager.COLOROS_FILEMANAGER_PKG, "android")
        )
        assertNotNull(combined)
        assertTrue(combined!!.requiresReboot)
        assertEquals(1, combined.restartTargets.size)
        assertTrue(combined.message.contains(ConfigManager.COLOROS_FILEMANAGER_PKG))
        assertTrue(combined.message.contains("android"))
    }

    @Test
    fun detectsUnavailablePhotoAndFileTargets() {
        val noneReady = TargetAvailability(
            googlePhotosReady = false,
            aospPickerReady = false,
            documentsUiReady = false
        )
        val allReady = TargetAvailability(
            googlePhotosReady = true,
            aospPickerReady = true,
            documentsUiReady = true
        )

        assertNotNull(checkPhotoModeAvailability(PickerMode.GOOGLE_PHOTOS, noneReady))
        assertNotNull(checkPhotoModeAvailability(PickerMode.AOSP_PICKER, noneReady))
        assertNull(checkPhotoModeAvailability(PickerMode.ASK_EVERY_TIME, noneReady))
        assertNull(checkPhotoModeAvailability(PickerMode.DISABLED, noneReady))

        assertNull(checkPhotoModeAvailability(PickerMode.GOOGLE_PHOTOS, allReady))
        assertNull(checkPhotoModeAvailability(PickerMode.AOSP_PICKER, allReady))

        assertNotNull(checkFileModeAvailability(FilePickerMode.AOSP_DOCUMENTSUI, noneReady))
        assertNull(checkFileModeAvailability(FilePickerMode.ASK_EVERY_TIME, noneReady))
        assertNull(checkFileModeAvailability(FilePickerMode.DISABLED, noneReady))
        assertNull(checkFileModeAvailability(FilePickerMode.AOSP_DOCUMENTSUI, allReady))

        assertEquals("未安装" to false, noneReady.photoModeBadge(PickerMode.GOOGLE_PHOTOS))
        assertEquals("可用" to true, allReady.photoModeBadge(PickerMode.GOOGLE_PHOTOS))
        assertEquals("未检测到" to false, noneReady.photoModeBadge(PickerMode.AOSP_PICKER))
        assertEquals("未检测到" to false, noneReady.fileModeBadge(FilePickerMode.AOSP_DOCUMENTSUI))
        assertEquals(null to true, noneReady.fileModeBadge(FilePickerMode.ASK_EVERY_TIME))
    }

    @Test
    fun computesPhotoPreflightExpectationsAcrossModesAndActionPickToggle() {
        val readySnapshot = ServiceSnapshot(
            connected = true,
            photoScopeReady = true,
            fileScopeReady = true,
            systemScopeReady = true
        )
        val allAvailable = TargetAvailability(
            googlePhotosReady = true,
            aospPickerReady = true,
            documentsUiReady = true
        )
        val missingPhotos = TargetAvailability(
            googlePhotosReady = false,
            aospPickerReady = true,
            documentsUiReady = true
        )

        val actionPickOffCfg = PickerConfig(
            mode = PickerMode.GOOGLE_PHOTOS.name,
            interceptActionPick = false
        )
        val actionPickOff = computePreflightExpectation(
            kind = TestIntentKind.ACTION_PICK_IMAGE,
            config = actionPickOffCfg,
            snapshot = readySnapshot,
            availability = allAvailable
        )
        assertFalse(actionPickOff.willIntercept)
        assertTrue(actionPickOff.expectedRoute.contains("未开启"))

        val actionPickOnCfg = actionPickOffCfg.copy(interceptActionPick = true)
        val actionPickOn = computePreflightExpectation(
            kind = TestIntentKind.ACTION_PICK_IMAGE,
            config = actionPickOnCfg,
            snapshot = readySnapshot,
            availability = allAvailable
        )
        assertTrue(actionPickOn.willIntercept)
        assertTrue(actionPickOn.expectedRoute.contains("Google 相册"))

        val fallback = computePreflightExpectation(
            kind = TestIntentKind.PICK_IMAGES,
            config = actionPickOnCfg,
            snapshot = readySnapshot,
            availability = missingPhotos
        )
        assertFalse(fallback.willIntercept)
        assertTrue(fallback.expectedRoute.contains("回退"))

        val perAppDisabledCfg = actionPickOnCfg.withAppPhotoMode("com.example.self", PickerMode.DISABLED)
        val perAppDisabled = computePreflightExpectation(
            kind = TestIntentKind.PICK_IMAGES,
            config = perAppDisabledCfg,
            snapshot = readySnapshot,
            availability = allAvailable,
            callerPackage = "com.example.self"
        )
        assertFalse(perAppDisabled.willIntercept)
        assertTrue(perAppDisabled.expectedRoute.contains("系统默认"))
    }

    @Test
    fun computesFilePreflightExpectationsForPartialFullAndUnavailableTargets() {
        val nativeFileCfg = PickerConfig(filePickerMode = FilePickerMode.AOSP_DOCUMENTSUI.name)
        val allAvailable = TargetAvailability(true, true, documentsUiReady = true)
        val noDocsUi = TargetAvailability(true, true, documentsUiReady = false)

        val dualReady = ServiceSnapshot(connected = true, fileScopeReady = true, systemScopeReady = true)
        val dualPreflight = computePreflightExpectation(
            kind = TestIntentKind.OPEN_DOCUMENT,
            config = nativeFileCfg,
            snapshot = dualReady,
            availability = allAvailable
        )
        assertTrue(dualPreflight.willIntercept)
        assertTrue(dualPreflight.expectedRoute.contains("双层拦截"))

        val appLayerOnly = ServiceSnapshot(connected = true, fileScopeReady = true, systemScopeReady = false)
        val partialPreflight = computePreflightExpectation(
            kind = TestIntentKind.OPEN_DOCUMENT_TREE,
            config = nativeFileCfg,
            snapshot = appLayerOnly,
            availability = allAvailable
        )
        assertTrue(partialPreflight.willIntercept)
        assertTrue(partialPreflight.expectedRoute.contains("应用层"))

        val unavailableTarget = computePreflightExpectation(
            kind = TestIntentKind.CREATE_DOCUMENT,
            config = nativeFileCfg,
            snapshot = dualReady,
            availability = noDocsUi
        )
        assertFalse(unavailableTarget.willIntercept)
        assertTrue(unavailableTarget.expectedRoute.contains("回退"))

        val disconnected = ServiceSnapshot(connected = false)
        val disconnectedPreflight = computePreflightExpectation(
            kind = TestIntentKind.GET_CONTENT_FILE,
            config = nativeFileCfg,
            snapshot = disconnected,
            availability = allAvailable
        )
        assertFalse(disconnectedPreflight.willIntercept)
        assertTrue(disconnectedPreflight.expectedRoute.contains("未连接"))
    }

    @Test
    fun formatsPickerResultsWithAuthorityAndPreflightAndSanitizesLaunchErrors() {
        val preflight = computePreflightExpectation(
            kind = TestIntentKind.PICK_IMAGES,
            config = PickerConfig(mode = PickerMode.GOOGLE_PHOTOS.name),
            snapshot = ServiceSnapshot(connected = true, photoScopeReady = true),
            availability = TargetAvailability(googlePhotosReady = true, aospPickerReady = true, documentsUiReady = true)
        )

        val success = formatPickerResultText(
            resultOk = true,
            itemCount = 2,
            uriAuthority = "com.google.android.apps.photos.contentprovider",
            preflight = preflight
        )
        assertTrue(success.contains("PICK_IMAGES"))
        assertTrue(success.contains("2 项"))
        assertTrue(success.contains("com.google.android.apps.photos.contentprovider"))
        assertTrue(success.contains("Google 相册"))

        val cancelled = formatPickerResultText(
            resultOk = false,
            itemCount = 0,
            uriAuthority = null,
            preflight = preflight
        )
        assertTrue(cancelled.contains("已取消选择"))
        assertTrue(cancelled.contains("预期："))

        val rawSecretMessage = "No Activity found to handle Intent { act=internal.secret.EXTRA }"
        val genericError = formatLaunchError(IllegalStateException(rawSecretMessage), "ACTION_PICK (image/*)")
        assertFalse(genericError.contains(rawSecretMessage))
        assertTrue(genericError.contains("ACTION_PICK (image/*)"))

        val notFoundError = formatLaunchErrorByTypeName(
            "android.content.ActivityNotFoundException",
            "PICK_IMAGES"
        )
        assertTrue(notFoundError.contains("未找到可处理"))

        val securityError = formatLaunchError(SecurityException("internal uid mismatch"), "OPEN_DOCUMENT")
        assertFalse(securityError.contains("internal uid mismatch"))
        assertTrue(securityError.contains("系统拒绝启动"))
    }
}
