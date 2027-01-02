# Refactor Log

Tracks every file move, split, zip reorganization, and doc migration in `Viaura`.

## Step 1 — Migrate `brain.md` → `brain/`, add `AGENTS.md` and static verification tools (`2026-12-13`)
- **Reason**: Replace single monolithic `brain.md` (which had 3x duplicated header/rules and stale tables) with modular `brain/` docs, 15 domain category guides, auto-generated symbol index, zip contents catalog, and pure-Python structural/size checks.
- **Changes**:
  - Captured baseline `brain/tools/snapshot-before.json` before any code/doc edits.
  - Added `AGENTS.md` (root).
  - Created `brain/README.md`, `00-rules.md`, `01-project-overview.md`, `02-task-to-file-finder.md`, `03-folder-map.md`, `04-symbol-index.md` (generated), `05-build-ci-and-zips.md`, `06-hazards.md`, `07-zip-contents.md`, `categories/*.md` (15 files), `changelog/CHANGELOG.md`, `changelog/REFACTOR_LOG.md`, and `brain/tools/{kotlin_scanner.py,gen_symbol_index.py,check_structure.py,check_file_sizes.py,allowed_new_symbols.json}`.
  - Deleted root `brain.md` and added `brain.md` to `.github/legacy-paths.txt` (R11).
- **Code behaviour changes**: Zero (no `.kt` source files modified).

## Step 2a — Split `player/panels/PlayerMoreMenuPanel.kt` (`2026-12-13`)
- **Reason**: Break 5,683-line monolith into cohesive single-responsibility panel files (200–752 lines) without changing behaviour or packages.
- **Old path**: `app/src/main/java/com/example/player/panels/PlayerMoreMenuPanel.kt` (added to `.github/legacy-paths.txt`).
- **New paths** (all keep `package com.example.ui.components`):
  - `player/panels/menu/PlayerMoreMenuOverflowPanel.kt` (`MoreMenuSelectionPanel`, `MenuActionItem` [internal])
  - `player/panels/menu/PlayerSpeedAndAbLoopPanels.kt` (`SpeedSelectionPanel`, `AbLoopSelectionPanel`)
  - `player/panels/menu/PlayerVideoZoomPanel.kt` (`VideoZoomSelectionPanel`, `VideoZoomExtendedSliderRow`)
  - `player/panels/menu/PlayerVideoOutputSettingsPanel.kt` (`VideoSettingSelectionPanel`, `VideoOutputOptionsSection`)
  - `player/panels/menu/PlayerManualVideoAdjustPanel.kt` (`ManualVideoAdjustmentPanel`, `ManualAdjustmentSliderItem`)
  - `player/panels/menu/PlayerVideoEqualizerSliders.kt` (`VideoEqSelectionPanel`, `VerticalEqChunkySlider`, `HorizontalBoostChunkySlider`, `ChunkyEqBandColumn` [internal], `presetChipShape` [internal])
  - `player/panels/menu/PlayerAudioEqualizerPanel.kt` (`AudioEqualizerPanel`)
  - `player/panels/menu/PlayerPlaylistSelectionPanel.kt` (`PlaylistSelectionPanel`)
  - `player/panels/menu/PlayerPlaylistGridCard.kt` (`PlaylistEpisodeGridCard` [internal])
  - `player/panels/menu/PlayerPlaylistEpisodeRow.kt` (`PlaylistEpisodeRow` [internal], `episodeRowThumbCache`)
  - `player/panels/menu/PlayerSeekbarStylePreview.kt` (`SeekbarPreviewTrack`, `SeekbarStyleSelectionCard`)
  - `player/panels/menu/PlayerLayoutSelectionPanel.kt` (`PlayerLayoutSelectionPanel`)
  - `player/panels/menu/PlayerStreamAndQualityPanels.kt` (`PluginStreamPanel`, `VideoQualitySelectionPanel`, models)
  - `player/panels/shared/PlayerTrackAndChapterItems.kt` (`trackMetadataTags`, `SwipeableTrackItem`, `SelectableTrackItem`, `SelectableChapterItem`)
  - `player/panels/shared/PlayerPanelChipAndLabelHelpers.kt` (`GlassPresetChip`, `GlassStepperSliderRow`, language/codec/title formatters)
