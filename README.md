# FuckColorOSPhotoPicker

基于现代 **LibXposed API 102** 的 ColorOS 17 照片选择器重定向模块。

- 包名：`io.github.marukon.fuckcolorosphotopicker`
- 仓库：`https://github.com/Marukon/fuckcolorosphotopicker`
- 目标：将 ColorOS 17 强制接管的一加/OPPO 系统相册选图请求，重定向到 **Android 原生照片选择器 (`com.android.photopicker`)**、**Google 相册 (`com.google.android.apps.photos`)** 或 **每次弹窗选择**。

## 当前版本 (v0.1.0)

1. App 层 Hook `Instrumentation.execStartActivity`：拦截 `android.provider.action.PICK_IMAGES`（可选同时拦截 `ACTION_GET_CONTENT` / `ACTION_PICK` 图片请求），按配置重写 Intent。
2. `system_server` 层只读诊断日志：监听 `ActivityStarter` / `ResolveIntentHelper` 中涉及 `PICK_IMAGES` 或 `com.coloros.gallery3d` 的调用，方便定位 ColorOS 17 的系统级劫持点。
3. 内置 Jetpack Compose 设置界面与快捷测试按钮（支持 `WRITE_SECURE_SETTINGS` 跨进程写入 `Settings.Global`）。

## GitHub Actions

- `CI Build & Test` (`.github/workflows/ci.yml`)：push / PR / 手动触发，自动运行单元测试、编译 Debug & 签名 Release APK、校验签名并上传 Artifact。
- `Automated Release` (`.github/workflows/release.yml`)：推送 `v*` tag 或手动触发，编译签名 Release APK 并发布到 GitHub Releases；如果配置了 `LSP_REPO_TOKEN`，还会同步发布到 `Xposed-Modules-Repo/io.github.marukon.fuckcolorosphotopicker`。

## 必需的 Actions Secrets

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
- `RELEASE_CERT_SHA256`
