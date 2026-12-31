This directory is the app-private mount for AstrBot state and runtime scripts.

The release runtime must provide `rootfs/` with `/bin/sh` and an ARM64 Linux
Python 3.12 virtual environment at `/opt/astrbot/.venv` containing the vendored
AstrBot project and its locked dependencies. The APK must package PRoot and its
loaders as `libproot.so`, `libproot-loader.so`, and optionally
`libproot-loader32.so` under `jniLibs/arm64-v8a/`; Android 10+ cannot execute
guest files directly from app-private storage.

`bin/astrbot-entrypoint` runs inside PRoot. AstrBot data and its local dashboard
configuration live under this directory, mounted at `/astrneko`; the built-in
OneBot 11 reverse-WebSocket adapter listens on port 6198 for the app's internal
QQ link. Development APKs without the rootfs/native PRoot payload report the
AstrBot component unavailable while the public OneBot endpoint remains usable.
The release build may include `rootfs-arm64.tar.gz` beside this file; the app
extracts it into `files/astrbot/rootfs` on first launch with path validation.