- **Code behaviour changes**: Zero (5 cross-file private helpers promoted to `internal`).

## Step 2b — Split `library/home/HomeLibraryScreen.kt` (`2026-12-13`)
- **Reason**: Extract `HomeScreen()` state (~185 variables) into `HomeScreenState`, side effects into `HomeScreenEffects`, derived lists into `HomeLibraryDerivedLists`, UI sections into `library/home/sections/*`, and existing cards/dialogs/bars into `library/home/{cards,dialogs}/*` while preserving `HomeScreen()`'s exact public signature and `remember`/`rememberSaveable` behavior.
- **Files**:
  - Slimmed `library/home/HomeLibraryScreen.kt` (6,937 → 244 lines; `HomeScreen()` only public entry point here).
  - `library/home/state/`: `HomeScreenState.kt`, `HomeScreenStateFactory.kt`, `HomeScreenFolderActions.kt`, `HomeScreenEffects.kt`, `HomeLibraryDerivedLists.kt`.
  - `library/home/sections/`: `HomeHeaderAndSearchBar.kt`, `HomeTabContentHost.kt`, `HomeRootFolderView.kt`, `HomeFolderDetailView.kt`, `HomeFloatingActionButtons.kt`, `HomeSelectionActionBarHost.kt`, `HomeSortAndViewDialogHost.kt`, `HomeInfoAndSettingsOverlays.kt`, `HomeFileMutationDialogsHost.kt`.
  - `library/home/cards/`: `HomeFolderListCards.kt`, `HomeFolderGridAndTreeRows.kt`.
  - `library/home/dialogs/`: `HomeSelectionBars.kt`, `HomeFolderAndPlaylistDialogs.kt`, `HomeSlashPlaylistFinder.kt`, `HomeFolderInfoSheets.kt`.
- **Code behaviour changes**: Zero (`remember`/`rememberSaveable` keys, defaults, and existing public shared symbols preserved).


## Step 2c — Split `player/screen/VideoPlayerScreenHost.kt` (`2026-12-13`)
- **Reason**: Break 6,116-line player screen host (~177 state variables, stream resolution, track memory, lifecycle/playback effects, overlay host, pinned portrait sections) into focused single-responsibility files (164–878 lines each) while preserving `VideoPlayerScreen()`'s exact public signature, `getPlayableFilePath()` (`package com.example.ui.screens`), and `remember` key order.
- **Files**:
  - Slimmed `player/screen/VideoPlayerScreenHost.kt` (6,116 → 230 lines; `VideoPlayerScreen` + `VideoPlayerScreenImpl` orchestrator).
  - `player/screen/VideoPlayerPathResolver.kt` (`getPlayableFilePath`, `AmbienceGlassSync`, `formatPlaybackTime`, `trackVideoGlassBounds`, `persistSubtitleChoiceInBackground`).
  - `player/screen/state/`: `VideoPlayerScreenState.kt`, `VideoPlayerStateFactory.kt` (`rememberVideoPlayerScreenState`).
  - `player/screen/pinned/`: `ChannelModeLayer.kt`, `ChannelPlayerSection.kt`, `ProviderPlayerSection.kt`.
  - `player/screen/streams/`: `VideoPlayerOnlineAndPluginStreams.kt`.
  - `player/screen/tracks/`: `VideoPlayerTrackAndSubtitleMemory.kt`.
  - `player/screen/playback/`: `VideoPlayerEpisodeAndExitActions.kt`.
  - `player/screen/effects/`: `VideoPlayerLifecycleEffects.kt`, `VideoPlayerPlaybackEffects.kt`.
  - `player/screen/sections/`: `VideoPlayerSurfaceLayer.kt`, `VideoPlayerStatusOverlays.kt`, `VideoPlayerOverlayHost.kt`, `VideoPlayerOverlayTrackCallbacks.kt`.
- **Code behaviour changes**: Zero (`remember` keys, defaults, and public API preserved).

