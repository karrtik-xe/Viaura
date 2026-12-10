# Tasks: Media Providers Engine Parity & Fast Stable Downloads

## Phase 1: CloudStream Runtime & Network Parity (`cloudstream-lib.zip` + `providers/runtime/`)
- [ ] **T001**: Unpack `app/src/cloudstream-lib.zip` to a temporary working directory (or `app/src/cloudstream-lib` cleanly, re-zipping before git commit).
- [ ] **T002**: Update `cloudstream-lib/.../network/RequestsHelper.kt` & `CloudStreamEngine.kt` to accept host-injected `Dns` (ViauraDns) and `ProxySelector` (NetworkBypass AntiDPI proxy) and wire them into `buildDefaultClient(context)` + `init(context)` with connection pool eviction on network change.
- [ ] **T003**: Update `CloudStreamEngine.kt` to export `year`, `creator` (if available), `imdbId`/`tmdbId`/`malId`/`anilistId` (from `LoadResponse.syncData`), `trailerUrl`, and refine `streamsJson()` extractor wait + error diagnostics, then re-zip `app/src/cloudstream-lib.zip`.
- [ ] **T004**: Update `ProviderJsRuntimeHost.kt` & `provider_js_runtime.js` for 32 MB body limit, improved HTML/Turnstile/DDoS-Guard challenge detection, and `ProviderApiRepository.kt` `isDownload` parameter (`true` for downloads, `false` for playback).

## Phase 2: Multi-Repo, Shortcuts, Author & Repo Info (`providers/model/`, `providers/store/`, `providers/ui/`)
- [ ] **T005**: Extend `PluginCatalogModels.kt` (`SavedPluginRepo`, `MediaPluginInfo` with `authors`, `repoUrl`, `repoName`, `pluginPath`, `hasSettings`, `adult`; `MediaInfo` with `year`, `creator`, `imdbId`, `tmdbId`, `malId`, `anilistId`, `trailerUrl`, `populateMeta`; `MediaDirectLink`/`MediaStream` with `skipIntervals`; `PlaybackFailureInfo`).
- [ ] **T006**: Upgrade `PluginInstallStore.kt` to support multiple saved repos, Vega short names (`author`, `author@cb`, `author@gl`, `author@bb`), Codeberg/GitLab/Bitbucket/GitHub/custom manifest URLs, Vega custom `path`, CloudStream `authors` & `repositoryUrl`, and `.cs3` SHA-256 verification.
- [ ] **T007**: Upgrade `PluginRepositoryManager.kt` (Liquid Glass UI preserved) with saved repository pills/manager, author & repo info on plugin cards, and a plugin info sheet.

## Phase 3: Rich Video Metadata, Cinemeta, Chapters/Skip Markers & Failure Explanations (`providers/detail/`, `providers/playback/`, `providers/download/`, `player/`)
- [ ] **T008**: Add Cinemeta metadata enrichment (`v3-cinemeta.strem.io`) & `skipIntervals` parsing in `ProviderApiRepository.kt` (opt-in / fallback when `imdbId` is present) and display `creator`, `year`, `trailerUrl`, `webUrl`, provider author/repo, and episode descriptions in `MediaDetailPage.kt`.
- [ ] **T009**: Upgrade `ParallelServerRaceProbe.kt` (`Outcome` with per-server failure reasons) and `PluginStreamResolver.kt` (`PlaybackFailureInfo` root-cause classification for HTTP 401/403/404/429, Cloudflare, DNS/ISP block, timeout, expired link, codec/format).
- [ ] **T010**: Wire `imdbId`/`malId`/`season`/`episode`/`skipIntervals` and `PlaybackFailureInfo` through `PluginPlaybackSessions.kt` & `PluginEpisodeQueue.kt` into `VideoPlayerScreenHost.kt`, `IntroSkipMarkerClients.kt`, and `MpvEngineController.kt`; upgrade `RenderAllServersFailed`, `RenderResolveError`, `MediaDetailPage`, and `ProviderDownloadSheet` with clear bottom/overlay failure explanations.
- [ ] **T011**: Pass `isDownload = true` in `ProviderDownloadSheet.kt` / `ProviderBatchDownload.kt` and improve server failure diagnostics.

## Phase 4: Stable Download Size & Fast Finishing (`download/`, `network/settings/`, `settings/`)
- [ ] **T012**: Fix `HlsDashSegmentFetcher.kt` and `DownloadQueueManager.kt` so `totalBytes` is stabilized (never oscillates up and down on variable-bitrate segments; supports separate HLS `#EXT-X-MEDIA:TYPE=AUDIO` renditions cleanly).
- [ ] **T013**: Optimize `MkvStreamMuxer.kt` (reusable `ByteArrayOutputStream` / direct `BufferedOutputStream` writes and in-place/buffered NAL length-prefixing) and `DownloadQueueManager.process()` (skip slow `AudioTranscoder.toAac()` by default, add opt-in `NetworkSettings.tvCompatibleDownloadAudio` toggle in `SubtitleSettingsTab.kt`, bound cover/subtitle fetch timeouts).

## Phase 5: Localization, Brain Sync & Verification
- [ ] **T014**: Add new UI text keys to `lang_english.json`, `lang_hinglish.json`, `lang_hindi_devanagari.json`.
- [ ] **T015**: Update `brain.md`, run static checks / unit tests, verify `cloudstream-lib.zip` layout, commit and push to `karrtik-xe/Viaura`, and deliver the Devanagari final summary.
