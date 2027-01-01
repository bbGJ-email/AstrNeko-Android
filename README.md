# AstrBot Mobile

Android monorepo for a local AstrBot runtime and an Android QQ protocol adapter.

## Current project shape

- `app/`: Android shell, foreground service, settings and protocol controls.
- `protocol/`: OneBot 11/12 event and action adapters.
- `runtime/`: app-private Linux userspace bootstrap and AstrBot process supervisor.
- `plugins/`: AstrBot platform adapter and chat-style plugin.
- `vendor/`: pinned upstream source snapshots and notices.

The first device target is ARM64 Android 8.0 or newer. AstrBot will run from an
app-private Linux userspace; QQ protocol sessions are designed to run in the
Android process through Acidify. No Nekolux-Reborn source is included.

## Build

Install Android SDK platform 37.2, build-tools 37.0.0, NDK 29.0.14206865, and a Java 21 JDK, then run `./gradlew :app:assembleDebug`.
The wrapper is pinned to Gradle 9.6.0. GitHub Actions installs the same Android
platform, build tools and NDK, builds the ARM64 PRoot libraries, creates the
Python 3.12 ARM64 AstrBot rootfs, and bundles the rootfs archive into the debug
APK. A development checkout without that generated archive remains usable for
the public OneBot bridge and reports AstrBot as degraded.

## Runtime and local QQ signer

The foreground service owns the protocol bridge, Android Keystore session vault,
and AstrBot supervisor. AstrBot requires an ARM64 Linux rootfs plus Android-packaged
PRoot/loader libraries; the supervisor starts it only when all runtime artifacts
are present and restarts the guest process after an unexpected exit. The built-in
AstrBot `aiocqhttp` adapter listens on `127.0.0.1:6198` for the app's internal
OneBot 11 reverse-WebSocket client. The user-selected public OneBot 11/12 endpoint
is served separately on port 6199. Development APKs without the rootfs/PRoot
payload keep the public protocol endpoint available and report AstrBot as degraded.

Acidify receives an `AndroidSignProvider` through Java `ServiceLoader`. The
release signer package is injected into the APK as a local provider; the app does
not fall back to a remote signing URL. Captcha and SMS callbacks are presented in
the Compose UI and updated session stores are encrypted with Android Keystore.

The reproducible native build entrypoint is `scripts/proot/build.sh`. It pins
the PRoot and talloc source archives by SHA-256 and writes the extracted native
executables into `app/src/main/jniLibs/arm64-v8a/`. The CI workflow runs this
step before packaging the APK.

The active endpoint is selected in the app so only one dialect handles a QQ
account at a time:

- OneBot 11: `ws://127.0.0.1:6199/ws`
- OneBot 12: `ws://127.0.0.1:6199/onebot/v12`

## Server mode (remote AstrBot)

The app can either run AstrBot from its bundled userspace or talk to a
self-hosted [AstrBot](https://github.com/AstrBotDevs/AstrBot) instance:

1. On the server enable the `aiocqhttp` platform adapter and let its reverse
   WebSocket port (default `6198`) be reachable from the phone.
2. In the app open the **AstrBot** panel and pick **服务器**, then fill in the
   server address, the OneBot port, the dashboard port (default `6185`) and,
   optionally, the adapter access token.
3. **保存并连接** switches the run mode to server mode: the bundled rootfs is not
   unpacked or started, and the app's OneBot 11 client connects to
   `ws://<host>:<port>/ws` (the token is sent both as `access_token` and as a
   `Bearer` header). **在浏览器打开 AstrBot 面板** launches the server dashboard.

Only one side owns the QQ session at a time. Selecting **本地运行** stops the
remote link and starts the bundled userspace again; selecting **服务器** stops
the bundled userspace before the remote link is established. The server address,
ports and token are persisted; the token is encrypted with an Android Keystore
AES key, and no cleartext token is written to disk.

Both ends live in one screen with the Nekolux-Reborn colour tokens
(`client/src/styles.css`): the **AstrBot** panel covers the run location, server
connection and status, and the **协议端** panel covers the OneBot dialect and QQ
sign-in. Switching panels does not restart the foreground service.

## Web console

The same dual-end dashboard is also served as a web page, so the phone browser
can drive the app through a URL instead of the Compose screen:

- URL: `http://127.0.0.1:6200` (the home screen shows it and can open it in the
  system browser).
- The page is bundled in `app/src/main/assets/web/index.html` and served by
  `WebConsoleServer`, which is started from `AstrNekoApp` and binds to
  `127.0.0.1` only — it is never reachable from the LAN.
- Tabs switch between **AstrBot** and **协议端**; the AstrBot tab carries the
  local/remote run-mode switch, the server address form and the service
  start/stop buttons, and the protocol tab carries the OneBot 11/12 selector and
  QQ sign-in.
- JSON API used by the page: `GET /api/state`, `POST /api/service`,
  `POST /api/mode`, `POST /api/server`, `POST /api/protocol`, `POST /api/login`.
  `GET /api/state` masks the access token (it only reports `hasToken`), and an
  empty `token` field keeps the stored token instead of clearing it.
- The page follows the Nekolux-Reborn palette (light and dark, `--primary`
  `oklch(57% 0.14 300)`), polls `/api/state` every 2.5 s and needs no build step.
- Because the console lives in the app process, it is reachable while the app
  process is alive (start the 值守 service to keep it alive in background). QQ
  captcha/SMS prompts still have to be answered in the Compose dialog.

## License

The combined project is released under AGPL-3.0-only. Vendored components retain
their upstream license files and attribution in `NOTICE.md`.