## Step 2d — Split `player/xe/XeEngineController.kt` (`2026-12-13`)
- **Reason**: Decompose 6,903-line `XePlayerController` into cohesive responsibility files (`internal` extension functions on `XePlayerController`) while keeping `class XePlayerController`, `package com.example.player`, all locks (`releaseGuard`, `this@XePlayerController`, `smartLock`, `advancedAssNativeLock`, `advancedAssMutex`), `@Volatile` flags, `StateFlow`s, and every public/protected method signature identical.
- **Files**:
  - Slimmed `player/xe/XeEngineController.kt` (6,903 → 881 lines; facade fields, flows, locks, `init`, `withXeLock`, `SubtitlePropGuard`, thin delegators).
  - `player/xe/audio/XeAudioFiltersAndEqualizer.kt`
  - `player/xe/lifecycle/XeLifecycleAndHandOver.kt`
  - `player/xe/output/XeVideoOutputAndFrameRate.kt`
  - `player/xe/playback/XePlaybackAndPolling.kt`
  - `player/xe/smart/XeSmartAutoPlayback.kt`
  - `player/xe/streaming/XeStreamOptionsAndProfiles.kt`
  - `player/xe/subtitles/XeAdvancedAssSync.kt`
  - `player/xe/subtitles/XeExternalTrackAndTranslation.kt`
  - `player/xe/subtitles/XeRawSubtitleSync.kt`
  - `player/xe/subtitles/XeSubtitleAppearanceControl.kt`
  - `player/xe/tracks/XeTrackDiscoveryAndSwitching.kt`
  - `player/xe/video/XeVideoFiltersAndShaders.kt`
- **Code behaviour changes**: Zero (`private` controller members accessed across extensions promoted to `internal`; `withXeLock` changed from `private inline fun` to `internal fun` with identical monitor semantics; `this@XePlayerController` becomes `this` in extensions).

## Step 2e Batch A — `VideoPlayerControlsOverlay.kt`, `SubtitleSettingsTab.kt`, `SettingsDashboardSheet.kt`, `FoldersSettingsTab.kt` (Remaining >1000L UI Overlays & Settings)
- **Date**: 2026-12-13
- **Sources split** (same filenames kept, all reduced < 1000 lines; zero packages/public signatures changed):
  - `player/overlay/VideoPlayerControlsOverlay.kt` (5,167 → 517 lines) → extracted `VideoPlayerOverlayModels.kt` (449L), `VideoPlayerOverlayStateFactory.kt` (489L), `PlayerOverlayTouchGestureSurface.kt` (603L), `PlayerOverlayFeedbackHuds.kt` (560L), `PlayerOverlayDynamicControlItem.kt` (401L), `PlayerOverlayControlsHud.kt` (836L), `PlayerOverlayPanelsHost.kt` (408L), `PlayerOverlayButtonsAndFormatting.kt` (538L), `PlayerOverlayHudPills.kt` (387L), `PlayerScrubberMarkersAndChapterPill.kt` (421L), `PlayerScrubberBar.kt` (615L).
  - `settings/subtitles/SubtitleSettingsTab.kt` (4,593 → 313 lines) → extracted `subtitles/SubtitlePreferredLanguageSection.kt` (707L), `subtitles/SubtitleLoadedFontsSection.kt` (423L), `subtitles/PlayerGestureSettingsPanel.kt` (593L), `subtitles/PlayerGeneralSettingsPanel.kt` (552L), `subtitles/PlayerSettingsRowComponents.kt` (762L), `subtitles/NetworkSettingsPanel.kt` (391L), `dashboard/SettingsSearchOverlay.kt` (865L), `dashboard/SettingsSheetChromeWidgets.kt` (321L).
  - `settings/dashboard/SettingsDashboardSheet.kt` (3,870 → 834 lines) → extracted `dashboard/SettingsSheetHostState.kt` (279L), `dashboard/SettingsAppearanceThemeTab.kt` (677L), `dashboard/SettingsAppearanceEffectsTab.kt` (527L), `dashboard/SettingsLiquidGlassAndDecoderTabs.kt` (548L), `dashboard/SettingsAudioTabContent.kt` (869L), `dashboard/SettingsPlayerAndSubtitleCallerTabs.kt` (634L).
  - `settings/folders/FoldersSettingsTab.kt` (1,753 → 631 lines) → extracted `folders/FoldersSettingsState.kt` (349L), `folders/FoldersSettingsVideoAndAudioSections.kt` (313L), `folders/FoldersSettingsBlockAndVaultSections.kt` (662L).
