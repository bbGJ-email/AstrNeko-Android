# AstrBot Mobile 开发进度记录

更新时间：2026-12-29 00:24（Asia/Shanghai）

## 当前状态

本轮工作已暂停，工作区和本记录保留，明天从 PRoot 构建修复继续。项目分支为 `milestone/android-onebot-core`，已推送到私有仓库 `https://github.com/bbGJ-email/AstrNeko-Android.git`；最近一次远端同步的合并提交为 `b0dfea03ec0bbaa70cda2d43c89ce244b893c74b`。本轮新增的 PRoot/rootfs 代码尚未提交或推送。

## 已完成并已验证

- Compose 管理界面、前台值守服务、Keystore AES/GCM 会话保存、Acidify AndroidBot 登录控制器、OneBot 11/12 WebSocket bridge 已落盘。
- AstrBot 内部连接使用 OneBot 11 反向 WS `127.0.0.1:6198`；公共 OneBot 端点是 `127.0.0.1:6199/ws` 或 `/onebot/v12`，同一账号只启用一个方言。
- AstrBot supervisor 已使用 PRoot 命令行启动 app-private ARM64 rootfs；缺少 payload 时明确显示 degraded，不宣称已运行。
- 新增 `app/src/main/java/org/astrbot/mobile/runtime/RootfsArchiveInstaller.kt`：首启读取 `assets/astrbot/rootfs-arm64.tar.gz`，在 app-private 目录安全解压，检查 tar 路径和 symlink 不越界，并要求 `rootfs/bin/sh` 存在。
- 新增 `scripts/proot/build.sh`、`scripts/proot/talloc-config.h`、`scripts/proot/talloc-compat.c`、`scripts/proot/README.md`，固定 PRoot `5.1.107.96`、talloc `2.5.0`、SHA-256 和 Android NDK `29.0.14206865`。
- `app/build.gradle.kts` 已配置 NDK 版本、`arm64-v8a` ABI 和 `useLegacyPackaging=true`；`NOTICE.md` 已记录 PRoot/talloc/Tessera 构建配方许可证。
- `.github/workflows/android.yml` 已配置 SDK/NDK 安装、PRoot 编译、Docker buildx ARM64 rootfs 生成、rootfs 资产复制和 Debug APK/运行包 artifact 上传。
- 本机 NDK 已从官方 `android-ndk-r29-windows.zip` 解压完成，`source.properties` 已存在。
- 当前代码执行 `:app:clean :app:assembleDebug` 成功（Gradle 9.6.1 本地发行版），Debug APK 约 17 MB；`apksigner` 验证 v2=true，证书为 Android Debug，SHA-256 `13fa00c9ee4e4228370d54b6ad59ecfc6af6c590a5967b7da9145b2ba408e56d`。该包未包含 rootfs/PRoot 原生库，属于开发验证包。

## 本轮最后卡点

首次本地 PRoot 构建因 Windows Schannel 报错 `CRYPT_E_NO_REVOCATION_CHECK`，脚本已加入 Windows `--ssl-no-revoke` 重试；重试继续到 talloc 编译时失败，真实错误为：

```text
fatal error: 'replace.h' file not found
```

原因：talloc 源码需要由 `lib/replace` 生成/提供 `replace.h`，当前脚本只放入了简化 `config.h`，还没有完成这一步。下一次先修正 talloc 的 cross-build（生成/包含 `replace.h` 与需要的 replace 源），再执行 `scripts/proot/build.sh`。

## 远端与订单

- GitHub SSH 22/443 仍不可用；HTTPS + Git Credential Manager 已可用，不能 force-push。
- kehu 订单 ID `3`（订单号 `XZ1797940766032de73`）保持 `进行中`。客户可见说明应保持简短：已完成核心功能与阶段性代码同步，正在完善安装包运行环境，完成验证后交付测试包。

## 明天继续顺序

1. 修复 talloc/PRoot 本地与 CI 构建，生成 `libproot.so`、`libproot-loader.so`、`libproot-loader32.so`。
2. 在 Docker ARM64 rootfs 中安装 Python 3.12、AstrBot v4.30.5 及 requirements，验证 `bin/sh` 和 `/opt/astrbot/.venv/bin/astrbot`。
3. 将已验证改动提交并推送 milestone 分支；重新构建带运行包的 APK artifact。
4. 再做真实设备的前台后台、QQ 登录、私聊/群聊与 OB11/OB12 round-trip 验证，并更新订单。
