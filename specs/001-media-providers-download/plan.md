# Implementation Plan: Media Providers Engine Parity & Fast Stable Downloads

**Branch**: `main` | **Date**: 2026-12-10 | **Spec**: [spec.md](file:///data/user/0/god.kernex/files/home/projects/Viaura/specs/001-media-providers-download/spec.md)

## Summary
Upgrade Viaura's `Network > Media` provider stack (`providers/`, `cloudstream-lib.zip`, `network/`) and online download pipeline (`download/`, `settings/`) to achieve under-the-hood parity with `cloudstream-master` and `vega-app-main` while preserving Viaura's exact Jetpack Compose Liquid Glass UI:
1. **Multi-Repo, Shortcuts, Author & Repo Info**: Extend `MediaPluginStore`, `MediaPluginInfo`, and `PluginRepositoryManager` to support multiple saved repos, Vega short names (`author`, `author@cb`, `author@gl`, `author@bb`), Codeberg/GitLab/Bitbucket/GitHub/custom URLs, Vega custom `"path"`, `.cs3` SHA-256 verification, and author/repo metadata display.
2. **Networking & Engine Parity**: Bridge `ViauraDns` (DoH) and `NetworkBypass` (AntiDPI proxy) into `cloudstream-lib`'s `RequestsHelper` + `CloudStreamEngine`; tune `CloudStreamEngine.streamsJson` timeout/afterFirst handling; upgrade `PluginJsEngine` (32 MB cap, `isDownload` flag, challenge detection) and `StreamProbe` (preserve per-server failure reasons + resilient HLS/range checks).
3. **Full Metadata, Creator, Cinemeta, Chapters & Failure Diagnostics**: Extend `MediaInfo`/`MediaDirectLink`/`MediaStream` and `CloudStreamEngine`/`MediaProviderRepository` with `year`, `creator`, `imdbId`, `tmdbId`, `malId`, `anilistId`, `trailerUrl`, `skipIntervals`, and Cinemeta enrichment; pass IDs and skip intervals into `PluginPlaybackSession` & `VideoPlayerScreenHost` (`OnlineSkipMarkerService` + chapters); add diagnosed `PlaybackFailureInfo` to `RenderAllServersFailed`, `RenderResolveError`, `MediaDetailScreen`, and `MpvEngineController`.
4. **Stable Download Size & Fast Finishing**: Fix `HlsDashSegmentFetcher` & `DownloadQueueManager` `totalBytes` oscillation; optimize `MkvStreamMuxer` (pre-sized buffers, direct EBML write without per-sample `ByteArrayOutputStream`/array concatenations); make Opus->AAC `AudioTranscoder` opt-in (`NetworkSettings.tvCompatibleAudio`, default `false`); bound subtitle/cover network fetches during `PROCESSING`.

## Technical Context
- **Language/Version**: Kotlin (JVM 11, Compose, Coroutines) + JavaScript ES5/ES6 (`provider_js_runtime.js` inside WebView)
- **Primary Modules**: `:app`, `:cloudstream-lib` (zipped at `app/src/cloudstream-lib.zip`), `app/src/unit-tests-src.zip`
- **Build & CI**: GitHub Actions (`.github/workflows/build-apk.yml`); local static/Gradle verification per `brain.md` R9
- **Constraints**: Strict adherence to `brain.md` R1–R12 (no package renames, unique filenames, re-zip `cloudstream-lib.zip`, Liquid Glass UI preserved, i18n keys in all 3 `lang_*.json` files).

## Constitution Check
- **Liquid Glass UI**: Reuses `liquidGlassOr`, `GroupedGlassColumn`, `ViauraSwitch`, `DownloadGlassSheet`, `StyledIcon`, `AccentSkyBlue`, `AccentGradient` — PASS.
- **R1–R4 (Packages, Filenames, `cloudstream-lib`)**: All existing packages preserved; any new files have globally unique names; `cloudstream-lib` edited via unzip -> edit -> re-zip preserving exact class/file names — PASS.
- **R8 (i18n)**: New UI labels added to `lang_english.json`, `lang_hinglish.json`, `lang_hindi_devanagari.json` — PASS.
- **R11 (`brain.md`)**: `brain.md` updated for any new files/symbols — PASS.

## Source Code Layout (Target Files)
```text
app/src/cloudstream-lib.zip
└── cloudstream-lib/src/main/kotlin/com/lagradost/
    ├── cloudstream3/network/RequestsHelper.kt      # Hook ViauraDns & NetworkBypass proxy into buildDefaultClient
    └── viaura/CloudStreamEngine.kt                 # Network hook init, extra metadata (year, creator, ids, trailer), tuned loadLinks wait & error capture

app/src/main/java/com/example/
├── providers/
│   ├── model/PluginCatalogModels.kt                # SavedPluginRepo, author/repo/path fields, year/creator/ids/trailer/skipIntervals, PlaybackFailureInfo
│   ├── store/PluginInstallStore.kt                 # Multi-repo storage, author@host shortcuts, custom Vega path, SHA-256 verify, authors/repoUrl parsing
│   ├── ui/PluginRepositoryManager.kt               # Multi-repo chips/selector, author & repo display, plugin info sheet (Liquid Glass)
│   ├── ProviderApiRepository.kt                    # isDownload flag, parse extra metadata & skip intervals, Cinemeta enrichment helper
│   ├── runtime/ProviderJsRuntimeHost.kt            # 32MB body limit, better CF/challenge body detection, CloudStream DNS/proxy bridge wiring
│   ├── playback/ParallelServerRaceProbe.kt         # Record per-server failure reasons (Outcome.failures), resilient probing
│   ├── playback/PluginStreamResolver.kt            # Rich failure explanation (PlaybackFailureInfo), pass skipIntervals & IDs
│   ├── playback/PluginPlaybackSessions.kt          # Carry imdbId/malId/season/episode/skipIntervals & failureDetails
│   ├── playback/PluginEpisodeQueue.kt              # Forward metadata & failure details to session
│   ├── detail/MediaDetailPage.kt                   # Show creator/year/trailer/web/repo/author, episode descriptions, Cinemeta enrichment, detailed failure banner
│   └── download/ProviderDownloadSheet.kt           # Pass isDownload=true, show server failure reasons clearly
├── player/
│   ├── chapters/IntroSkipMarkerClients.kt          # Accept explicit imdbId/malId/season/episode alongside title
│   ├── mpv/MpvEngineController.kt                  # Human-readable network/codec/SSL playback failure reason
│   └── screen/VideoPlayerScreenHost.kt             # Apply provider skipIntervals as chapters/markers, pass IDs to OnlineSkipMarkerService, detailed error card + bottom notification
├── download/
│   ├── http/HlsDashSegmentFetcher.kt               # Monotonic/smoothed size estimation (no up/down jumps) + parallel audio rendition support
│   ├── DownloadQueueManager.kt                     # Stable totalBytes smoothing, opt-in TV AAC transcoding, fast direct copy & bounded cover/sub fetches
│   └── mux/MkvStreamMuxer.kt                       # Eliminate per-sample ByteArrayOutputStream / NAL byte-array churn for fast muxing
├── network/settings/NetworkStreamPrefs.kt          # tvCompatibleDownloadAudio preference (default false)
└── settings/subtitles/SubtitleSettingsTab.kt       # Opt-in "TV-compatible audio (AAC)" toggle under Network > Download

app/src/main/assets/lang/
├── lang_english.json
├── lang_hinglish.json
└── lang_hindi_devanagari.json
```
