# Feature Specification: Media Providers Engine Parity & Fast Stable Downloads

**Feature Branch**: `main` (tracked under `specs/001-media-providers-download`)
**Created**: 2026-12-10
**Status**: Draft

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Multi-Repository & Shortcut Management with Rich Provider Info (Priority: P1)
As a user in **Network > Media**, I can add multiple Vega or CloudStream repositories using full URLs, `cloudstreamrepo://`, `https://cs.repo/?...`, short codes (`864`, `viaurax`), or Vega short names (`author`, `author@cb`, `author@gl`, `author@bb` on GitHub/Codeberg/GitLab/Bitbucket), switch between or view all loaded repositories, and inspect each plugin's author(s), repository name/link, version, language, size, and description—without changing Viaura's Liquid Glass UI.

**Independent Test**: Load a Vega repo shortcut (`Zenda-Cross` or `author@cb`), load a CloudStream short code/repo (`864`), verify both repositories stay listed and switchable, custom Vega `path` entries install cleanly, `.cs3` SHA-256 hashes verify on install, and each provider row displays author and repository info.

**Acceptance Scenarios**:
1. **Given** a user enters `Zenda-Cross` (or `author@cb`, `author@gl`, `author@bb`, Codeberg/GitLab/Bitbucket URL, or CloudStream `repo.json` / short code), **When** they tap load, **Then** the repository resolves, merges/saves into the multi-repo list, and displays all available providers with name, author(s), repository name/link, version, language, size, and description.
2. **Given** a Vega `manifest.json` entry includes a custom `"path"` field (e.g. `providers/netflix`), **When** installing the provider, **Then** modules are fetched from `<base>/<path>/<module>.js` (falling back to `/dist/<value>/`), and `.cs3` installs verify `sha256-...` hashes when provided.

---

### User Story 2 - Smooth Playback, Full Metadata, Creator Info, Chapters & Skip Markers (Priority: P1)
As a user opening a provider title or playing a video, the underlying CloudStream (`.cs3`) and Vega (`JS`) engines extract full metadata (synopsis, year, duration, status, content rating, creator/director/writer, cast, tags, recommendations, trailer link, web URL, IMDb/TMDb/MAL/AniList IDs, episode descriptions), optionally enrich sparse metadata via Cinemeta (`v3-cinemeta.strem.io`), pass `imdbId`/`malId`/`season`/`episode` + provider `skip` intervals into the player's chapter/skip-intro pipeline, and route CloudStream HTTP/extractor traffic through Viaura's `ViauraDns` (DoH) + `NetworkBypass` (AntiDPI) + WebView/Cloudflare challenge session just like Vega does.

**Independent Test**: Open a movie/series in a CloudStream or Vega provider, inspect the Media Detail card for creator/director, year, trailer/web links, episode descriptions, author/repo info, and verify playback starts smoothly through DoH/AntiDPI with chapters/skip markers populated.

**Acceptance Scenarios**:
1. **Given** a CloudStream `.cs3` provider makes HTTP requests to an ISP-blocked domain, **When** `ViauraDns` (DoH) or `NetworkBypass` (AntiDPI) is active, **Then** `cloudstream-lib`'s `OkHttpClient` uses Viaura's DoH resolver and bypass proxy fallback automatically.
2. **Given** a title has `imdbId` (or CloudStream `syncData` IDs) and `populateMeta` or sparse metadata, **When** `MediaDetailScreen` opens, **Then** creator/director, year, runtime, cast, trailer URL, and episode details are shown inside Viaura's existing Liquid Glass detail card, and `PluginPlaybackSession` carries IDs and `skip` intervals to `VideoPlayerScreenHost` so `OnlineSkipMarkerService` / chapters work.
3. **Given** a Vega provider expects `isDownload: true` during download link resolution or `extractors`/large JSON responses up to 32 MB, **When** resolving links for download vs playback, **Then** `ProviderApiRepository` passes `isDownload = true` for downloads (and `false` for playback), and `PluginJsEngine` supports 32 MB responses and enhanced Cloudflare/DDoS-Guard detection.

