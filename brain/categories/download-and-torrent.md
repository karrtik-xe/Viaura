# Category: Downloads, Stream Probing, MKV Muxing & Torrents

## 1. Purpose & Folders Covered
Implements the multi-source download manager (YouTube, direct links, media providers), multi-connection HTTP/HLS/DASH downloaders, fast EBML MKV muxer, audio tag writer, stream prober, Downloads UI, QuickDownload share target, and download-only `libtorrent4j` torrent engine.
Folders: `download/`, `download/http/`, `download/model/`, `download/mux/`, `download/probe/`, `download/tagging/`, `download/ui/`, `torrent/`, `torrent/ui/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `download/ArchiveEpisodeDownloader.kt` | Extracts and downloads single `archive://` episodes via Range/streaming without probing | `ArchiveEpisodeDownloader` | 187 |
| `download/DownloadForegroundNotificationService.kt` | Foreground notification service for active downloads | `DownloadForegroundService` | 226 |
| `download/DownloadPublicFolderSaver.kt` | Exports finished files to public Movies/Viaura or Music/Viaura | `DownloadFileSaver` | 131 |
| `download/DownloadQueueManager.kt` | Global download queue, parallel cover/subtitle fetch, muxing, transcoding | `DownloadManager` | 646 |
| `download/DownloadRecordStore.kt` | Persists download queue and progress across restarts | `DownloadStore` | 104 |
| `download/http/ChunkedHttpFetcher.kt` | 8-connection HTTP range downloader with retry and 256 KB buffers | `HttpFetch` | 445 |
| `download/http/FastFileCopy.kt` | Fast NIO/buffered file copy helper | `FastFileCopy` | 41 |
| `download/http/FetchExceptionsAndTokens.kt` | Cancellation token and HTTP/expiry/range exceptions | `FetchCancelled`, `HttpStatusException`, `LinkExpiredException`, `RangeIgnored` | 62 |
| `download/http/HlsDashSegmentFetcher.kt` | Parallel HLS/DASH segment downloader with damped size estimates | `SegmentFetch` | 342 |
| `download/model/DownloadItemModels.kt` | Persisted download item, status, source type, and format models | `DownloadStatus`, `DownloadSourceType`, `DownloadItem`, `DownloadFormat` | 83 |
| `download/model/DownloadPlanModels.kt` | Download execution plan (streams, subtitles, chapters) | `PlanPart`, `PlanSubtitle`, `PlanChapter`, `DownloadPlan` | 124 |
| `download/mux/AudioTranscoder.kt` | Opt-in Opus/Vorbis → TV-compatible AAC transcoder | `AudioTranscoder` | 192 |
| `download/mux/MkvStreamMuxer.kt` | Zero-copy `DirectByteStream` EBML MKV muxer with cover/subtitles | `MkvMuxer` | 749 |
| `download/mux/MuxInputModels.kt` | Input models and exceptions for MKV muxing | `UnsupportedMuxException`, `MuxSource`, `MuxSubtitle` | 17 |
| `download/probe/MediaContainerDetector.kt` | Sniffs actual container format from magic bytes | `ContainerSniffer` | 54 |
| `download/probe/OnlineMediaProber.kt` | Probes stream qualities via NewPipe `StreamInfo` first, yt-dlp fallback | `MediaProbe` | 724 |
| `download/probe/ProbeResultModels.kt` | Video/audio format choices and link info models | `RawFormat`, `VideoChoice`, `AudioChoice`, `LinkInfo` | 93 |
| `download/tagging/AudioTagWriter.kt` | Writes metadata, lyrics, and cover art to M4A, MP3, and FLAC | `AudioTagger` | 390 |
| `download/ui/DownloadGlassSheetFrame.kt` | Liquid glass modal sheet wrapper for download panels | `DownloadGlassSheet` | 273 |
| `download/ui/DownloadSheetWidgets.kt` | Shared UI widgets across all download sheets | `DownloadSheetHeader`, `DownloadModeTabs`, `SelectorRow` | 582 |
| `download/ui/DownloadingItemCards.kt` | Active in-progress download list and grid card widgets | `DownloadingListCard`, `DownloadingGridCard` | 536 |
| `download/ui/DownloadsListEntries.kt` | Downloaded folder/item cards and lyrics detection helpers | `DownloadsContentEntry`, `DownloadsFolderCard` | 263 |
| `download/ui/DownloadsTab.kt` | Downloads bottom tab coordinator matching folder library design | `DownloadsTabContent` | 818 |
| `download/ui/OnlineBatchDownloadSheet.kt` | Multi-item batch download selector sheet | `BatchEdit`, `OnlineBatchDownloader`, `OnlineBatchDownloadHost` | 404 |
| `download/ui/OnlineDownloadOptionsSheet.kt` | Quality/audio/subtitle selector sheet for downloads | `DownloadOptionsSheet` | 550 |
| `download/ui/ShareLinkQuickDownloadActivity.kt` | Translucent share-target Activity opening download sheet over other apps | `QuickDownloadActivity` | 77 |
| `torrent/TorrentCatalogModels.kt` | Torrent file list, magnet, and exception models | `TorrentFileItem`, `TorrentCatalog`, `ParsedMagnet`, `TorrentException` | 60 |
| `torrent/TorrentFileDownloader.kt` | Single-file sequential torrent downloader (pausable) | `TorrentDownloadEngine` | 271 |
| `torrent/TorrentFileListReader.kt` | `libtorrent4j` metadata session reading torrent file catalogs | `TorrentCatalogs`, `TorrentCatalogEngine` | 578 |
| `torrent/TorrentLoopbackStreamServer.kt` | Provider-only loopback HTTP torrent streamer (`PluginStreamResolver`) | `TorrentStreamState`, `TorrentStreamer` | 852 |
| `torrent/TorrentPickerRequests.kt` | Global state trigger for opening torrent file picker | `TorrentPickerRequest`, `TorrentPickerState` | 55 |
| `torrent/TorrentSourceParsing.kt` | Magnet URI & `.torrent` file source parsing and hash extraction | `isTorrentSource`, `parseMagnet`, `canonicalInfoHash` | 333 |
| `torrent/TorrentTrackerEndpointReader.kt` | Reads tracker endpoints from `.torrent` bencode safely | `TorrentMetadataEndpoints` | 154 |
| `torrent/ui/TorrentFilePickerSheet.kt` | Download-only torrent file selection bottom sheet | `TorrentPickerHost` | 357 |

