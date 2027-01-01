# Pinned upstream sources

This directory holds source snapshots to keep the Android app, AstrBot and the
QQ protocol core in one repository. Snapshot archives are temporary build inputs
under the ignored `vendor/cache/` directory; extracted trees are committed with
their upstream license and attribution files.

- AstrBot: `v4.30.5`, AGPL-3.0-or-later.
- Acidify: `v1.8.3`, GPL-3.0-only.
- Nekolux-Reborn source is deliberately excluded; this project implements the
  OneBot wire protocols from their public specifications.

## Dashboard bundle (`vendor/astrbot/astrbot/dashboard/dist`)

`astrbot/dashboard/dist` is the built AstrBot web dashboard. It is produced by
this repository and committed on purpose so that:

- the APK and the rootfs image ship the exact same auditable frontend bundle;
- build environments without a Node toolchain (for example
  `.github/runtime/Dockerfile.arm64`) can still package it offline.

Provenance and build:

- Frontend sources: the tracked `vendor/astrbot/dashboard/` tree in this
  directory, including the Nekolux theme changes in
  `dashboard/src/theme/LightTheme.ts`, `dashboard/src/theme/DarkTheme.ts` and
  `dashboard/src/scss/_variables.scss`.
- Build steps: `npm ci && npm run build` inside `vendor/astrbot/dashboard`, then
  `vendor/astrbot/scripts/hatch_build.py` copies `dashboard/dist` into
  `astrbot/dashboard/dist`. That hook only runs when `ASTRBOT_BUILD_DASHBOARD=1`,
  so `pip install -e` never rebuilds or clears the committed bundle, and
  `Dockerfile.arm64` pins the flag to `0`.
- Bundle layout: `assets/` holds the Vite output (minified JS/CSS/fonts), `t2i/`
  holds text-to-image templates and `index.html` is the entry page. The bundle
  only calls the same-origin `/api/*` endpoints; no third-party origin is
  referenced.

Integrity:

- `vendor/astrbot/astrbot/dashboard/dist/SHA256SUMS` lists the SHA-256 of every
  shipped file in a `sha256sum -c` compatible format.
- Verify locally with
  `cd vendor/astrbot/astrbot/dashboard/dist && sha256sum -c --quiet SHA256SUMS`;
  the rootfs image build runs the same check after installing the package and
  fails the build on any mismatch.
- After rebuilding the bundle, refresh the manifest with
  `cd vendor/astrbot/astrbot/dashboard/dist && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS`.