- **Code behaviour changes**: Zero (`remember`/`rememberSaveable` keys and default values preserved via dedicated state factories; helper composables and section components promoted to `internal`).

## Step 2e Batch B — `AudioMusicTab.kt`, `AudioQueuePlaybackCore.kt`, `AudioPlayerFullScreen.kt` (Audio Engine & UI)
- **Date**: 2026-12-13
- **Sources split** (same filenames kept, all reduced < 1000 lines; zero packages/public signatures changed):
  - `audio/library/AudioMusicTab.kt` (1,100 → 824 lines) → extracted `audio/library/AudioMusicTabFolderAndTrackViews.kt` (406L).
  - `audio/AudioQueuePlaybackCore.kt` (2,804 → 810 lines) → extracted `audio/queue/AudioLyricsAndMetadataCoordinator.kt` (412L), `audio/queue/AudioQueueOperationsAndPlayLauncher.kt` (318L), `audio/queue/AudioStandbyAndStreamPreloader.kt` (724L), `audio/queue/AudioEffectsFocusAndFader.kt` (676L).
  - `audio/ui/AudioPlayerFullScreen.kt` (3,630 → 440 lines) → extracted `audio/ui/AudioPlayerScreenState.kt` (618L), `audio/ui/AudioPlayerTopAndCenterSections.kt` (630L), `audio/ui/AudioPlayerInfoSection.kt` (489L), `audio/ui/AudioPlayerControlsSection.kt` (420L), `audio/ui/AudioPlayerQueueSheet.kt` (624L), `audio/ui/AudioPlayerLyricsAndInfoSheets.kt` (512L), `audio/ui/AudioPlayerControlsAndToolSheets.kt` (427L).
- **Code behaviour changes**: Zero (same `AudioPlaybackManager` singleton state/locks/flows and `remember` / `DisposableEffect` composition tree via `AudioPlayerScreenState`).

## Step 2e Batch C — `SortAndViewOptionsPopup.kt`, `MediaFileMetadataExtractor.kt`, `MediaInformationPage.kt`, `MediaOverviewCard.kt`, `RecentlyPlayedTab.kt`, `MkvEbmlEngine.kt`, `CustomPlaylistsTab.kt` (Library / Info / MKV / History / Playlists)
- **Date**: 2026-12-13
- **Sources split** (same filenames kept, all reduced < 1000 lines; zero packages/public signatures changed):
  - `library/sort/SortAndViewOptionsPopup.kt` (1,080 → 470 lines) → extracted `library/sort/SortAndViewFieldChipsSection.kt` (636L).
  - `library/metadata/MediaFileMetadataExtractor.kt` (1,188 → 584 lines) → extracted `library/metadata/MediaContainerHeaderParsers.kt` (615L).
  - `library/info/MediaInformationPage.kt` (1,202 → 786 lines) → extracted `library/info/MediaExtractorInfoBuilder.kt` (417L).
  - `library/info/MediaOverviewCard.kt` (1,702 → 838 lines) → extracted `library/info/MediaInfoCardsAndActions.kt` (854L).
  - `library/history/RecentlyPlayedTab.kt` (1,593 → 889 lines) → extracted `library/history/RecentlyPlayedCardsAndFormatters.kt` (756L).
  - `library/mkv/MkvEbmlEngine.kt` (2,963 → 553 lines) → extracted `library/mkv/MkvSubtitleAndMuxCoordinator.kt` (636L), `library/mkv/MkvEbmlStreamReader.kt` (853L), `library/mkv/MkvEbmlReaderBlockAndTrackParser.kt` (710L), `library/mkv/MkvEbmlStreamWriter.kt` (330L).
  - `library/playlists/CustomPlaylistsTab.kt` (2,578 → 90 lines) → extracted `library/playlists/CustomPlaylistsTabState.kt` (814L), `library/playlists/CustomPlaylistDetailView.kt` (600L), `library/playlists/CustomPlaylistGridRootView.kt` (402L), `library/playlists/CustomPlaylistActionBarsAndDialogs.kt` (770L), `library/playlists/CustomPlaylistCard.kt` (286L).
