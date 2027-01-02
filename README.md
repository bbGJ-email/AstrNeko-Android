# AstrBot Mobile 移动版

这是一个 Android 单仓项目，用于在本地运行 AstrBot，并提供 Android QQ 协议适配器。

## 当前项目结构

- `app/`：Android 外壳、前台服务、设置页面和协议控制。
- `protocol/`：OneBot 11/12 事件与动作适配器。
- `runtime/`：应用私有 Linux 用户空间初始化和 AstrBot 进程监管。
- `plugins/`：AstrBot 平台适配器和聊天风格插件。
- `vendor/`：固定版本的上游源码快照及第三方声明。

首个设备目标为 ARM64 Android 8.0 及更高版本。AstrBot 在应用私有 Linux 用户空间中运行；QQ 协议会通过 Acidify 在 Android 进程内运行。本仓库不包含 Nekolux-Reborn 源码。

## 构建

安装 Android SDK platform 37.2、build-tools 37.0.0、NDK 29.0.14206865 和 Java 21 JDK，然后执行 `./gradlew :app:assembleDebug`。
Gradle Wrapper 固定使用 Gradle 9.6.0。GitHub Actions 会安装相同的 Android 平台、构建工具和 NDK，编译 ARM64 PRoot 库，创建 Python 3.12 ARM64 AstrBot 根文件系统，并将根文件系统归档打入 Debug APK 和 Release 候选 APK。没有该自动生成归档的开发工作区仍可使用公共 OneBot 桥接，并会将 AstrBot 标记为降级状态。

## 运行时与本地 QQ 签名器

前台服务负责协议桥接、Android Keystore 会话保险箱和 AstrBot 进程监管。AstrBot 需要 ARM64 Linux 根文件系统以及打包进 Android 的 PRoot/loader 库；只有所有运行时文件都存在时，监管器才会启动它，并在客户进程意外退出后重启。内置 AstrBot `aiocqhttp` 适配器在 `127.0.0.1:6198` 监听应用内部的 OneBot 11 反向 WebSocket。用户选择的公共 OneBot 11/12 端点单独在 6199 端口提供。没有根文件系统或 PRoot 载荷的开发 APK 仍会保留公共协议端点，并将 AstrBot 标记为降级状态。

Acidify 通过 Java `ServiceLoader` 获取 `AndroidSignProvider`。发布版签名器作为本地提供程序注入 APK，应用不会回退到远程签名 URL。验证码和短信验证码回调会在 Compose 界面中显示，更新后的会话存储使用 Android Keystore 加密。

可复现的原生构建入口是 `scripts/proot/build.sh`。脚本通过 SHA-256 固定 PRoot 和 talloc 源码归档，并将提取后的原生可执行文件写入 `app/src/main/jniLibs/arm64-v8a/`。CI 工作流会在打包 APK 前执行该步骤。

应用中可以选择当前端点，因此同一个 QQ 账号同一时间只由一种方言处理：

- OneBot 11：`ws://127.0.0.1:6199/ws`
- OneBot 12：`ws://127.0.0.1:6199/onebot/v12`

## 许可证

组合项目采用 AGPL-3.0-only 发布。`NOTICE.md` 保留了所有随仓库提供的组件的上游许可证文件和署名信息。

## 应用控制台、账号凭证与仪表盘

Android 应用采用参考 Nekolux-Reborn 控制台设计的界面，包括浅色/深色 Material 3 主题、紫色强调色、中性色表面、圆角卡片和侧边栏布局。页面包含总览、AstrBot 和协议端标签。

### 初始账号

| 界面 | 初始用户名 | 初始密码 | 首次启动行为 |
| --- | --- | --- | --- |
| 应用内控制台和协议面板 | `123456` | `123456` | 首次登录成功后会强制打开持久化修改窗口；完成账号和密码更新之前不能继续使用其他功能。 |
| AstrBot 仪表盘（内嵌 WebView，`http://localhost:6185`） | `astrneko` | 首启随机生成 | 首次启动时生成独立口令，并在应用的 AstrBot 页面显示；首次登录后必须修改用户名和密码。 |

- 应用账号保存在 `ConsoleCredentialStore`，使用 Keystore 封装，并以 AES-GCM 和 PBKDF2-SHA256 哈希保护；不会持久化明文密码。
- 内置 AstrBot 首次启动时会生成随机密码，用户名为 `astrneko`，并设置 `password_change_required = true`。`AstrBotRuntime` 会在 `data/cmd_config.json` 中写入空仪表盘哈希，从而触发首次启动初始化。
- 运行时把该随机口令写入 `data/dashboard_initial_password.txt`；应用 AstrBot 页面第一次读取后会立即把它导入 Keystore 加密的 `DashboardBootstrapStore`（AES-GCM）并删除明文文件，之后只展示加密副本。改密完成、以及启动时检测到已轮换的残留口令，都会同时清空明文与加密副本；`res/xml/data_extraction_rules.xml` 也排除了这两份文件，云备份与设备间迁移都不会带走它。
- 应用内控制台：更新后密码至少需要 8 个字符，并同时包含大小写字母和数字；新用户名至少 3 个字符，且不能继续使用初始用户名 `123456`（`ConsoleAccountRules.validateNewUsername` 拒绝默认值本身，不是硬编码的历史值）。修改结果会跨重启保留，不会自动重置。
- AstrBot 仪表盘：`astrneko` 只是本次安装的首启随机用户名，轮换后的用户名与密码由内置 AstrBot 自己校验并强制执行，应用不参与该校验，也不存在可复用的固定默认值。
- AstrBot 仪表盘内嵌 WebView 只允许访问回环地址。
