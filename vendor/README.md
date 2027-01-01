# 固定版本的上游源码

本目录保存上游源码快照，使 Android 应用、AstrBot 和 QQ 协议核心位于同一个仓库。快照归档存放在被忽略的 `vendor/cache/` 目录中，仅作为临时构建输入；提取后的源码树会连同上游许可证文件和署名文件一起提交。

- AstrBot：`v4.30.5`，AGPL-3.0-or-later。
- Acidify：`v1.8.3`，GPL-3.0-only。
- 本项目有意不包含 Nekolux-Reborn 源码，而是依据公开规范实现 OneBot 通信协议。

## 仪表盘产物（`vendor/astrbot/astrbot/dashboard/dist`）

`astrbot/dashboard/dist` 是 AstrBot 网页控制台的构建产物，由本仓库自行构建并纳入版本管理，用于：

- 让 Android 打包与 rootfs 镜像使用同一份可审计的前端产物；
- 在没有 Node 工具链的构建环境（如 `.github/runtime/Dockerfile.arm64`）里也能离线打包。

来源与构建方式：

- 前端源码：即本目录内受版本管理的 `vendor/astrbot/dashboard/`（含 Nekolux 主题改动，见 `dashboard/src/theme/LightTheme.ts`、`dashboard/src/theme/DarkTheme.ts`、`dashboard/src/scss/_variables.scss`）。
- 构建步骤：在 `vendor/astrbot/dashboard` 下执行 `npm ci && npm run build`，随后由 `vendor/astrbot/scripts/hatch_build.py` 把 `dashboard/dist` 复制到 `astrbot/dashboard/dist`。该钩子只在 `ASTRBOT_BUILD_DASHBOARD=1` 时运行，`pip install -e` 不会重建或清空已提交的产物，`Dockerfile.arm64` 也显式把它设为 `0`。
- 产物构成：`assets/` 是 Vite 产出的压缩 JS/CSS/字体，`t2i/` 是文生图模板资源，`index.html` 是入口页。产物只调用同源的 `/api/*` 接口，不含第三方外联地址。

完整性校验：

- `vendor/astrbot/astrbot/dashboard/dist/SHA256SUMS` 记录了全部产物的 SHA-256，格式与 `sha256sum -c` 兼容。
- 本地校验：`cd vendor/astrbot/astrbot/dashboard/dist && sha256sum -c --quiet SHA256SUMS`；rootfs 镜像构建在安装后会执行同一校验，校验失败即中止构建。
- 重新生成产物后需要同步更新清单：`cd vendor/astrbot/astrbot/dashboard/dist && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS`。