- **Code behaviour changes**: Zero (same `remember`/`LaunchedEffect`/`BackHandler` lifecycle via `CustomPlaylistsTabState`, same `MkvManagerEngine`/`EbmlStreamReader` public signatures, `private` cross-file helpers promoted to `internal` without name collisions).

## Step 2e Batch D1 — Subtitles (`OnlineSubtitleSearch.kt`, `SubtitleFontResolver.kt`, `SubtitleSelectionPanel.kt`) & Online (`OnlineVideoHomePanel.kt`, `MusicRecommendationBlender.kt`, `YouTubeMusicSearchService.kt`, `ChannelDetailPage.kt`, `OnlineMusicHomePanel.kt`)
- **Date**: 2026-12-13
- **Sources split** (same filenames kept, all reduced < 1000 lines; zero packages/public signatures changed):
  - `subtitles/online/OnlineSubtitleSearch.kt` (1,479 → 745 lines) → extracted `subtitles/online/OnlineSubtitleSearchUiAndState.kt` (748L).
  - `subtitles/fonts/SubtitleFontResolver.kt` (2,340 → 938 lines) → extracted `subtitles/fonts/SubtitleSystemFallbackFonts.kt` (647L), `subtitles/fonts/SubtitleAssFallbackRewriter.kt` (445L), `subtitles/fonts/SubtitleEmbeddedAndTtfFontExtractor.kt` (378L).
  - `subtitles/panels/SubtitleSelectionPanel.kt` (1,504 → 860 lines) → extracted `subtitles/panels/SubtitleLocalAndOnlineSearchSection.kt` (579L).
  - `online/ui/OnlineVideoHomePanel.kt` (1,305 → 955 lines) → extracted `online/ui/OnlineVideoHomeCardsAndSkeletons.kt` (391L).
  - `online/recommend/MusicRecommendationBlender.kt` (1,440 → 732 lines) → extracted `online/recommend/MusicRecommendationEngineAndSources.kt` (722L).
  - `online/music/YouTubeMusicSearchService.kt` (1,665 → 954 lines) → extracted `online/music/YouTubeMusicChannelAndPlaylistClient.kt` (782L).
  - `online/ui/ChannelDetailPage.kt` (1,542 → 968 lines) → extracted `online/ui/ChannelProfileAndTabWidgets.kt` (671L), keeping `private fun PlaylistCard` local in `ChannelDetailPage.kt` so it never collides with public `PlaylistCard` in `com.example.ui.screens`.
  - `online/ui/OnlineMusicHomePanel.kt` (2,133 → 731 lines) → extracted `online/ui/OnlineMusicBrowseAndSearchContent.kt` (457L), `online/ui/OnlineMusicHomeStateAndBuilder.kt` (507L), `online/ui/OnlineMusicHomeComponents.kt` (628L).
- **Code behaviour changes**: Zero.

## Step 2e Batch D2 — `MediaServerApiClient.kt`, `DownloadsTab.kt`, `GroupedGlassList.kt`, `MediaDetailPage.kt`, `AppEntryActivity.kt` (Final >1000L Splits)
- **Date**: 2026-12-13
- **Sources split** (same filenames kept, all reduced < 1000 lines; zero packages/public signatures changed):
  - `mediaserver/MediaServerApiClient.kt` (1,008 → 969 lines) → extracted `mediaserver/MediaServerSyncBridge.kt` (49L).
  - `download/ui/DownloadsTab.kt` (1,311 → 818 lines) → extracted `download/ui/DownloadingItemCards.kt` (536L).
  - `glass/GroupedGlassList.kt` (1,157 → 753 lines) → extracted `glass/ExpressiveGlassShapes.kt` (425L).
  - `providers/detail/MediaDetailPage.kt` (1,102 → 910 lines) → extracted `providers/detail/MediaDetailModalSheets.kt` (308L).
  - `app/AppEntryActivity.kt` (1,193 → 782 lines) → extracted `app/MainActivityIntentAndShareHandler.kt` (424L); `MainActivity` class name/package/AndroidManifest contract preserved unchanged.
- **Code behaviour changes**: Zero. All `.kt` files outside `cloudstream-lib.zip` are now `<= 1000` lines.

