# Category: Media Providers (Vega JS & CloudStream `.cs3`), Browser & Manga

## 1. Purpose & Folders Covered
Powers third-party Media plugins (Vega JavaScript plugins and CloudStream `.cs3` extensions): multi-repository management, WebView JS runtime (`ViauraHost`), Cloudflare/login solver, provider home/detail/manga UI, server race failover, episode queue, and download probing.
Folders: `providers/`, `providers/browser/`, `providers/detail/`, `providers/download/`, `providers/hls/`, `providers/manga/`, `providers/model/`, `providers/playback/`, `providers/runtime/`, `providers/settings/`, `providers/store/`, `providers/thumbnails/`, `providers/ui/`, plus `:cloudstream-lib` (`app/src/packed/cloudstream-lib.zip`).

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `providers/ProviderApiRepository.kt` | Unified catalog/meta/stream repository (Vega, CloudStream, Cinemeta) | `MediaProviderRepository` | 583 |
| `providers/browser/HiddenWebViewChallengeSolver.kt` | Hidden/interactive WebView solving Cloudflare/WAF/login (`ViauraWafHost`) with stealth ad/popup blocking | `PluginWebViewSolver` | 371 |
| `providers/browser/InAppBrowserRequestState.kt` | Global browser challenge request state, navigation/adblock StateFlows & `ViauraNetworkHooks` wiring | `PluginBrowserState` | 93 |
| `providers/browser/PluginBrowserHostSheet.kt` | Full-app modal browser sheet with Back/Forward/URL/Reload/AdBlock toolbar & history Back navigation | `PluginBrowserHost` | 390 |
| `providers/browser/PluginStealthAdBlocker.kt` | Stealth 200-OK ad/tracker/popup blocker with anti-adblock API spoofing & click-hijack overlay protection | `PluginStealthAdBlocker` | 326 |
| `providers/detail/MediaDetailEpisodeRow.kt` | M3 Expressive grouped episode/chapter row with watched/read progress & minutes/pages label | `ProviderEpisodeProgress`, `resolveProviderEpisodeProgress`, `MediaDetailEpisodeRow` | 135 |
| `providers/detail/MediaDetailGrouping.kt` | Groups episodes/qualities/audio options for provider detail pages | `QualityOption`, `AudioGroup`, `SeasonGroup`, `DetailVideo` | 221 |
| `providers/detail/MediaDetailModalSheets.kt` | Download/batch-download sheets, pickers, busy overlay & resolve failure sheet | `MediaDetailModalSheets`, `MediaResolveFailureSheet` | 308 |
| `providers/detail/MediaDetailPage.kt` | Provider title detail screen (seasons, episodes, trailers) | `MediaDetailScreen` | 993 |
| `providers/detail/MediaDetailPickers.kt` | Pill pickers and option sheets for season, audio, and quality | `DetailPill`, `PickerPill`, `OptionSheet` | 217 |
| `providers/detail/MediaDetailState.kt` | Process-wide open detail page state surviving player navigation | `MediaDetailState` | 126 |
| `providers/download/ProviderBatchDownload.kt` | Batch episode downloader for provider series | `BatchEpisode`, `BatchVariant`, `BatchReference`, `QOption` | 664 |
| `providers/download/ProviderDownloadSheet.kt` | Provider download sheet probing servers & qualities | `MediaDownloadSheet` | 375 |
| `providers/download/ProviderServerQualityProbe.kt` | Tests individual provider servers for direct URLs and sizes | `ServerCandidate`, `ServersState`, `probeFileQuality` | 291 |
| `providers/hls/HlsMasterPlaylistParser.kt` | Parses HLS master playlists into quality renditions | `HlsVariants` | 241 |
| `providers/hls/HlsPlaylistModels.kt` | HLS variant, audio/sub rendition, and playlist models | `HlsVariant`, `HlsRendition`, `HlsMediaPlaylist` | 58 |
| `ai/MangaChapterAiChat.kt` | Chapter question/answer on the connected AI | `MangaChapterAiChat` | 90 |
| `ai/MangaPageTranslator.kt` | Manga page translator: batched text translation, image fallback, disk cache | `MangaBubble`, `MangaPageTranslator` | 427 |
| `ai/MangaPageOcr.kt` | On-device ML Kit text detection and bubble grouping | `MangaPageOcr` | 230 |
| `providers/manga/MangaBubbleCleaner.kt` | Erases original lettering and finds the room inside a bubble | `cleanMangaBubbles` | 270 |
| `providers/manga/MangaAmbience.kt` | Ambience background that follows the page | `MangaAmbienceLayer` | 155 |
| `providers/manga/MangaChapterInfoSheet.kt` | Chapter details sheet with AI chat | `MangaChapterInfoSheet` | 255 |
| `providers/manga/MangaChapterDetector.kt` | Detects image-based manga/comic chapter streams | `MangaDetect` | 37 |
| `providers/manga/MangaChapterReader.kt` | Manga reader screen: gestures, paging, auto play, immersive mode | `MangaReaderScreen` | 741 |
| `providers/manga/MangaPageLoader.kt` | Page download/decode, RAM + disk cache | `loadMangaPage`, `readOrFetchMangaPageBytes` | 157 |
| `providers/manga/MangaPageViews.kt` | Page rendering and chapter footer | `MangaPageItem` | 190 |
| `providers/manga/MangaReaderControls.kt` | Player-glass top bar, bottom controls, progress line | `MangaTopBar` | 196 |
| `providers/manga/MangaReaderPrefs.kt` | Reader settings and reading progress | `MangaReaderSettings` | 123 |
| `providers/manga/MangaReaderSheets.kt` | Settings / chapters / comments sheets | `MangaSettingsSheet` | 244 |
| `providers/manga/MangaTranslateButton.kt` | Draggable floating Liquid Glass manga translate button | `MangaFloatingTranslateButton` | 205 |
| `providers/manga/MangaTranslationOverlay.kt` | Scroll-locked speech bubble translation overlay using subtitle font | `MangaTranslationBubbleOverlay`, `rememberMangaSubtitleFontFamily` | 191 |
| `providers/model/PluginCatalogModels.kt` | Repo, plugin, catalog, metadata, skip interval, failure models | `SavedPluginRepo`, `MediaPluginInfo`, `MediaPost`, `PlaybackFailureInfo` | 166 |
| `providers/playback/DeviceQualityCap.kt` | Holds back streams beyond the phone's hardware decoder limit (e.g. 4K on a 1080p chip) behind smooth ones | `DeviceQualityCap` | 91 |
| `providers/playback/ParallelServerRaceProbe.kt` | Races candidate servers in parallel to pick fastest playable stream | `StreamProbe` | 378 |
| `providers/playback/PluginEpisodeQueue.kt` | Preloads next episode links and `VideoItem` for 15 minutes | `PluginQueuedEpisode`, `PluginQueuedEpisodes` | 166 |
| `providers/playback/PluginPlaybackSessions.kt` | Tracks chosen audio/quality session state for provider playback | `PluginQualityChoice`, `PluginPlaybackSession` | 58 |
| `providers/playback/PluginStreamResolver.kt` | Resolves Vega/CloudStream/torrent streams into playable xe inputs | `MediaPlayback` | 330 |
| `providers/playback/ProviderSubtitleFetcher.kt` | Downloads external subtitles returned by providers | `SubtitleDownloader` | 83 |
| `providers/playback/ServerReliabilityStore.kt` | Tracks per-provider server latency, success rate, and failures | `ServerReputationStore` | 212 |
| `providers/runtime/ProviderCookieJar.kt` | Domain-matched cookie jar shared by provider HTTP & WebView | `PluginCookieJar` | 173 |
| `providers/runtime/ProviderJsRuntimeHost.kt` | Hidden WebView executing Vega JS plugins (`Bridge` = `ViauraHost`) | `PluginJsEngine` | 502 |
| `providers/runtime/ProviderNativeCrypto.kt` | AES/CryptoJS native bridge methods for `provider_js_runtime.js` | `PluginCrypto` | 79 |
| `providers/settings/ProviderStreamPreferences.kt` | Preferred language, server, and playback options for providers | `MediaPreferences` | 104 |
| `providers/store/PluginInstallStore.kt` | Multi-repo persistence, short-names (`@cb`/`@gl`/`@bb`), `.cs3` SHA-256 verify (hex + base64) | `MediaPluginStore` | 897 |
| `providers/store/WatchLaterStore.kt` | Provider Watch Later saved titles store | `MediaSavedVideo`, `MediaLibraryStore` | 94 |
| `providers/store/WatchedTitleHistoryStore.kt` | Provider recently watched title history store | `MediaWatchedTitle`, `MediaHistoryStore` | 81 |
| `providers/thumbnails/EpisodeFrameGrabber.kt` | Extracts video frame thumbnails for episode cards while verifying playability | `EpisodeFrames` | 336 |
| `providers/ui/PluginRepositoryManager.kt` | Installed plugins & multi-repository manager UI | `MediaPluginManager`, `PluginIconButton` | 906 |
| `providers/ui/ProviderHomePage.kt` | Provider catalog home screen (hero banner, continue watching, rows) | `MediaPluginPage`, `RetryPill`, `MediaSectionHeader` | 866 |
| `providers/ui/ProviderPostCards.kt` | Adaptive rectangle/portrait poster cards and skeleton grids for provider catalogs | `MediaPosterCard`, `MediaPostGrid`, `MediaGridMemory` | 582 |
| `providers/ui/ProviderThumbLayout.kt` | Auto rectangle/portrait layout voting, URL-upgraded HD loader & anti-crop backdrop compositor | `ProviderThumbShape`, `ProviderThumbShapeStore`, `ProviderThumbnailLoader`, `ProviderThumbImage` | 402 |

