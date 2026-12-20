# 03 — Folder Map (`app/src/main/java/com/example/`)

> **Reminder (Rule R1):** Folders are organized by **feature**, NOT by Kotlin `package`. Every file keeps its original `package` listed below. Never rename a `package`.

| Folder (under `com/example/`) | Files | Kotlin Package(s) Used | One-Line Purpose |
|---|---:|---|---|
| `ai/` | 6 | `com.example.ai` | Cloud AI providers, encrypted API key vault, subtitle translation service |
| `app/` | 9 | `com.example`, `com.example.ui.components`, `com.example.util` | App entry (`MainActivity`), intent/share routing, splash screen, crash reporting, haptics, PiP state, storage |
| `app/permissions/` | 1 | `com.example.ui.components` | Stepped storage/media/notification permissions onboarding UI |
| `app/update/` | 4 | `com.example.ui.components`, `com.example.update` | GitHub Releases in-app updater, release notes Markdown viewer, settings UI |
| `audio/` | 6 | `com.example.player`, `com.example.util` | Core audio playback queue engine, Smart Audio Booster DSP, tag metadata reader, resume history, per-video audio choice, online cache |
| `audio/artwork/` | 3 | `com.example.ui.components` | Audio album artwork loader, disk caches, adaptive color extractor |
| `audio/library/` | 11 | `com.example.ui.components`, `com.example.ui.screens`, `com.example.util` | Audio tab UI, folder/track list views, cards, file operations, picker dialog, library disk cache |
| `audio/notification/` | 4 | `com.example.player` | Audio foreground service, MediaSession notification builder, Android Auto `MediaBrowserService` |
| `audio/panels/` | 2 | `com.example.ui.components` | Video player audio track picker and audio delay panels |
| `audio/queue/` | 4 | `com.example.player` | `AudioPlaybackManager` queue ops, standby preloader, lyrics coordinator, EQ/focus/fader extensions |
| `audio/settings/` | 3 | `com.example.player` | Audio EQ presets, channel/surround modes, language matching, audio preferences |
| `audio/ui/` | 10 | `com.example.ui.components`, `com.example.ui.screens` | Full-screen audio player state/sections/sheets, mini audio player bar, seek scrubber, editors |
| `background/` | 15 | `com.example.background` | Animated canvas backdrop presets (aurora, seasonal, nature, sky, click-reactive) |
| `download/` | 4 | `com.example.util` | Download queue coordinator, record store, foreground service, public folder saver |
| `download/http/` | 4 | `com.example.download` | Multi-connection HTTP chunked fetcher, HLS/DASH segment fetcher, fetch tokens |
| `download/model/` | 2 | `com.example.download`, `com.example.util` | Download item and download plan models |
| `download/mux/` | 3 | `com.example.download` | Zero-copy EBML MKV stream muxer and mux input models |
| `download/probe/` | 3 | `com.example.download` | Online stream format prober (NewPipe + yt-dlp) and container sniffer |
| `download/tagging/` | 1 | `com.example.download` | M4A / MP3 / FLAC metadata and lyrics tag writer |
| `download/ui/` | 8 | `com.example`, `com.example.ui.components`, `com.example.ui.screens` | Downloads tab, active downloading cards, download options sheets, share-link `QuickDownloadActivity` |
| `glass/` | 13 | `com.example.ui.components` | Liquid glass modifiers, surfaces, M3 expressive shapes, grouped lists, pull-to-refresh, frame backdrop |
| `glass/controls/` | 2 | `com.example.ui.components` | `ViauraSlider`, `ViauraSwitch`, liquid seekbar drawing helpers |
| `library/` | 7 | `com.example.ui.components`, `com.example.util` | Video file ops, library disk cache, episode parser, natural sort, storage roots |
| `library/archive/` | 7 | `com.example.util.archive` | Random-access ZIP/TAR/RAR playlist engine and loopback stream server |
| `library/cards/` | 4 | `com.example.ui.components` | Video list/grid item cards, card style settings, thumbnail progress bar |
| `library/cleaner/` | 2 | `com.example.library.cleaner` | Duplicate/large/junk video storage cleaner engine and sheet |
| `library/files/` | 2 | `com.example.ui.components` | Floating directory picker sheet and move/copy progress bar |
| `library/folders/` | 3 | `com.example.ui.components`, `com.example.util` | Folder block list, creation date helper, modern folder glyph icon |
| `library/history/` | 6 | `com.example.ui.screens`, `com.example.util` | Recently played tab, recents folder/video/audio cards, playback history store, seen tracker |
| `library/home/` | 2 | `com.example.ui.screens` | `HomeScreen()` entry point and folder tree pruning helpers |
| `library/home/cards/` | 2 | `com.example.ui.screens` | Video folder list/grid/tree cards and tree rows |
| `library/home/dialogs/` | 4 | `com.example.ui.screens` | Home selection bars, folder info sheets, slash finder, rename/create dialogs |
| `library/home/sections/` | 9 | `com.example.ui.screens` | Home header/search, tab host, folder views, FABs, selection/dialog hosts |
| `library/home/state/` | 5 | `com.example.ui.screens` | `HomeScreenState`, `rememberHomeScreenState`, effects, derived lists, folder actions |
| `library/info/` | 9 | `com.example.ui.screens` | Media Information screen, extractor builder, overview/track/action cards, quality badges, audio info |
| `library/m3u/` | 2 | `com.example.util` | M3U / M3U8 IPTV playlist models and pure-JVM parser |
| `library/metadata/` | 3 | `com.example.util` | Local video/audio metadata extractor (`MediaMetadataRetriever` / `MediaExtractor`) & MKV/MP4 parsers |
| `library/mkv/` | 8 | `com.example.util` | EBML MKV engine, subtitle/mux coordinator, stream reader/parser/writer & seekable readers |
| `library/playlists/` | 18 | `com.example.ui.components`, `com.example.ui.screens`, `com.example.util` | Custom playlists tab, state/detail/root/action bars, cards, store, favourites, importer, shared playlist |
| `library/rename/` | 5 | `com.example.ui.components`, `com.example.util` | Bulk rename engine/sheet and inline rename text field |
| `library/scan/` | 3 | `com.example.ui.screens` | Device video folder scanner and `VideoItem` / `VideoFolder` models |
| `library/sort/` | 4 | `com.example.ui.components` | Sort & View popup, field chips section, pill controls, sort/layout enums |
| `library/thumbnails/` | 4 | `com.example.ui.components` | Video thumbnail memory/disk caches, async loader, prefetcher, views |
| `library/vault/` | 2 | `com.example.util` | Private vault folder models and PIN/storage manager |
| `lyrics/` | 10 | `com.example.preferences`, `com.example.repository.lyrics`, `com.example.util`, `com.example.utils.media` | Lyrics lookup repository, web fetcher, local sidecar reader, LRC parser/timing/cache |
| `lyrics/model/` | 2 | `com.example.domain.lyrics` | Lyrics data models (`Lyrics`, `SyncedLine`, `SyncedWord`) and provider catalog |
| `lyrics/online/` | 1 | `com.example.data.lyrics` | LRCLIB HTTP API client |
| `lyrics/providers/` *(in `lyrics-providers-src.zip`)* | 23 | `com.example.data.lyrics.providers` | 20+ lyrics providers (LRCLIB, BetterLyrics, KuGou, Musixmatch, NetEase, JioSaavn, etc.) |
| `lyrics/translation/` | 1 | `com.example.data.lyrics` | Keyless Google Translate lyrics line translator |
| `lyrics/ui/` | 4 | `com.example.ui.components` | Karaoke lyrics panel, loading skeleton, source picker dialog |
| `mediaserver/` | 6 | `com.example.mediaserver` | Jellyfin / Emby / Plex API client, sync bridge, browser tab, connection sheet, store |
| `network/` | 4 | `com.example.util`, `com.example.util.network` | Shared OkHttp client, DoH DNS resolver (`ViauraDns`), connectivity monitor, TLS CA bundle |
| `network/bypass/` | 3 | `com.example.util` | Local AntiDPI bypass proxy (`LocalBypassProxy`), web stream loopback proxy, bypass settings |
| `network/settings/` | 1 | `com.example.util` | Network tab stream & download AAC transcode preferences |
| `network/shares/` | 4 | `com.example.network.shares` | SMB / SFTP / FTP remote share client, loopback stream server, browser UI |
| `network/stream/` | 6 | `com.example.util` | Direct stream models, yt-dlp/direct URL resolver, recent streams store, header options |
| `network/ui/` | 3 | `com.example.ui.components`, `com.example.ui.screens` | Network tab UI, bypass settings card, recent stream rows |
| `online/` | 2 | `com.example.util` | Online watch-later/queue store and subscribed channel store |
| `online/model/` | 1 | `com.example.util` | Online channel search result model |
| `online/music/` | 9 | `com.example.util` | NewPipe YouTube Music search/stream/channel/playlist clients, `YtmSession`/`YtmAccountClient`, metadata cache |
| `online/recommend/` | 4 | `com.example.util` | Music recommendation blender & engine, video feed recommender, viewer interest profile |
| `online/search/` | 1 | `com.example.util` | Online music/video search ranking & deduplication |
| `online/ui/` | 16 | `com.example.ui.components`, `com.example.ui.screens` | Online Music & Video home panels/cards/builders/skeletons, channel detail/profile widgets, playlists tab, YTM login UI |
| `online/video/` | 2 | `com.example.util` | NewPipe YouTube video stream service and stream/comment models |
| `player/` | 3 | `com.example.util` | Sleep timer controller, screenshot saver, portrait header action bridge |
| `player/chapters/` | 4 | `com.example.player`, `com.example.ui.components` | Skip intro/outro button, chapter skip detector, online skip marker clients |
| `player/filters/` | 1 | `com.example.player` | Video filter presets and manual adjustments |
| `player/layout/` | 2 | `com.example.ui.components`, `com.example.ui.state` | Custom player control layout editor screen and layout config models |
| `player/mini/` | 4 | `com.example.player`, `com.example.ui.components` | Floating mini video player popup, session manager, foreground service |
| `player/xe/` | 13 | `com.example.player` | `ViauraPlayerController`, `VideoPlayerEngineView`, `XeAnime4kGlView`, `XeGlShaderPrograms`, ExoPlayer streaming, FX, smart recovery, track & `Xe` subtitle pipeline |
| `player/overlay/` | 18 | `com.example.ui.screens` | Player controls overlay, state/props, gestures, HUDs, scrubber, clock badge, glass styling, cast picker, mode enums |
| `player/panels/` | 5 | `com.example.ui.components` | Chapter, sleep timer, delay controls, and shared glass modal sheet frame |
| `player/panels/menu/` | 13 | `com.example.ui.components` | 3-dot overflow menu, speed, zoom, video/audio EQ, A-B loop, playlist, layout, quality panels |
| `player/panels/shared/` | 2 | `com.example.ui.components` | Reusable track/chapter rows, glass preset chips, stepper sliders, label formatters |
| `player/screen/` | 4 | `com.example.ui.screens` | `VideoPlayerScreen` thin host, `getPlayableFilePath`, container track fallbacks, pinned header panels |
| `player/screen/effects/` | 2 | `com.example.ui.screens` | Window/lifecycle/track sync effects & playback/failover/output effects |
| `player/screen/pinned/` | 3 | `com.example.ui.screens` | Portrait pinned-video `ChannelModeLayer`, `ChannelPlayerSection`, `ProviderPlayerSection` |
| `player/screen/playback/` | 1 | `com.example.ui.screens` | History position persistence, display rotation query, smooth exit & episode switching |
| `player/screen/sections/` | 4 | `com.example.ui.screens` | Surface + ambience glow layers, failure/tree overlays, `VideoPlayerOverlayHost` & callbacks |
| `player/screen/state/` | 2 | `com.example.ui.screens` | `VideoPlayerScreenState` holder and `rememberVideoPlayerScreenState` factory |
| `player/screen/streams/` | 1 | `com.example.ui.screens` | Online (YouTube), Network-link, HLS & Media-Plugin stream resolution and server failover |
| `player/screen/tracks/` | 1 | `com.example.ui.screens` | Per-video audio/subtitle track memory, uploaded subtitle restore/import & translation |
| `player/smart/` | 1 | `com.example.player` | Smart Auto Playback hardware/codec/HDR advisor |
| `providers/` | 1 | `com.example.util.media` | Media provider repository coordinator (Vega + CloudStream + Cinemeta) |
| `providers/browser/` | 4 | `com.example.ui.components`, `com.example.util.media` | Hidden WebView Cloudflare/login solver, stealth ad blocker, and in-app browser sheet |
| `providers/detail/` | 5 | `com.example.ui.screens` | Provider title detail page, modal sheets/pickers, season/audio/quality grouping |
| `providers/download/` | 3 | `com.example.ui.components` | Provider download sheet and parallel server/quality probing |
| `providers/hls/` | 2 | `com.example.util.media` | HLS master playlist rendition parser and models |
| `providers/manga/` | 2 | `com.example.ui.components`, `com.example.util.media` | Manga chapter detector and vertical page reader |
| `providers/model/` | 1 | `com.example.util.media` | Plugin catalog, media metadata, skip intervals, and failure diagnostic models |
| `providers/playback/` | 6 | `com.example.util.media` | Parallel server race probe, stream resolver, episode preload queue, server reputation |
| `providers/runtime/` | 3 | `com.example.util.media` | Vega JS WebView runtime host (`ViauraHost`), native crypto, cookie jar |
| `providers/settings/` | 1 | `com.example.util.media` | Provider stream language/server preferences |
| `providers/store/` | 3 | `com.example.util.media` | Multi-repo plugin install store, watch-later store, watched history store |
| `providers/thumbnails/` | 1 | `com.example.util.media` | Episode video-frame thumbnail grabber |
| `providers/ui/` | 4 | `com.example.ui.screens` | Provider home page, hero slider, post cards, adaptive thumb layout, plugin repository manager UI |
| `settings/` | 1 | `com.example.util` | Settings XML export/import backup manager |
| `settings/about/` | 2 | `com.example.ui.components` | About dashboard panel and device display/audio/hardware probe |
| `settings/advanced/` | 3 | `com.example.ui.components`, `com.example.ui.state` | Advanced settings tab (`xe.conf`, `input.conf`, crash/diagnostic settings) |
| `settings/ai/` | 2 | `com.example.ui.components` | AI Features settings tab and shared AI row widgets |
| `settings/appearance/` | 3 | `com.example.ui.components` | Interface Appearance tab, theme gradient editor, live preview controls |
| `settings/dashboard/` | 8 | `com.example.ui.components` | Settings dashboard sheet host, search overlay/focus, chrome widgets, Appearance/Glass/Decoder/Audio tab sections |
| `settings/folders/` | 5 | `com.example.ui.components` | Folders settings tab, remembered state/cache, video/audio/block/vault sections and row cards |
| `settings/i18n/` | 2 | `com.example.ui.i18n` | `Text` translation composable and `I18n` language loader |
| `settings/state/` | 6 | `com.example.ui.state` | `AppViewModel`, `UiState`, `PlayerSettings`, `SettingsPreferencesManager`, enums, strings |
| `settings/subtitles/` | 7 | `com.example.ui.components` | Settings > Subtitles, Player, Gesture, Network panels, preferred language & loaded font sections, shared row widgets |
| `system/shortcuts/` | 1 | `com.example.system.shortcuts` | App launcher dynamic shortcuts |
| `system/widgets/` | 4 | `com.example.system.widgets` | Android home screen widgets (Music Player, Compact, Slim, Continue Watching) |
| `theme/` | 7 | `com.example.ui.theme` | App Compose theme, accent gradients, typography (`viaura.otf`), dynamic System tone |
| `theme/picker/` | 2 | `com.example.ui.components` | Muted circular color picker and System tone picker panel |
| `torrent/` | 7 | `com.example.torrent` | `libtorrent4j` catalog reader, single-file downloader, magnet parser, loopback streamer |
| `torrent/ui/` | 1 | `com.example.ui.components` | Torrent file picker bottom sheet (download-only) |
| `util/` | 1 | `com.example.ui.components` | `VoiceSearchButton` and `CaretEndTextField` |
| `widgets/` *(in `widgets-src.zip`)* | 16 | `com.example.ui.components` | Bottom nav bar, header bar, `StyledIcon`, delete confirm sheet, bounce click, marquee text |
| `ytdlp/` | 6 | `com.example.ytdlp` | yt-dlp runtime installer, updater, persistent Python worker, URL router, prefs |
