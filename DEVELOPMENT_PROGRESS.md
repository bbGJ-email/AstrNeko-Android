# AstrBot Mobile 开发进度记录

更新时间：2026-12-31 10:08（Asia/Shanghai）

## 当前状态

项目分支为 `milestone/android-onebot-core`，远端为私有仓库 `https://github.com/bbGJ-email/AstrNeko-Android.git`。核心 Android/OneBot/AstrBot 连接代码已完成；当前工作集中在 ARM64 PRoot 原生库、AstrBot rootfs 资产和可安装 Release 验证包。rootfs 需要 GitHub Actions 的 ARM64 buildx 环境生成，本机 Docker Desktop Linux 引擎仍不可用。

## 已完成并已验证

- Compose 管理界面、前台值守服务、Keystore AES/GCM 会话保存、Acidify AndroidBot 登录控制器、OneBot 11/12 WebSocket bridge 已落盘。
- AstrBot 使用 OneBot 11 反向 WS `127.0.0.1:6198`；公共 OneBot 端点是 `127.0.0.1:6199/ws` 或 `/onebot/v12`，同一账号只启用一个方言。
- `RootfsArchiveInstaller` 会在首启安全解压可选 `assets/astrbot/rootfs-arm64.tar.gz`，并要求 `rootfs/bin/sh` 存在；缺少 rootfs 时 UI 明确显示 degraded。
- `scripts/proot/build.sh` 固定 Termux PRoot `5.1.107.96`、talloc `2.5.0`、SHA-256 和 Android NDK `29.0.14206865`。Windows MSYS 路径转换和 clang 汇编临时文件兼容已修复：C 源用 clang 编译，`.S`/`.s` 用预处理后 `clang -cc1as` 生成对象。
- 本机 PRoot 构建成功，输出：`libproot.so` 673,296 bytes、`libproot-loader.so` 17,728 bytes、`libproot-loader32.so` 5,508 bytes；三者已进入 `app/src/main/jniLibs/arm64-v8a/`。
- `:app:assembleRelease` 成功（Gradle 9.6.1），输出 `app/build/outputs/apk/release/app-release.apk`，13,333,489 bytes。`apksigner` 验证 v2=true，Android Debug 证书 SHA-256 `13fa00c9ee4e4228370d54b6ad59ecfc6af6c590a5967b7da9145b2ba408e56d`。APK 内已确认包含三个 `lib/arm64-v8a/libproot*.so` 和 `assets/astrbot/bin/astrbot-entrypoint`。
- Release 变体当前使用本机标准 debug keystore 作为可安装验证签名；正式发布前应换成项目私钥。CI 已配置同时产出 debug 和 release-candidate artifact。
- GitHub Actions 已配置 SDK 37.2、build-tools 37.0.0、NDK 29.0.14206865、PRoot 编译、Docker buildx `linux/arm64` rootfs、APK 构建和 artifact 上传。

## 未完成项与限制

- 本机没有可用的 Docker Linux engine，不能在本机生成 ARM64 Ubuntu/Python 3.12 rootfs；CI workflow 会负责生成 `rootfs-arm64.tar.gz` 并打进构建工作区。
- 尚未在真实 Android 设备完成 QQ 登录、前台/后台存活、私聊/群聊和 OB11/OB12 round-trip；当前 ADB 也不可用。
- GitHub SSH 端口不可用，使用 HTTPS + Git Credential Manager 推送。

## 远端与订单

- 当前本地包含上一阶段未推送提交以及本轮 PRoot/CI/Release 改动，提交检查通过后推送到 `milestone/android-onebot-core`，不改写 `main`。
- kehu 订单 ID `3`（订单号 `XZ1797940766032de73`）保持 `进行中`；客户可见说明保持简短：核心功能已完成，正在完善运行环境并验证安装包，完成后交付测试包。

## 下一步

1. 提交并推送本轮 PRoot/Release/CI 修复。
2. 触发 GitHub Actions，生成带 ARM64 rootfs 的 APK artifact，并检查 workflow 结果。
3. 下载/发布可交付 APK；待用户安装到 ARM64 Android 设备后完成真实 QQ 和协议 round-trip 验证，再更新订单为已完成。