## 3. Quick Answers ("If you want to change…")
- **Multi-repo URL resolution (`author@cb`, GitLab, Bitbucket) or `.cs3` install**: open `providers/store/PluginInstallStore.kt`.
- **Repository/plugin manager UI or `PluginInfoSheet`**: open `providers/ui/PluginRepositoryManager.kt`.
- **Vega JS runtime (`providerContext`, `axios`, `cheerio`, 32 MB cap)**: open `providers/runtime/ProviderJsRuntimeHost.kt` and `app/src/main/assets/media/provider_js_runtime.js`.
- **CloudStream `.cs3` JSON bridge or metadata export**: unpack `app/src/packed/cloudstream-lib.zip` and edit `viaura/CloudStreamEngine.kt`.
- **Cloudflare / Turnstile / in-app login challenge**: open `providers/browser/HiddenWebViewChallengeSolver.kt` and `PluginBrowserHostSheet.kt`.
- **Provider home screen or poster grids**: open `providers/ui/ProviderHomePage.kt` and `ProviderPostCards.kt`.
- **Title detail page, Cinemeta enrichment, pickers, or failure sheet**: open `providers/detail/MediaDetailPage.kt`, `MediaDetailModalSheets.kt`, and `providers/ProviderApiRepository.kt`.
- **Stream failover, server race, or torrent stream handoff**: open `providers/playback/ParallelServerRaceProbe.kt`, `PluginStreamResolver.kt`, `ServerReliabilityStore.kt`.
- **Provider single or batch downloads**: open `providers/download/ProviderDownloadSheet.kt` and `ProviderBatchDownload.kt`.
- **Manga chapter reader**: open `providers/manga/MangaChapterReader.kt` and `MangaChapterDetector.kt`.