---

### User Story 3 - Clear Playback & Resolution Failure Explanations (Priority: P1)
As a user, whenever a provider video fails to resolve or fails to play on one or all servers, Viaura explains *why* it failed clearly (e.g., HTTP 403/404/429, Cloudflare/login check required, DNS/ISP block, timeout, expired link, or unsupported codec/container) in both the bottom notification/sheet and the player's error overlay, with per-server failure details and quick Retry / Switch Server actions.

**Independent Test**: Trigger a playback failure (e.g., 403/404 or unreachable host or all servers failing), verify the player overlay and bottom explanation banner show a clear human-readable root cause + per-server summary instead of a generic "Playback failed on all available servers".

**Acceptance Scenarios**:
1. **Given** all servers fail during `StreamProbe` or player playback, **When** the error overlay or bottom notification appears, **Then** it shows the specific diagnosed cause (HTTP status, Cloudflare/login wall, ISP/DNS block, timeout, or format/codec error) plus a breakdown of tried servers and Retry / Choose Server / Network Bypass actions.

---

### User Story 4 - Better Provider Download Extraction + Stable Size & Fast Finishing for Online Videos (Priority: P1)
As a user downloading online videos (YouTube/yt-dlp, direct HTTP, HLS/DASH, or Media providers), the displayed total download size stays stable instead of jumping up and down every second, and `"Finishing..."` completes rapidly without unnecessary audio re-encoding or redundant full-file copies.

**Independent Test**: Download a multi-segment HLS/DASH online video and a provider video; observe that `downloadedBytes / totalBytes` progresses smoothly without wild total-size oscillations, and `PROCESSING` ("Finishing...") finishes quickly using fast direct copy/muxing (with optional TV-compatible AAC transcoding disabled by default in Settings > Network > Download).

**Acceptance Scenarios**:
1. **Given** an HLS or multi-part online video download is running, **When** segments complete with variable bitrates, **Then** `totalBytes` does not jump up and down erratically (initial measured/declared estimate is stabilized via damped/monotonic smoothing and only finalized when download completes or exact `Content-Length` is known).
2. **Given** a download enters `PROCESSING` ("Finishing..."), **When** the user has not enabled TV-compatible AAC conversion, **Then** `AudioTranscoder` does NOT re-encode Opus/Vorbis audio via slow `MediaCodec`, subtitles/cover fetches do not block for long timeouts, `MkvStreamMuxer` avoids per-frame byte-array churn, and compatible single-file streams save directly with minimal disk copies.

### Edge Cases
- What if a CloudStream `.cs3` extension throws an exception inside `loadLinks` after returning 0 links vs partial links? Partial links are kept with failure reasons recorded for failed extractors; if 0 links, the root-cause exception is classified into a clear message.
- What if a provider's `imdbId` is missing or Cinemeta times out? Provider metadata renders immediately without blocking; Cinemeta enriches asynchronously and fails silently.
- What if an HLS stream uses `AUDIO` separate rendition (`#EXT-X-MEDIA:TYPE=AUDIO`) or `EXT-X-KEY:AES-128`? Both video and audio segments are downloaded/decrypted cleanly without hanging.
- What if `"TV-compatible AAC audio"` is enabled in Settings > Network > Download? Opus/Vorbis tracks still transcode to AAC as before for legacy TVs.

## Requirements *(mandatory)*

