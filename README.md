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

## Mobile web console

The phone is the only host: the bundled AstrBot userspace and the QQ protocol
bridge run in the same app process, so no external server has to be configured.
The same dual-end dashboard is also served as a web page so the phone browser can
drive the app through a URL instead of the Compose screen:

- URL: `http://localhost:6200`. The AstrBot tab of the in-app console shows the
  address and can open it in the system browser.
- The page is bundled in `app/src/main/assets/web/index.html` and served by
  `WebConsoleServer`, which is started from `AstrNekoApp` and binds to
  `127.0.0.1`. Loopback is **not** a security boundary: any app on the device can
  reach it, and a browser page could be tricked into talking to it. Every
  `/api/*` route therefore requires the random per-launch token that the in-app
  console displays (sent as `Authorization: Bearer` / `X-Console-Token`, never as
  a query parameter), rejects non-loopback `Host` headers, rejects cross-origin
  requests and only accepts JSON bodies. Loopback only removes LAN exposure.
- Tabs switch between **AstrBot** and **协议端**. The AstrBot tab carries the
  runtime status, the start/stop buttons and a shortcut to the AstrBot dashboard
  (`http://localhost:6185`); the protocol tab carries the OneBot 11/12 selector
  and QQ sign-in.
- JSON API used by the page: `GET /api/state`, `POST /api/service`,
  `POST /api/protocol`, `POST /api/login`. `GET /api/state` only describes local
  runtime state and never returns credentials.
- The page follows the Nekolux-Reborn palette (light and dark), polls
  `/api/state` every 2.5 s and needs no build step.
- Because the console lives in the app process, it is reachable while the app
  process is alive (start the 值守 service to keep it alive in background). QQ
  captcha/SMS prompts still have to be answered in the Compose dialog.

## License

The combined project is released under AGPL-3.0-only. Vendored components retain
their upstream license files and attribution in `NOTICE.md`.


## App console, credentials and dashboard

The Android shell uses a Nekolux-Reborn inspired console (light/dark Material 3
theme with the same purple accent, neutral surfaces, rounded cards and sidebar
layout as the Nekolux web console). Tabs: Overview, AstrBot, 协议端.

### Initial credentials

| Surface | Username | Initial password | Bootstrap behavior |
| --- | --- | --- | --- |
| In-app console & protocol panel | `123456` | `123456` | Sign-in gate; after the first successful sign-in a persistent modal forces a new username and strong password before anything else can be used. |
| AstrBot dashboard (embedded WebView, `http://localhost:6185`) | `astrneko` | random per install | The bundled AstrBot generates a strong random password on first launch, publishes it to `data/dashboard_initial_password.txt` and marks the account for forced rotation. The in-app console shows that username/password; the first login has to replace both, and the app deletes the plaintext file afterwards. |

- The app credential is stored keystore-sealed (AES-GCM, PBKDF2-SHA256 hash) in
  `ConsoleCredentialStore`; no plaintext password is persisted.
- The vendored AstrBot never ships a fixed dashboard password: on first launch it
  generates one with `generate_dashboard_password()` and sets
  `password_change_required = true` with `username = "astrneko"`. `AstrBotRuntime`
  seeds `data/cmd_config.json` with empty dashboard hashes so that bootstrap runs
  on the first start.
- After rotation the password must be at least 8 characters with upper/lower
  case and a digit; the new username must be at least 3 characters and cannot
  stay `astrneko`. Changes survive restarts and are never reset automatically.
- The AstrBot dashboard WebView only navigates to loopback hosts.
