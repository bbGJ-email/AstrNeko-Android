# PRoot Android build

`build.sh` builds the pinned Termux PRoot 5.1.107.96 and talloc 2.5.0 for `arm64-v8a`, checks both source archives by SHA-256, and writes three extracted native executables to `app/src/main/jniLibs/arm64-v8a/`:

- `libproot.so` — the PRoot executable
- `libproot-loader.so` — guest loader for AArch64
- `libproot-loader32.so` — guest loader for ARMv7 binaries

The script is adapted from the PRoot build recipe in [daryan044/tessera-linux](https://github.com/daryan044/tessera-linux), GPL-3.0-or-later. PRoot source is GPL-2.0-or-later; talloc is LGPL-3.0-or-later. The project NOTICE must accompany binary distributions. Full sources are fetched from the pinned upstream release archives by the build script.

Run `ABIS=arm64-v8a scripts/proot/build.sh` after installing Android NDK `29.0.14206865` and setting `ANDROID_NDK_HOME` (or `ANDROID_HOME`). The checked-in `talloc-config.h` and `talloc-compat.c` are the small Android build support files; generated binaries and intermediates are ignored.