## 3. Quick Answers ("If you want to change…")
- **Download queue scheduling, retries, or cover/subtitle parallel fetch**: open `download/DownloadQueueManager.kt`.
- **HTTP chunked speed/connections or HLS/DASH segment merging**: open `download/http/ChunkedHttpFetcher.kt` and `HlsDashSegmentFetcher.kt`.
- **Slow `Finishing…` phase or MKV muxing**: open `download/mux/MkvStreamMuxer.kt` and `AudioTranscoder.kt`.
- **Quality probing for YouTube or web URLs**: open `download/probe/OnlineMediaProber.kt`.
- **Audio metadata/cover/lyrics embedding**: open `download/tagging/AudioTagWriter.kt`.
- **Download quality/options bottom sheet**: open `download/ui/OnlineDownloadOptionsSheet.kt` and `DownloadSheetWidgets.kt`.
- **Downloads tab UI or active downloading item cards**: open `download/ui/DownloadsTab.kt` and `DownloadingItemCards.kt`.
- **Share-target Quick Download overlay**: open `download/ui/ShareLinkQuickDownloadActivity.kt`.
- **Torrent file picker or download engine**: open `torrent/TorrentFileListReader.kt`, `TorrentFileDownloader.kt`, `torrent/ui/TorrentFilePickerSheet.kt`.
- **Provider torrent streaming (`TorraStream`)**: open `torrent/TorrentLoopbackStreamServer.kt`.

## 4. Data Flow
User requests from `OnlineDownloadOptionsSheet`, `MediaDownloadSheet` (`providers/download/`), `QuickDownloadActivity`, or `OnlineBatchDownloadHost` submit a `DownloadPlan` to `DownloadManager` (`download/DownloadQueueManager.kt`). `DownloadManager` starts `DownloadForegroundService`, probes streams via `MediaProbe`, downloads parts via `HttpFetch` / `SegmentFetch` / `TorrentDownloadEngine`, muxes with `MkvMuxer` or tags via `AudioTagger`, and exports via `DownloadFileSaver`.

## 5. Related Categories & Files
- `categories/providers-and-cloudstream.md`: `providers/download/ProviderDownloadSheet.kt`, `providers/playback/PluginStreamResolver.kt`.
- `categories/online-music-and-video.md`: `online/video/YouTubeVideoStreamService.kt`, `online/ui/OnlineCardSwipeToolbar.kt`.
- `categories/ytdlp-and-background.md`: `ytdlp/YtdlpRuntimeInstaller.kt`.
- `categories/network-and-media-server.md`: `network/settings/NetworkStreamPrefs.kt`.

## 6. Hazards
- **DO NOT MOVE OR RENAME**: `QuickDownloadActivity` (`com.example.QuickDownloadActivity`) and `DownloadForegroundService` (`com.example.util.DownloadForegroundService`) in `AndroidManifest.xml`.
- **ProGuard**: `com.example.torrent.**` and `org.libtorrent4j.**` are kept for JNI/SWIG native callbacks (`app/proguard-rules.pro`).
- **Rule R10**: Torrents remain download-only in the UI; `TorrentStreamer` is invoked exclusively by media provider playback.
- **Reflection**: `download/probe/OnlineMediaProber.kt` uses `getMethod("getCodec")` / `getMethod("getBitrate")`.

## 7. Zipped Parts
- Uses `viaura_*.xml` icons (`app/src/packed/viaura-icons.zip`).
