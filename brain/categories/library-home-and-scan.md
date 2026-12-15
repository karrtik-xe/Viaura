# Category: Library Home, Scanning, Cards, Metadata, Info & MKV

## 1. Purpose & Folders Covered
Powers the main Videos home library screen, folder/file scanning, list/grid cards, thumbnail caching/prefetching, sort/view options, bulk/inline rename, file move/copy/delete, storage cleaner, Media Information screens, and EBML MKV track/chapter editing.
Folders: `library/` root, `library/cards/`, `library/cleaner/`, `library/files/`, `library/folders/`, `library/home/`, `library/home/cards/`, `library/home/dialogs/`, `library/home/sections/`, `library/home/state/`, `library/info/`, `library/metadata/`, `library/mkv/`, `library/rename/`, `library/scan/`, `library/sort/`, `library/thumbnails/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `library/EpisodeNumberParser.kt` | Parses season/episode numbers and show titles from filenames | `ParsedEpisode`, `EpisodeNameParser` | 152 |
| `library/LastPlayedSmoothGlide.kt` | Smooth scroll reveal helpers for last-played item | `LAST_PLAYED_REST_GAP`, `smoothRevealLastPlayed` | 162 |
| `library/NaturalSortComparator.kt` | Human-natural numeric string sorting comparator | `NaturalOrderComparator` | 118 |
| `library/StorageVolumeRoots.kt` | Enumerates accessible internal & removable storage volumes | `accessibleStorageRoots`, `isOnUnavailableRemovableVolume` | 94 |
| `library/StubPlaceholderVideoDetector.kt` | Detects packaged placeholder stub MP4 videos | `PackagedStubVideoDetector` | 73 |
| `library/VideoFileOperations.kt` | Copy, move, delete, rename, and FileProvider share operations | `VideoFileManager` | 649 |
| `library/VideoLibraryDiskCache.kt` | Disk cache for scanned video metadata | `CachedVideoMeta`, `VideoLibraryCache` | 542 |
| `library/cards/CardStyleSettings.kt` | Remove-Card-UI styling, selection badges, surface helpers | `CardStyleSettings`, `cardSurface`, `SelectionCheckBadge` | 140 |
| `library/cards/ThumbnailPlayedProgress.kt` | Linear playback progress bar overlay on thumbnails | `ThumbnailPlayedProgress` | 39 |
| `library/cards/VideoGridItemCard.kt` | Grid layout card for local video items | `VideoItemGridCard` | 356 |
| `library/cards/VideoListItemCard.kt` | List layout card for local video items | `VideoItemCard`, `formatDuration`, `resolveSubtitleBadgeText` | 493 |
| `library/cleaner/StorageCleanerEngine.kt` | Scans for duplicate/large/junk videos | `CleanerMediaFile`, `DuplicateGroup`, `StorageCleanerEngine` | 217 |
| `library/cleaner/StorageCleanerSheet.kt` | Storage cleaner UI modal sheet | `StorageCleanerSheet` | 386 |
| `library/files/DirectoryPickerSheet.kt` | Floating directory browser for move/copy targets | `DirectoryPickerAction`, `FloatingDirectoryPickerSheet` | 795 |
| `library/files/MoveCopyProgressBar.kt` | Bottom progress overlay during file move/copy | `BottomMoveCopyProgressBar` | 214 |
| `library/folders/FolderBlockList.kt` | Persists user-hidden/blocked folder paths | `FolderBlockListManager` | 66 |
| `library/folders/FolderCreationTime.kt` | Reads folder timestamps for sorting | `FolderDateUtils` | 69 |
| `library/folders/FolderGlyphIcon.kt` | Selects and renders custom folder glyph artwork | `FolderIconKind`, `FolderGlyphType`, `ModernFolderIcon` | 185 |
| `library/home/HomeFolderTreeHelpers.kt` | `LIST_TOP_GAP` (12dp) and recursive folder tree pruning/lookup | `LIST_TOP_GAP`, `pruneDeletedFromFolder`, `findFolderInTree` | 312 |
| `library/home/HomeLibraryScreen.kt` | Thin `HomeScreen()` entry point coordinating state, effects, tabs, overlays | `HomeScreen` | 244 |
| `library/home/cards/HomeFolderGridAndTreeRows.kt` | Tree subfolder/video rows and grid view folder card | `TreeSubFolderRow`, `TreeVideoRow`, `VideoFolderGridCard` | 426 |
| `library/home/cards/HomeFolderListCards.kt` | Standard and tree folder list cards | `VideoFolderCard`, `TreeFolderCard` | 542 |
| `library/home/dialogs/HomeFolderAndPlaylistDialogs.kt` | Create folder, last-watched resume, rename, and delete confirm dialogs | `CreateFolderDialog`, `LastWatchedResumeDialog`, `RenameDialog`, `DeleteConfirmDialog` | 566 |
| `library/home/dialogs/HomeFolderInfoSheets.kt` | Liquid glass folder information sheets for video and audio folders | `FolderInformationSheet`, `AudioFolderInformationSheet` | 474 |
| `library/home/dialogs/HomeSelectionBars.kt` | Top selection bar, bottom action bar, and delete confirmation bar | `SelectionTopBar`, `BottomSelectionBar`, `BottomDeleteConfirmationBar` | 325 |
| `library/home/dialogs/HomeSlashPlaylistFinder.kt` | Slash (`/`) finder UI for playlists, folders, and unlocked vault folders | `SlashPlaylistFinderContent` | 455 |
| `library/home/sections/HomeFileMutationDialogsHost.kt` | Settings dashboard gate, rename, bulk rename, move/copy, playlist dialogs | `HomeFileMutationDialogsHost` | 366 |
| `library/home/sections/HomeFloatingActionButtons.kt` | Home/Music/Playlist Resume & Create Playlist FABs + mini player hosts | `HomeFloatingActionButtonsAndMiniPlayers` | 359 |
| `library/home/sections/HomeFolderDetailView.kt` | Inside-folder subfolders and videos grid/list content | `HomeFolderDetailView` | 361 |
| `library/home/sections/HomeHeaderAndSearchBar.kt` | Top `HeaderBar` / `SelectionTopBar` and animated expandable search bar | `HomeHeaderAndSearchBar` | 411 |
| `library/home/sections/HomeInfoAndSettingsOverlays.kt` | Media info overlays, folder info sheets, permission/create/resume dialogs | `HomeInfoAndSettingsOverlays` | 151 |
| `library/home/sections/HomeRootFolderView.kt` | Root Home view (Vitube, slash search, Tree, Library, Folder list/grid) | `HomeRootFolderView` | 542 |
| `library/home/sections/HomeSelectionActionBarHost.kt` | Animated bottom selection bar, delete execution, move/copy progress | `HomeSelectionActionBarHost` | 232 |
| `library/home/sections/HomeSortAndViewDialogHost.kt` | Sort & View popup host routing changes across tabs and online folders | `HomeSortAndViewDialogHost` | 226 |
| `library/home/sections/HomeTabContentHost.kt` | Bottom-tab content router (`MUSIC`, `RECENTS`, `NETWORK`, `PLAYLISTS`, `HOME`) | `HomeTabContentHost` | 319 |
| `library/home/state/HomeLibraryDerivedLists.kt` | Remembered sorted/filtered folders, videos, prefetch list, slash matches | `HomeLibraryDerivedLists`, `rememberHomeLibraryDerivedLists` | 334 |
| `library/home/state/HomeScreenEffects.kt` | Back handlers, MediaStore/USB observers, metadata enrichment, auto-scroll | `HomeScreenEffects` | 484 |
| `library/home/state/HomeScreenFolderActions.kt` | Folder rescan and inline rename extensions on `HomeScreenState` | `reloadFolders`, `handleFolderRename`, `handleVideoRename` | 187 |
| `library/home/state/HomeScreenState.kt` | Home screen state holder class and derived tab/sort/selection properties | `HomeScreenState` | 590 |
| `library/home/state/HomeScreenStateFactory.kt` | `rememberHomeScreenState` factory and `HomeVisualPalette` helper | `rememberHomeScreenState`, `HomeVisualPalette` | 486 |
| `library/info/AudioInfoPanels.kt` | Audio overview card and embedded Lyrics tab for Media Info | `AudioOverviewCard`, `InfoPillAction`, `buildAudioQualityBadges` | 438 |
| `library/info/MediaExtractorInfoBuilder.kt` | Android `MediaExtractor` fallback builder & track byte-size scanner | `infoSectionIcon`, `buildMediaInfoFromExtractor`, `scanExtractorTrackSizes` | 417 |
| `library/info/MediaInfoCardsAndActions.kt` | Video/audio/subtitle track, chapter, attachment & generic `InfoCard` widgets | `TrackCard`, `SubtitleTrackCard`, `ChapterInfoCard`, `AttachmentCard`, `InfoCard` | 854 |
| `library/info/MediaInfoExtras.kt` | Extracts sharp full-res video frames and audio cover/tags/lyrics | `loadSharpInfoFrame`, `pickAttachedCover` | 285 |
| `library/info/MediaInfoModels.kt` | Sections, metadata bundle, and online audio/video info loaders | `MediaInfoSection`, `MediaInfoData`, `loadOnlineAudioBundle` | 388 |
| `library/info/MediaInfoSectionsContent.kt` | Tabbed page content for Media Information screen | `MediaInfoContent` | 523 |
| `library/info/MediaInformationPage.kt` | Media Information host screen & horizontal swipe pager | `MediaInformationScreen` | 786 |
| `library/info/MediaOverviewCard.kt` | Video overview card, online stream rows & track/chapter export text builders | `OverviewCard`, `OnlineStreamLinkRow`, `getUniqueDestinationFile`, `buildInformationText` | 838 |
| `library/info/MediaQualityBadges.kt` | HDR, codec, bit depth, resolution, and channel layout badge rows | `QualityBadge`, `channelLayoutLabel` | 529 |
| `library/metadata/ExtractedMediaMetadataModel.kt` | Extracted video dimensions, FPS, codecs, HDR metadata model | `ExtractedMediaMetadata` | 38 |
| `library/metadata/MediaContainerHeaderParsers.kt` | EBML (Matroska/WebM) & ISO-BMFF (MP4/MOV) container header parsers | `MediaMetadataExtractor.parseMkvContainer`, `MediaMetadataExtractor.parseMp4Container` | 615 |
| `library/metadata/MediaFileMetadataExtractor.kt` | Extracts video/audio/subtitle track details via `MediaExtractor` & retriever | `MediaMetadataExtractor` | 584 |
| `library/mkv/MkvContainerModels.kt` | MKV track, chapter, attachment, and container metadata models | `MkvTrackType`, `MkvTrackInfo`, `MkvChapterInfo`, `MkvAttachmentInfo` | 338 |
| `library/mkv/MkvEbmlEngine.kt` | Core MKV EBML demuxer, codec private parsers & metadata enrichment engine | `MkvManagerEngine` | 553 |
| `library/mkv/MkvEbmlReaderBlockAndTrackParser.kt` | EBML track-entry parsing, encoder tags, subtitle cues & cluster byte scanner | `EbmlStreamReader.parseTrackEntry`, `EbmlStreamReader.extractBlocksForTrackImpl`, `EbmlStreamReader.scanSegmentForTrackBytes` | 710 |
| `library/mkv/MkvEbmlStreamReader.kt` | Streaming EBML Matroska reader core (header, segment, cluster streaming & primitives) | `EbmlStreamReader` | 853 |
| `library/mkv/MkvEbmlStreamWriter.kt` | Streaming EBML Matroska writer (Segment, SeekHead, Tracks, Cues & Clusters) | `EbmlStreamWriter` | 330 |
| `library/mkv/MkvEncoderSeiParser.kt` | Parses x264/x265/encoder SEI strings from bitstreams | `MkvEncoderSeiParser` | 114 |
| `library/mkv/MkvSubtitleAndMuxCoordinator.kt` | MKV subtitle cue extraction, SRT/VTT/ASS formatting & EBML remux coordinator | `MkvManagerEngine.extractSubtitleTrackToStringImpl`, `MkvManagerEngine.remuxMkvImpl` | 636 |
| `library/mkv/SeekableByteReaders.kt` | Minimal random-access reader for MKV/MP4 parsing | `SeekableReader`, `FileSeekableReader` | 79 |
| `library/rename/BulkRenameComputation.kt` | Computes bulk rename previews, case formatting, numbering | `BulkRenameEngine` | 155 |
| `library/rename/BulkRenameEditorBody.kt` | Bulk rename rules editor UI | `BulkRenameBody` | 756 |
| `library/rename/BulkRenameModels.kt` | Bulk rename mode, config, and preview models | `BulkRenameMode`, `BulkCaseFormat`, `BulkRenameConfig` | 51 |
| `library/rename/BulkRenameSheetHost.kt` | Bulk rename bottom sheet host | `BulkRenameSheet` | 295 |
| `library/rename/InlineRenameTextField.kt` | Inline single-item rename field | `InlineRenameField` | 155 |
| `library/scan/MediaSizeAndDurationFormat.kt` | Shared `formatDuration` and `formatFileSize` formatters | `formatDuration`, `formatFileSize` | 49 |
| `library/scan/VideoFolderScanEngine.kt` | MediaStore + filesystem scanner building `VideoFolder` tree | `VideoFolderScanner` | 540 |
| `library/scan/VideoLibraryModels.kt` | Core `VideoItem` and `VideoFolder` data classes | `VideoItem`, `VideoFolder` | 160 |
| `library/sort/SortAndViewFieldChipsSection.kt` | Expandable card-fields chip grid section for Sort & View popup | `SortAndViewFieldsChipsSection` | 636 |
| `library/sort/SortAndViewModels.kt` | Sort field/direction, view/layout modes, visible field flags | `SortField`, `SortDirection`, `ViewMode`, `LayoutMode` | 124 |
| `library/sort/SortAndViewOptionsPopup.kt` | Sort & View glass popup dialog coordinator (Sort, View Mode, Layout) | `SortAndViewOptionsPopup` | 470 |
| `library/sort/SortAndViewPillControls.kt` | Pill toggles for sort type, direction, view, and layout | `SortTypeCard`, `SortDirectionPillToggle`, `ViewModePillToggle` | 575 |
| `library/thumbnails/VideoThumbnailCaches.kt` | In-memory LRU and disk cache for video thumbnails | `ThumbnailCache`, `VideoThumbnailDiskCache` | 180 |
| `library/thumbnails/VideoThumbnailLoading.kt` | Bounded dispatcher and frame generation for thumbnails | `loadVideoThumbnail` | 362 |
| `library/thumbnails/VideoThumbnailPrefetch.kt` | Process-wide background thumbnail warming | `ThumbnailPrefetcher`, `prefetchVideoThumbnails` | 179 |
| `library/thumbnails/VideoThumbnailViews.kt` | Composable thumbnail image loaders and cards | `VideoThumbnailCard`, `VideoThumbnailLoader` | 296 |

## 3. Quick Answers ("If you want to change…")
- **Home screen bottom tabs, Vitube header, or folder navigation**: open `library/home/HomeLibraryScreen.kt`.
- **MediaStore / storage scanning or `VideoItem` fields**: open `library/scan/VideoFolderScanEngine.kt` and `VideoLibraryModels.kt`.
- **Video list/grid item layout or cardless mode**: open `library/cards/VideoListItemCard.kt`, `VideoGridItemCard.kt`, `CardStyleSettings.kt`.
- **Thumbnail caching or slow scroll loading**: open `library/thumbnails/VideoThumbnailLoading.kt` and `VideoThumbnailCaches.kt`.
- **Sort & View popup controls**: open `library/sort/SortAndViewOptionsPopup.kt`, `SortAndViewFieldChipsSection.kt`, and `SortAndViewPillControls.kt`.
- **Move/copy/delete/share local video files**: open `library/VideoFileOperations.kt` and `library/files/DirectoryPickerSheet.kt`.
- **Bulk rename patterns**: open `library/rename/BulkRenameComputation.kt` and `BulkRenameEditorBody.kt`.
- **Media Information tabs, cards, extractor probe, or quality badges**: open `library/info/MediaInformationPage.kt`, `MediaExtractorInfoBuilder.kt`, `MediaOverviewCard.kt`, `MediaInfoCardsAndActions.kt`, and `MediaQualityBadges.kt`.
- **MKV embedded font/subtitle extraction or EBML reader/writer**: open `library/mkv/MkvEbmlEngine.kt`, `MkvSubtitleAndMuxCoordinator.kt`, `MkvEbmlStreamReader.kt`, `MkvEbmlReaderBlockAndTrackParser.kt`, and `MkvEbmlStreamWriter.kt`.
- **Storage duplicate/junk cleaner**: open `library/cleaner/StorageCleanerEngine.kt` and `StorageCleanerSheet.kt`.

## 4. Data Flow
`HomeScreen` (`library/home/HomeLibraryScreen.kt`) invokes `VideoFolderScanner` (`library/scan/VideoFolderScanEngine.kt`), merges `VideoLibraryCache` and `MediaMetadataExtractor`, renders folders/videos via `VideoListItemCard` / `VideoItemGridCard` + `VideoThumbnailLoader`, and routes taps to `AppViewModel.openPlayer(...)`, `MediaInformationScreen`, or sibling tabs (`AudioMusicTabContent`, `NetworkTabContent`, `DownloadsTabContent`, `CustomPlaylistsTabContent`).

## 5. Related Categories & Files
- `categories/library-playlists-history-vault.md`: `library/playlists/*`, `library/history/*`, `library/vault/*`.
- `categories/audio.md`: `audio/library/AudioMusicTab.kt`, `audio/ui/AudioPlayerFullScreen.kt`.
- `categories/online-music-and-video.md`: `online/ui/OnlineVideoHomePanel.kt`, `OnlineMusicHomePanel.kt`.
- `categories/glass-theme-ui.md`: `widgets/*`, `glass/GroupedGlassList.kt`.

## 6. Hazards
- **Rule R12**: Every list directly beneath a header MUST use `contentPadding = PaddingValues(top = LIST_TOP_GAP, ...)` (from `library/home/HomeFolderTreeHelpers.kt`) with no extra `Spacer`.
- `HomeScreen()` (`HomeLibraryScreen.kt`) contains ~185 Compose state variables; preserve `remember`/`rememberSaveable` keys when splitting.
- `FileProvider` authority `"${applicationId}.provider"` in `VideoFileOperations.kt` must match `AndroidManifest.xml`.

## 7. Zipped Parts
- Uses `widgets/*` (`app/src/packed/widgets-src.zip`) and `viaura_*.xml` (`app/src/packed/viaura-icons.zip`).
- Unit tests in `app/src/packed/unit-tests-src.zip`: `library/EpisodeNumberParsingTest.kt`, `library/MkvExtractedTrackFileNameTest.kt`.