## Part 3 — Consolidate Existing Zips into `app/src/packed/` & Sync Build/CI Paths
- **Date**: 2026-12-13
- **Archives moved (`git mv`)**:
  - `app/src/cloudstream-lib.zip` → `app/src/packed/cloudstream-lib.zip` (163 entries)
  - `app/src/lyrics-providers-src.zip` → `app/src/packed/lyrics-providers-src.zip` (23 entries)
  - `app/src/widgets-src.zip` → `app/src/packed/widgets-src.zip` (16 entries)
  - `app/src/unit-tests-src.zip` → `app/src/packed/unit-tests-src.zip` (12 entries)
  - `app/src/viaura-icons.zip` → `app/src/packed/viaura-icons.zip` (165 entries)
- **Supporting updates**:
  - Updated `settings.gradle.kts`, `.github/workflows/build-apk.yml` (unpack steps + release-notes changelog path `brain/changelog/CHANGELOG.md`), `.gitignore`, `.github/legacy-paths.txt`, and `brain/*.md` references.
  - Verified byte-for-byte unpack layout parity into temporary directory before/after move.
- **Code behaviour changes**: Zero. Inner zip layouts remain identical (relative to `app/src/`).

## CI Build Verification & Split Fixes (on `durrgesh-xe/Viaura`)
- **Date**: 2026-12-14
- **Staging build fixes (preserving zero behaviour change)**:
  - Fixed missing Compose runtime `getValue`/`setValue`, `@Composable`/`@OptIn`, `CoroutineScope`, `Context`, `Locale`, `File`, `OkRequest`, `MaterialText`, and `MkvManagerEngine` nested-class imports across split files.
  - Closed unclosed KDoc blocks in `MkvEbmlReaderBlockAndTrackParser.kt` and `SubtitleEmbeddedAndTtfFontExtractor.kt`; removed dangling annotations/braces at split boundaries (`DownloadsTab.kt`, `OnlineMusicHomeStateAndBuilder.kt`, `PlayerGeneralSettingsPanel.kt`, `PlayerGestureSettingsPanel.kt`, `SettingsSearchOverlay.kt`, `SubtitleSettingsTab.kt`, `SubtitleLoadedFontsSection.kt`, `SubtitleFontResolver.kt`, `ChannelDetailPage.kt`, `PlayerSettingsRowComponents.kt`, `PlayerScrubberMarkersAndChapterPill.kt`).
  - Promoted split-accessed internals (`XePlayerController.onlineStreamMode` / `isResumeSeekVerified` `internal set`, `GroupTitleAcronyms`, `omThumbCache`) and restored exact `MkvManagerEngine` / `OnlineMusicService` / `AudioPlaybackManager` delegator signatures.
  - Resolved Kotlin delegated-property smart casts and state-holder field references in `VideoPlayerOverlay*`, `FoldersSettings*`, `CustomPlaylist*`, `AudioPlayerScreenState`, and `SettingsPlayerAndSubtitleCallerTabs`.
- **GitHub Actions Build APK**: Run `49177480759` on `durrgesh-xe/Viaura` (`main`, commit `8a63b13`) succeeded in `10m50s`, producing all 5 release APKs (`arm64-v8a`, `Universal`, `armeabi-v7a`, `x86`, `x86_64`).

## AI call, screen share and on-screen agent download
- New: agent/ViauraAgentVoiceCommands.kt, ViauraAgentCommandRunner.kt, ViauraAgentDownloadDirector.kt, ui/ViauraAgentCallButtons.kt, online/ui/OnlineVideoAgentDownload.kt
- New icons in viaura-icons.zip: viaura_call_end.xml, viaura_screen_share.xml

## Subtitle generation repair (TinyASR)
- New `subtitles/generate/SubtitleSpeechEvidence.kt` and `SubtitleTextRules.kt`, carved out of `TinyAsrSrtBuilder.kt` to stay under the size cap. The original file remains, so `.github/legacy-paths.txt` is unchanged.
- Behaviour: acoustic pause segmentation, stretched-word timing trim, shorter missed-speech windows, stricter recovery de-duplication, spaced Korean, Chinese sentence ends.
