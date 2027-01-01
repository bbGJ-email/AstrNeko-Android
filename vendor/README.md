# 固定版本的上游源码

本目录保存上游源码快照，使 Android 应用、AstrBot 和 QQ 协议核心位于同一个仓库。快照归档存放在被忽略的 `vendor/cache/` 目录中，仅作为临时构建输入；提取后的源码树会连同上游许可证文件和署名文件一起提交。

- AstrBot：`v4.30.5`，AGPL-3.0-or-later。
- Acidify：`v1.8.3`，GPL-3.0-only。
- 本项目有意不包含 Nekolux-Reborn 源码，而是依据公开规范实现 OneBot 通信协议。