### Functional Requirements
- **FR-001**: `MediaPluginStore` MUST support multiple saved repositories, Vega short names (`author`, `author@cb`, `author@gl`, `author@bb`), Codeberg/GitLab/Bitbucket/GitHub/custom manifest URLs, Vega custom `"path"`, CloudStream `authors` & `repositoryUrl`, and `.cs3` SHA-256 hash validation.
- **FR-002**: `PluginRepositoryManager` MUST keep Viaura's Liquid Glass UI while exposing saved repository switcher/info, author name(s), repository link/source badge, and a provider info sheet.
- **FR-003**: `cloudstream-lib` (`RequestsHelper`, `CloudflareKiller`, `CloudStreamEngine`) MUST integrate with Viaura's `ViauraDns` (DoH) and `NetworkBypass` (AntiDPI proxy) via injected hooks so `.cs3` extensions have identical network bypass capabilities to Vega.
- **FR-004**: `ProviderApiRepository`, `PluginJsEngine`, and `provider_js_runtime.js` MUST pass `isDownload = true` when resolving download links, support 32 MB HTTP responses, detect HTML/Challenge bodies more reliably, and normalize `Stream` skip intervals / metadata fields.
- **FR-005**: `MediaInfo` and `MediaDetailScreen` MUST include and display `year`, `director`/`creator`, `imdbId`/`tmdbId`, `trailerUrl`, `episode.description`, provider author/repo info, and optional Cinemeta enrichment, while preserving Viaura's card design.
- **FR-006**: `PluginPlaybackSession` and `VideoPlayerScreenHost` MUST receive `imdbId`/`malId`/`season`/`episode` and `skip` intervals so `OnlineSkipMarkerService` and chapter markers work for provider videos, and MUST record & display clear human-readable failure explanations (`PlaybackFailureReason`) in the error overlay and bottom notification when playback/resolution fails.
- **FR-007**: `HlsDashSegmentFetcher` and `DownloadQueueManager` MUST stabilize `totalBytes` updates (eliminating erratic up/down jumps) and accelerate `"Finishing..."` by avoiding default Opus->AAC re-encoding (making it an opt-in setting in `NetworkSettings` / `SubtitleSettingsTab`), reducing `MkvStreamMuxer` allocations/copies, and bounding cover/subtitle pre-fetch delays.
- **FR-008**: All new UI strings MUST be added to `lang_english.json`, `lang_hinglish.json`, and `lang_hindi_devanagari.json`, and `brain.md` MUST be updated (`R8`, `R11`).

### Key Entities
- **SavedPluginRepo**: Repository URL/code, display name, author/host key, engine type, last loaded timestamp.
- **MediaPluginInfo**: Extended with `authors`, `repoUrl`, `repoName`, `pluginPath`, `hasSettings`, `adult`.
- **MediaInfo / MediaDirectLink / MediaStream**: Extended with `year`, `creator` (director/writer), `imdbId`, `tmdbId`, `malId`, `anilistId`, `trailerUrl`, `skipIntervals`, and `isDownload` parameter on `loadStreams`.
- **PlaybackFailureInfo**: Structured cause category (`NETWORK_BLOCK`, `HTTP_AUTH`, `CLOUDFLARE`, `EXPIRED`, `TIMEOUT`, `CODEC_FORMAT`, `NO_LINKS`), summary, and per-server failure breakdown.

## Success Criteria *(mandatory)*
- **SC-001**: Both Vega (`JS`) and CloudStream (`.cs3`) providers work with `ViauraDns` + `NetworkBypass` + WebView challenge sessions, custom `"path"`, and `isDownload` flag.
- **SC-002**: `MediaDetailScreen` renders creator/director, year, trailer/web links, episode descriptions, author/repo info, and Cinemeta-enriched metadata inside Viaura's Liquid Glass UI.
- **SC-003**: Playback/resolve failures show a clear diagnosed reason and server breakdown instead of a generic error.
- **SC-004**: Online video downloads display monotonic/stable total size without segment-by-segment oscillation, and `"Finishing..."` avoids slow software audio transcoding by default and eliminates redundant buffer copies.
- **SC-005**: Kotlin syntax/compilation checks (or Gradle compile check if SDK/tooling allows; otherwise static verification per `R9`) and unit tests pass cleanly, `cloudstream-lib.zip` is properly re-packed, and changes are committed & pushed cleanly to `karrtik-xe/Viaura`.
