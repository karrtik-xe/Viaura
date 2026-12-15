# 02 — Task → Category → File Finder

All paths are relative to `app/src/main/java/com/example/` unless prefixed with `app/`, `.github/`, or `tools/`.

| I want to change… | Category Brain | Open File(s) |
|---|---|---|
| App launch, intents, PiP, `Screen` navigation | `categories/app-core.md` | `app/AppEntryActivity.kt`, `app/MainActivityIntentAndShareHandler.kt` |
| Startup splash animation | `categories/app-core.md` | `app/StartupSplashScreen.kt` |
| Crash capture, native tombstones, crash sheet | `categories/app-core.md` | `app/CrashReasonRecorder.kt`, `app/CrashTombstoneDecoder.kt`, `app/CrashReportSheet.kt` |
| Storage / media / notification permissions flow | `categories/app-core.md` | `app/permissions/StoragePermissionHelper.kt` |
| In-app GitHub Releases updater & What's New | `categories/app-core.md` | `app/update/GithubReleaseUpdater.kt`, `app/update/UpdateSettingsCardAndSheet.kt`, `app/update/ReleaseNotesMarkdownView.kt` |
| Android home screen widgets & app shortcuts | `categories/app-core.md` | `system/widgets/*`, `system/shortcuts/ViauraShortcuts.kt` |
| Home screen, folder list, bottom bar tabs, Recent button | `categories/library-home-and-scan.md` | `library/home/HomeLibraryScreen.kt`, `library/home/state/*`, `library/home/sections/*`, `library/home/cards/*`, `library/home/dialogs/*` |
| Local video scanner & `VideoItem`/`VideoFolder` models | `categories/library-home-and-scan.md` | `library/scan/VideoFolderScanEngine.kt`, `library/scan/VideoLibraryModels.kt` |
| Video list/grid cards, card style, progress bars | `categories/library-home-and-scan.md` | `library/cards/VideoListItemCard.kt`, `library/cards/VideoGridItemCard.kt`, `library/cards/CardStyleSettings.kt`, `library/cards/ThumbnailPlayedProgress.kt` |
| Video thumbnail cache, loader, prefetcher | `categories/library-home-and-scan.md` | `library/thumbnails/VideoThumbnailCaches.kt`, `VideoThumbnailLoading.kt`, `VideoThumbnailPrefetch.kt`, `VideoThumbnailViews.kt` |
| Sort & View popup and sort models | `categories/library-home-and-scan.md` | `library/sort/SortAndViewOptionsPopup.kt`, `SortAndViewFieldChipsSection.kt`, `library/sort/SortAndViewPillControls.kt`, `library/sort/SortAndViewModels.kt` |
| Bulk rename & inline rename | `categories/library-home-and-scan.md` | `library/rename/BulkRenameSheetHost.kt`, `BulkRenameEditorBody.kt`, `BulkRenameComputation.kt`, `InlineRenameTextField.kt` |
| Video file operations (copy, move, delete, share) | `categories/library-home-and-scan.md` | `library/VideoFileOperations.kt`, `library/files/DirectoryPickerSheet.kt`, `library/files/MoveCopyProgressBar.kt` |
| Storage cleaner (duplicates / junk) | `categories/library-home-and-scan.md` | `library/cleaner/StorageCleanerEngine.kt`, `library/cleaner/StorageCleanerSheet.kt` |
| Media Information screen & quality badges | `categories/library-home-and-scan.md` | `library/info/MediaInformationPage.kt`, `MediaExtractorInfoBuilder.kt`, `MediaOverviewCard.kt`, `MediaInfoCardsAndActions.kt`, `MediaQualityBadges.kt`, `MediaInfoExtras.kt`, `AudioInfoPanels.kt` |
| MKV tracks, chapters, attachments (EBML) & container metadata | `categories/library-home-and-scan.md` | `library/mkv/MkvEbmlEngine.kt`, `MkvSubtitleAndMuxCoordinator.kt`, `MkvEbmlStreamReader.kt`, `MkvEbmlReaderBlockAndTrackParser.kt`, `MkvEbmlStreamWriter.kt`, `MkvContainerModels.kt`, `library/metadata/MediaFileMetadataExtractor.kt`, `MediaContainerHeaderParsers.kt` |
| Playlists tab, favourites, saved, add-to-playlist | `categories/library-playlists-history-vault.md` | `library/playlists/CustomPlaylistsTab.kt`, `CustomPlaylistsTabState.kt`, `CustomPlaylistDetailView.kt`, `CustomPlaylistGridRootView.kt`, `CustomPlaylistActionBarsAndDialogs.kt`, `CustomPlaylistCard.kt`, `CustomPlaylistStore.kt`, `SharedPlaylistPage.kt`, `AddToPlaylistPickerDialog.kt` |
| Recently played tab, resume history, seen/unplayed | `categories/library-playlists-history-vault.md` | `library/history/RecentlyPlayedTab.kt`, `RecentlyPlayedCardsAndFormatters.kt`, `VideoPlaybackHistoryStore.kt`, `SeenUnplayedTracker.kt` |
| Private vault & PIN lock | `categories/library-playlists-history-vault.md` | `library/vault/PrivateVaultStore.kt`, `library/vault/PrivateVaultModels.kt` |
| ZIP/TAR/RAR archive playlists | `categories/library-playlists-history-vault.md` | `library/archive/ArchiveTocEngine.kt`, `ArchiveLoopbackStreamServer.kt`, `ArchiveRecordStore.kt` |
| M3U / IPTV playlist parsing | `categories/library-playlists-history-vault.md` | `library/m3u/M3uPlaylistTextParser.kt`, `library/m3u/M3uPlaylistModels.kt` |
| Video player screen host, state, streams, pinned mode, back transitions | `categories/player-video.md` | `player/screen/VideoPlayerScreenHost.kt`, `player/screen/{state,effects,streams,tracks,playback,sections,pinned}/*`, `player/screen/ContainerTrackFallbacks.kt` |
| Video player controls overlay, HUD pills, pinch zoom, scrubbers | `categories/player-video.md` | `player/overlay/VideoPlayerControlsOverlay.kt`, `VideoPlayerOverlayModels.kt`, `PlayerOverlayTouchGestureSurface.kt`, `PlayerOverlayControlsHud.kt`, `PlayerScrubberBar.kt`, `PlayerGlassStyling.kt`, `ClockBatteryBadge.kt`, `SystemCastPicker.kt` |
| 3-dot More menu, speed, zoom, EQ, playlist, layout, quality panels | `categories/player-video.md` | `player/panels/menu/*`, `player/panels/shared/*`, `PlayerGlassModalSheet.kt` |
| Sleep timer logic & UI | `categories/player-video.md` | `player/SleepTimerController.kt`, `player/panels/SleepTimerPanel.kt` |
| Chapters panel & intro/outro skip button/API | `categories/player-video.md` | `player/panels/ChapterSelectionPanel.kt`, `player/chapters/*` |
| Player control layout editor | `categories/player-video.md` | `player/layout/ControlLayoutEditorScreen.kt`, `player/layout/PlayerControlLayoutModels.kt` |
| Video filter presets | `categories/player-video.md` | `player/filters/VideoFilterPresets.kt` |
| Mini video player popup & background playback | `categories/player-video.md` | `player/mini/MiniVideoPlayerPopup.kt`, `VideoMiniSessionManager.kt`, `VideoMiniForegroundService.kt` |
| Smart Auto Playback hardware/HDR advice | `categories/player-video.md` | `player/smart/SmartAutoPlaybackAdvisor.kt` |
| Media3 ExoPlayer controller (load, seek, tracks, filters, decoder) | `categories/player-xe-engine.md` | `player/xe/XePlayerEngineController.kt`, `player/xe/*` |
| Video engine `TextureView` & `AssHandler` overlays | `categories/player-xe-engine.md` | `player/xe/XeVideoEngineView.kt` |
| Subtitle track picker, device scan & delay panels | `categories/subtitles.md` | `subtitles/panels/SubtitleSelectionPanel.kt`, `SubtitleLocalAndOnlineSearchSection.kt`, `subtitles/panels/SubtitleDelayPanel.kt` |
| Subtitle style panel (typography, colors, misc) | `categories/subtitles.md` | `subtitles/style/SubtitleStylePanelRoot.kt`, `SubtitleTypographySection.kt`, `SubtitleColorSection.kt`, `SubtitleMiscAndAdvancedSections.kt` |
| ASS/SSA per-style editor & override engine | `categories/subtitles.md` | `subtitles/ass/AssStyleEditorContent.kt`, `AssStyleRewriteEngine.kt`, `AssOverrideStores.kt`, `AssStyleModels.kt` |
| SRT/VTT/ASS parsing & conversion engine | `categories/subtitles.md` | `subtitles/engine/SubtitleConversionEngine.kt`, `SubtitleFormatToAssConverter.kt`, `AssSubtitleParser.kt` |
| Subtitle fonts (embedded, user, Google Fonts, Go-Noto) | `categories/subtitles.md` | `subtitles/fonts/SubtitleFontResolver.kt`, `SubtitleSystemFallbackFonts.kt`, `SubtitleAssFallbackRewriter.kt`, `SubtitleEmbeddedAndTtfFontExtractor.kt`, `subtitles/fonts/GoogleFontsDownloader.kt` |
| Bazarr-style online subtitle search | `categories/subtitles.md` | `subtitles/online/OnlineSubtitleSearch.kt`, `OnlineSubtitleSearchUiAndState.kt` |
| Subtitle persistence, file picker, raw text editor | `categories/subtitles.md` | `subtitles/store/*`, `subtitles/ui/SubtitleFilePickerDialog.kt`, `subtitles/ui/RawSubtitleTextEditor.kt` |
| Full-screen audio player & mini audio bar | `categories/audio.md` | `audio/ui/AudioPlayerFullScreen.kt`, `AudioPlayerScreenState.kt`, `AudioPlayerTopAndCenterSections.kt`, `AudioPlayerInfoSection.kt`, `AudioPlayerControlsSection.kt`, `AudioPlayerQueueSheet.kt`, `AudioPlayerLyricsAndInfoSheets.kt`, `AudioPlayerControlsAndToolSheets.kt`, `MiniAudioPlayerBar.kt`, `AudioSeekScrubber.kt` |
| Audio playback queue engine, FX, lyrics & standby preload | `categories/audio.md` | `audio/AudioQueuePlaybackCore.kt`, `audio/queue/*`, `audio/DisabledOnlineAudioCacheStub.kt`, `audio/AudioResumeHistoryStore.kt` |
| Audio foreground service, notification & Android Auto | `categories/audio.md` | `audio/notification/AudioPlaybackForegroundService.kt`, `AudioNotificationBuilder.kt`, `AudioMediaBrowserService.kt` |
| Audio tab, folders/tracks cards, file ops, preferred rules | `categories/audio.md` | `audio/library/AudioMusicTab.kt`, `AudioMusicTabFolderAndTrackViews.kt`, `AudioFolderCards.kt`, `AudioTrackCards.kt`, `AudioFolderVideoPickerSheet.kt` |
| Audio track picker/delay panels, EQ models, artwork | `categories/audio.md` | `audio/panels/*`, `audio/settings/*`, `audio/artwork/*` |
| Online music (YouTube Music NewPipe & signed-in YTM) | `categories/online-music-and-video.md` | `online/music/YouTubeMusicSearchService.kt`, `YouTubeMusicChannelAndPlaylistClient.kt`, `YtmAccountClient.kt`, `YtmSession.kt`, `online/ui/OnlineMusicHomePanel.kt`, `OnlineMusicBrowseAndSearchContent.kt`, `OnlineMusicHomeStateAndBuilder.kt`, `OnlineMusicHomeComponents.kt` |
| Online video (YouTube streams, comments, channel page) | `categories/online-music-and-video.md` | `online/video/YouTubeVideoStreamService.kt`, `online/ui/OnlineVideoHomePanel.kt`, `OnlineVideoHomeCardsAndSkeletons.kt`, `ChannelDetailPage.kt`, `ChannelProfileAndTabWidgets.kt` |
| Online recommendations, search ranking & interest profile | `categories/online-music-and-video.md` | `online/recommend/MusicRecommendationBlender.kt`, `MusicRecommendationEngineAndSources.kt`, `VideoFeedRecommender.kt`, `ViewerInterestProfile.kt`, `online/search/OnlineSearchResultRanker.kt` |
| Lyrics lookup, race engine, local sidecars & translation | `categories/lyrics.md` | `lyrics/LyricsLookupRepository.kt`, `LyricsWebFetcher.kt`, `LocalLyricsSidecarReader.kt`, `lyrics/translation/LyricsLineTranslator.kt` |
| Individual lyrics providers (20+ sources) | `categories/lyrics.md` | `lyrics/providers/*` (inside `app/src/packed/lyrics-providers-src.zip`) |
| Karaoke lyrics UI & provider picker | `categories/lyrics.md` | `lyrics/ui/KaraokeLyricsPanel.kt`, `LyricsSourcePickerDialog.kt`, `LyricsLoadingSkeleton.kt` |
| Download queue, HTTP/HLS/DASH fetchers, MKV muxing, tagger | `categories/download-and-torrent.md` | `download/DownloadQueueManager.kt`, `download/http/*`, `download/mux/MkvStreamMuxer.kt`, `download/tagging/AudioTagWriter.kt` |
| Online/link probing & Downloads tab / sheets / QuickDownload | `categories/download-and-torrent.md` | `download/probe/OnlineMediaProber.kt`, `download/ui/DownloadsTab.kt`, `DownloadingItemCards.kt`, `OnlineDownloadOptionsSheet.kt`, `ShareLinkQuickDownloadActivity.kt` |
| Torrent metadata, file picker & download-only engine | `categories/download-and-torrent.md` | `torrent/*`, `torrent/ui/TorrentFilePickerSheet.kt` |
| Media plugins (Vega JS & CloudStream `.cs3`) install/API | `categories/providers-and-cloudstream.md` | `providers/store/PluginInstallStore.kt`, `providers/ProviderApiRepository.kt`, `providers/ui/PluginRepositoryManager.kt` |
| Vega JS runtime host, crypto, cookies & Cloudflare WebView | `categories/providers-and-cloudstream.md` | `providers/runtime/*`, `providers/browser/*`, `app/src/main/assets/media/provider_js_runtime.js` |
| Provider home, detail page, stream race, download, manga | `categories/providers-and-cloudstream.md` | `providers/ui/ProviderHomePage.kt`, `providers/detail/MediaDetailPage.kt`, `MediaDetailModalSheets.kt`, `providers/playback/*`, `providers/download/*`, `providers/manga/*` |
| CloudStream `.cs3` runtime library & host extractors | `categories/providers-and-cloudstream.md` | `app/src/packed/cloudstream-lib.zip` (`com.lagradost.*`) |
| Network tab, paste-link resolver, recent streams | `categories/network-and-media-server.md` | `network/ui/NetworkTab.kt`, `network/stream/*` |
| DoH DNS (`ViauraDns`), shared OkHttp, AntiDPI bypass proxy | `categories/network-and-media-server.md` | `network/DohDnsResolver.kt`, `SharedOkHttpClient.kt`, `network/bypass/*` |
| SMB / SFTP / FTP remote network shares | `categories/network-and-media-server.md` | `network/shares/*` |
| Jellyfin / Emby / Plex media server client & browser | `categories/network-and-media-server.md` | `mediaserver/*` |
| Settings dashboard, search & tabs (About, Advanced, Folders, Subtitles, Gestures, Network) | `categories/settings.md` | `settings/dashboard/*`, `settings/about/*`, `settings/advanced/*`, `settings/folders/*`, `settings/subtitles/*` |
| AppViewModel, `UiState`, `PlayerSettings`, preferences, XML backup | `categories/settings.md` | `settings/state/*`, `settings/SettingsXmlBackupManager.kt` |
| UI localization (English, Hinglish, Hindi Devanagari) | `categories/settings.md` | `settings/i18n/*`, `app/src/main/assets/lang/lang_*.json` |
| Cloud AI providers, API key keystore & AI subtitle translation | `categories/settings.md` | `settings/ai/*`, `ai/*` |
| Liquid Glass modifiers, expressive shapes, sliders, switches, pull-to-refresh | `categories/glass-theme-ui.md` | `glass/*`, `glass/controls/*` |
| Colors, typography (`viaura.otf`), dynamic System tone, picker | `categories/glass-theme-ui.md` | `theme/*`, `theme/picker/*` |
| Shared Compose widgets & voice search bar | `categories/glass-theme-ui.md` | `widgets/*` (in `app/src/packed/widgets-src.zip`), `util/VoiceSearchButton.kt` |
| `viaura_*.xml` vector icons | `categories/glass-theme-ui.md` | `app/src/packed/viaura-icons.zip` |
| yt-dlp runtime installer, persistent worker & native bridge | `categories/ytdlp-and-background.md` | `ytdlp/*`, `app/src/main/cpp/*`, `app/src/ytdlp/assets/ytdl/*` |
| Animated canvas backdrops | `categories/ytdlp-and-background.md` | `background/*` |
| CI build, APK signing & release summary asset | `05-build-ci-and-zips.md` | `.github/workflows/build-apk.yml`, `app/build.gradle.kts`, `settings.gradle.kts` |
