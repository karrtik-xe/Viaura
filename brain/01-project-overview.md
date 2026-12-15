# 01 — Project Overview

## Identity & Modules
- **App Name**: Viaura (native Android video + audio player + media hub).
- **Application ID**: `god.kartik.viaura` (`app/build.gradle.kts`).
- **Gradle Namespace / `R` Root**: `com.example` (never change; `AndroidManifest.xml`, ProGuard, and all Kotlin imports depend on it).
- **Gradle Modules**:
  - `:app` — Main Android application (`app/build.gradle.kts`).
  - `:cloudstream-lib` — CloudStream `.cs3` extension runtime library (`app/src/packed/cloudstream-lib.zip`, mapped in `settings.gradle.kts` to `app/src/cloudstream-lib`).
- **Build Environment**: GitHub Actions CI only (`.github/workflows/build-apk.yml`). No local APK build or emulator is run in AI sessions (Rule R9).

## Tech Stack
- **UI**: 100% Jetpack Compose + Material 3 + custom Liquid Glass design system (`glass/`, `theme/`, `background/`, `widgets/`).
- **Video Engine**: AndroidX Media3 `ExoPlayer` + `:assrender` (`libass` ASS/SSA renderer) wrapped by `ViauraPlayerController` (`player/xe/XePlayerEngineController.kt`) and `VideoPlayerEngineView`.
- **Subtitles**: Custom SRT/VTT/ASS conversion, per-style ASS/SSA override engine, font resolver (embedded, user, Google Fonts, Go-Noto fallback), Bazarr-style online search, and optional AI translation.
- **Audio & Lyrics**: Standalone `AudioPlaybackManager` queue/EQ engine, Android Auto `MediaBrowserService`, synchronized LRC/TTML/karaoke lyrics racing 20+ providers (`lyrics/providers/`).
- **Online Media**: NewPipeExtractor (YouTube Video & YouTube Music, zero API key) + optional signed-in YouTube Music cookies (`YtmSession`), local interest profile & recommendation blenders.
- **Media Plugins**: Vega JS plugins (hidden `WebView` + `provider_js_runtime.js` + `ViauraHost` bridge) and CloudStream `.cs3` plugins (`:cloudstream-lib`), sharing Viaura's DoH DNS (`ViauraDns`) and AntiDPI bypass (`LocalBypassProxy`).
- **Media Servers & Shares**: Jellyfin / Emby / Plex client (`mediaserver/`) and SMB2/3 (`smbj`), SFTP (`jsch`), FTP/FTPS (`commons-net`) (`network/shares/`).
- **Downloads & Torrents**: Multi-connection HTTP/HLS/DASH downloader with zero-copy EBML MKV muxer (`MkvStreamMuxer.kt`), yt-dlp + CPython 3.13 + QuickJS-NG helper binaries (`libytdl.so`, `libqjs.so`), and download-only `libtorrent4j` support.

## Build Switches (`app/build.gradle.kts`)
- `enableYtdlp` (`-PenableYtdlp` / `ENABLE_YTDLP`, default `true`): bundles `libytdl.so`, `libqjs.so`, `src/ytdlp/jniLibs`, and `src/ytdlp/assets`.
- `enableCloudstream` (`-PenableCloudstream` / `ENABLE_CLOUDSTREAM`, default `true`): applies `app/proguard-cloudstream.pro` (`-keep class com.lagradost.** { *; }`).
- `enableUpdater` (`-PenableUpdater` / `ENABLE_UPDATER`, default `true`): enables in-app GitHub Releases updater and `REQUEST_INSTALL_PACKAGES` permission.
