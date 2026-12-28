# AstrBot Mobile 开发进度记录

更新时间：2026-12-27

## 当前状态

已按已批准的方案建立 Android 单仓工程并完成第一轮核心实现。当前开发已暂停，工作区保留全部未提交文件，明天可以直接从本记录继续。当前 Git 状态为 `No commits yet on master`，尚未配置远程仓库，也没有执行提交或推送。

## 已完成

- 已初始化本地 Git 仓库；根目录为 `D:\项目\Astr+协议端安卓APP版`。
- 已引入并保留上游源码：
  - `vendor/astrbot`：AstrBot v4.30.5，commit `153d3f119fbb090e3967e372856e661e30c23bc0`。
  - `vendor/acidify`：Acidify v1.8.3，commit `35d417e627b221411a9dc026ce6093915e3b87af`。
- 已添加根目录 `LICENSE`（AGPL-3.0-or-later 文本）、`NOTICE.md`、`README.md`、`.gitignore`、Gradle 配置与 GitHub Actions 配置。
- Android 工程配置：包名 `org.astrbot.mobile`，minSdk 26，compile/target SDK 36，Java 17，Kotlin 2.4.10，AGP 9.5.3，Gradle wrapper 当前指向 9.5.0。
- 已保留 Gradle wrapper：`gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar`、`gradle/wrapper/gradle-wrapper.properties`；因官方分发下载被重置，已下载并解压本地 `.gradle-local/gradle-9.5.0`，同时保留 `gradle-9.5.0-bin.zip`。
- 已完成 Compose 管理界面：AstrBot/协议端端切换、运行状态、协议版本选择、QQ 号/密码登录输入、验证码和短信验证码对话框、前台服务启停入口、通知权限请求。
- 已完成前台服务 `app/src/main/java/org/astrbot/mobile/runtime/RuntimeService.kt`：持有协议桥、AstrBot 监督器、QQ 会话控制器、唤醒锁和常驻通知；支持恢复会话、启动登录、停止时清理 Bot，并在状态流中更新服务/协议/AstrBot 状态。
- 已完成加密会话保存 `app/src/main/java/org/astrbot/mobile/runtime/SessionVault.kt`：Android Keystore AES/GCM，密钥别名 `org.astrbot.mobile.qq.session.v1`，12 字节 IV、128 位 tag，密文保存于 app-private SharedPreferences。
- 已完成登录提示代理 `AuthPromptBroker.kt` 和本地 QQ 会话控制器 `LocalQQSessionController.kt`：使用 Acidify `AndroidBot`、`AndroidSessionStore`、`AndroidBot.login`；本地 `AndroidSignProvider` 通过 Java `ServiceLoader` 注入；没有本地 provider 时会报告 `应用包中没有注册本地 AndroidSignProvider`。远程签名 fallback 未启用。
- 已完成 `AstrBotRuntime.kt`：从 `files/astrbot/bin/astrbot-entrypoint` 启动 app-private userspace 入口，读取 stdout，异常退出后延迟重启；停止服务时销毁进程；assets 仅在目标不存在时复制。`app/src/main/assets/astrbot/README.txt` 记录了 release 管理的 ARM64 userspace/entrypoint 约定。
- 已完成 `ProtocolBridgeServer.kt`：仅监听 `127.0.0.1:6199`；同一时刻只激活一个协议端点，OneBot 11 为 `/ws`，OneBot 12 为 `/onebot/v12`；支持事件转发、发送文本/mention/reply/face，以及登录信息、状态、好友、群列表等核心动作；bridge 通过 `BotRuntime.currentFlow` 随登录状态重新挂接 Bot。
- 已添加 `OneBotProtocol.kt`、`BotRuntime.kt`、`ChatStyleConfig.kt`；OneBot 11 字段使用 snake_case，OneBot 12 事件/动作响应结构已分别建模。

## 最近验证结果

已使用本地 Gradle 9.5.0 启动：

```text
cmd.exe /d /c "call .gradle-local\\gradle-9.5.0\\bin\\gradle.bat :app:compileDebugKotlin --stacktrace"
```

构建未进入 Kotlin 编译阶段，失败原因是版本门槛：

```text
Minimum supported Gradle version is 9.6.0. Current version is 9.5.0.
Try updating the distributionUrl property in D:\项目\Astr+协议端安卓APP版\gradle\wrapper\gradle-wrapper.properties to 'gradle-9.6.0-bin.zip'.
```

该构建任务随后按用户要求停止。当前没有 APK 产物，也没有完成 Android SDK、设备安装或真实 QQ/OneBot 往返验证。

## 明天继续时的顺序

1. 将 wrapper 与 CI 的 Gradle 版本统一升级到满足 AGP 的 9.6.0，并从可用镜像取得分发包。
2. 重新运行 `:app:compileDebugKotlin`，逐项修复真实 Kotlin/Android API 编译错误。
3. 检查并完善 OneBot 11/12 的事件字段、动作响应、echo、message segment 和错误码；为协议序列化添加 JVM 单元测试或确定性检查。
4. 完善 AstrBot ARM64 userspace payload 的打包/校验入口；确认 release 产物同时带本地 signer provider 和所有第三方 license/notice 文件。
5. 在可用 Android SDK/Actions 环境构建 debug APK；再安排真实设备上的前台后台、QQ 登录、私聊/群聊以及 OB11/OB12 round-trip 验证。
6. 获取用户私有 GitHub 仓库 URL 后添加 remote，先提交本地历史并保留远程历史，许可证审查完成后再推送/公开；不执行 force-push。

## 关键约束

- QQ 连接必须完全本地；不引入远程签名服务作为运行依赖。
- 一个 QQ 账号同一时间只启用一个 OneBot 方言端点，避免重复回复。
- 前台服务负责持续值守；UI 端切换只切换管理视图，不停止服务。
- AstrBot 运行在 app-private ARM64 Debian/PRoot userspace；没有 payload 时允许协议桥进入 degraded 状态，但不能宣称 AstrBot 已就绪。
- 公开仓库前保留 AstrBot AGPL、Acidify 许可及所有第三方 notices；根许可证和组件许可证必须一起发布。