## 4. Data Flow
`NetworkTabContent` embeds `MediaPluginManager` (`providers/ui/PluginRepositoryManager.kt`) and opens `MediaPluginPage` → `MediaDetailScreen`. `MediaProviderRepository` dispatches either to `PluginJsEngine` (Vega JS in WebView) or `CloudStreamEngine` (reflection/ClassLoader in `:cloudstream-lib`). `MediaPlayback` (`PluginStreamResolver.kt`) races servers via `StreamProbe` and launches `VideoPlayerScreen` (`ProviderPlayerSection`) or `TorrentStreamer`.

## 5. Related Categories & Files
- `categories/network-and-media-server.md`: `network/DohDnsResolver.kt`, `network/SharedOkHttpClient.kt`, `network/bypass/*`.
- `categories/download-and-torrent.md`: `torrent/TorrentLoopbackStreamServer.kt`, `download/DownloadQueueManager.kt`.
- `categories/player-video.md`: `player/screen/VideoPlayerScreenHost.kt` (`ProviderPlayerSection`), `player/chapters/IntroSkipMarkerClients.kt`.

## 6. Hazards
- **DO NOT RENAME**: `com.example.util.media.PluginJsEngine$Bridge` (`@JavascriptInterface` `"ViauraHost"`, kept in `app/proguard-rules.pro`) and `WafBridge` (`"ViauraWafHost"`).
- **Rule R4 (`cloudstream-lib.zip`)**: Never rename any file or `package` inside `cloudstream-lib.zip`; `.cs3` plugins invoke `*Kt` facade classes by exact name.
- Providers run through the JS plugin runtime (`PluginJsEngine`); CloudStream runtime was removed.

## 7. Zipped Parts
- `app/src/packed/cloudstream-lib.zip` → unpacks to `app/src/cloudstream-lib/` (`:cloudstream-lib` Gradle module, 163 files — see `07-zip-contents.md`).
- Unit test in `app/src/packed/unit-tests-src.zip`: `providers/HlsMasterPlaylistParsingTest.kt`.

- **Glass over normal content**: `glass/PageGlassBackdrop.kt` (`LocalPageGlassBackdrop`) lets `videoGlassBackdrop` blur a Compose screen (manga reader).
