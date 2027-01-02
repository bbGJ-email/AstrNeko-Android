# PRoot Android 构建

`build.sh` 会为 `arm64-v8a` 构建固定版本的 Termux PRoot 5.1.107.96 和 talloc 2.5.0，通过 SHA-256 校验两个源码归档，并将提取出的三个原生可执行文件写入 `app/src/main/jniLibs/arm64-v8a/`：

- `libproot.so`：PRoot 可执行文件
- `libproot-loader.so`：AArch64 客户端加载器
- `libproot-loader32.so`：ARMv7 二进制文件的客户端加载器

该脚本改编自 [daryan044/tessera-linux](https://github.com/daryan044/tessera-linux) 中的 PRoot 构建方案，许可证为 GPL-3.0-or-later。PRoot 源码采用 GPL-2.0-or-later，talloc 采用 LGPL-3.0-or-later。二进制发行包必须同时附带项目 `NOTICE` 文件。脚本会从固定版本的上游发布归档中获取完整源码。

安装 Android NDK `29.0.14206865` 并设置 `ANDROID_NDK_HOME`（或 `ANDROID_HOME`）后，执行 `ABIS=arm64-v8a scripts/proot/build.sh`。仓库中的 `talloc-config.h` 和 `talloc-compat.c` 是 Android 构建所需的少量支持文件；生成的二进制文件和中间文件会被忽略。
