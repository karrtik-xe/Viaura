# Category: Playlists, History, Private Vault, Archive & M3U

## 1. Purpose & Folders Covered
Manages custom video/audio playlists, favourites/saved marks, shared playlist screens, recently played resume history, seen/unplayed state, PIN-protected private vault folders, zero-extract ZIP/TAR/RAR archive playlists, and M3U/IPTV playlist parsing.
Folders: `library/playlists/`, `library/history/`, `library/vault/`, `library/archive/`, `library/m3u/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `library/archive/ArchiveByteSources.kt` | Seekable URI/HTTP archive byte sources without copying | `UriArchiveSource`, `HttpArchiveSource`, `LimitedInputStream` | 177 |
| `library/archive/ArchiveEntryRandomAccess.kt` | Random-access reader & MediaDataSource for archived videos | `ArchiveEntryDataSource`, `ArchiveSeekableReader` | 189 |
| `library/archive/ArchiveLoopbackStreamServer.kt` | Local HTTP `127.0.0.1` server streaming entries from archives to mpv | `ArchiveStreamServer` | 381 |
| `library/archive/ArchiveModels.kt` | Archive TOC entry, kind, and exception models | `ArchiveEntry`, `ArchiveKind`, `ArchiveScan`, `ArchiveException` | 62 |
| `library/archive/ArchiveRecordStore.kt` | Persists archive playlist locations and cached TOCs | `ArchiveRecord`, `ArchiveStore` | 227 |
| `library/archive/ArchiveTocEngine.kt` | Reads ZIP/TAR/RAR table of contents in-place | `ArchiveEngine` | 334 |
| `library/archive/ArchiveVideoProber.kt` | Probes duration/resolution/tracks inside archive entries | `ArchiveProbe` | 82 |
| `library/history/RecentlyPlayedCardsAndFormatters.kt` | Folder/video/audio recents list cards & relative time/duration/size formatters | `RecentsFolderCard`, `RecentVideoCard`, `RecentAudioCard`, `AudioPlaybackResume.toAudioTrackItem` | 756 |
| `library/history/RecentlyPlayedTab.kt` | Recently Played bottom tab coordinator, history refresh & clear dialogs | `RecentsFolder`, `RecentlyPlayedTabContent` | 889 |
| `library/history/SeenUnplayedTracker.kt` | Tracks seen vs unplayed badges for local video and audio | `MediaSeenManager` | 179 |
| `library/history/VideoAudioSideMemory.kt` | Remembers VIDEO vs AUDIO toggle inside Recents and Playlists | `MediaSideMemory` | 32 |
| `library/history/VideoPlaybackHistoryStore.kt` | Persistent video resume position and history store | `PlaybackHistoryManager`, `SessionAutoScrollTracker` | 523 |
| `library/history/VideoPlaybackRecordModel.kt` | Data model for persisted video playback records | `VideoPlaybackRecord` | 45 |
| `library/m3u/M3uPlaylistModels.kt` | Data models for parsed M3U/M3U8 entries | `M3uEntry`, `M3uParseResult` | 24 |
| `library/m3u/M3uPlaylistTextParser.kt` | Pure-JVM M3U/M3U8 IPTV playlist text parser | `M3uPlaylistParser` | 194 |
| `library/playlists/AddToPlaylistPickerDialog.kt` | Modal picker for adding items to existing or new playlists | `AddToPlaylistDialog` | 756 |
| `library/playlists/CustomPlaylistActionBarsAndDialogs.kt` | Floating selection/online/reorder bars, Play-All FAB & import/rename/move dialogs | `CustomPlaylistActionBarsAndDialogs` | 770 |
| `library/playlists/CustomPlaylistCard.kt` | Playlist folder list/grid card and metadata pill widgets | `PlaylistCard`, `MetaPill` | 286 |
| `library/playlists/CustomPlaylistDetailView.kt` | Inside-playlist detail view (filter tabs, drag reorder & item list) | `CustomPlaylistDetailView` | 600 |
| `library/playlists/CustomPlaylistGridRootView.kt` | Playlist root folder list/grid view & Video/Audio tab toggle | `CustomPlaylistGridRootView` | 402 |
| `library/playlists/CustomPlaylistStore.kt` | Stores custom playlists and online path helpers | `isOnlineMediaPath`, `PlaylistManager` | 426 |
| `library/playlists/CustomPlaylistsTab.kt` | Playlists tab entry point routing detail/root views & floating action bars | `CustomPlaylistsTabContent` | 90 |
| `library/playlists/CustomPlaylistsTabState.kt` | Remembered state holder, import launchers, sorted/filtered lists & selection sync | `CustomPlaylistsTabState`, `rememberCustomPlaylistsTabState` | 814 |
| `library/playlists/FavouritesFolderStore.kt` | Virtual Favourites folder for video and audio sides | `FavouritesFolder` | 76 |
| `library/playlists/PlaylistFavouriteMarkStore.kt` | Tracks per-item heart (Favourite) and bookmark (Saved) marks | `PlaylistMarkStore` | 49 |
| `library/playlists/PlaylistFileImporter.kt` | Imports M3U/URL/archive playlists into `PlaylistManager` | `PlaylistImporter` | 599 |
| `library/playlists/PlaylistImportResultModel.kt` | Import success/failure result model | `PlaylistImportResult` | 39 |
| `library/playlists/PlaylistImportSheets.kt` | Bottom sheets for adding URL/M3U or archive playlists | `AddPlaylistFromUrlSheet`, `AddArchivePlaylistSheet` | 339 |
| `library/playlists/PlaylistOptionsAndCreateSheets.kt` | Shared `PlaylistBottomSheet` glass shell, create & options sheets | `PlaylistBottomSheet`, `PlaylistOptionsSheet`, `CreateEmptyPlaylistSheet` | 406 |
| `library/playlists/PlaylistQuickTargets.kt` | Converts online tracks/videos into playlist target records | `PlaylistQuickTarget`, `quickTargetForAudio` | 188 |
| `library/playlists/PlaylistRevealSwipeRow.kt` | Left-swipe action reveal row and filter tab pills | `PlaylistRevealSwipe`, `PlaylistFilterTabs` | 302 |
| `library/playlists/SharedPlaylistHeaderCard.kt` | Header card and list/grid track cards for opened playlists | `PlaylistHeaderSection`, `SharedTrackListCard`, `SharedTrackGridCard` | 724 |
| `library/playlists/SharedPlaylistPage.kt` | Full-screen opened playlist detail view | `SharedPlaylistScreen` | 778 |
| `library/vault/PrivateVaultModels.kt` | Private vault media type and folder models | `PrivateMediaType`, `PrivateFolder` | 48 |
| `library/vault/PrivateVaultStore.kt` | PIN/lock state and hidden private folder persistence | `PrivateVaultManager` | 509 |

## 3. Quick Answers ("If you want to change…")
- **Playlists tab cards, detail view, import sheets, or selection bars**: open `library/playlists/CustomPlaylistsTab.kt`, `CustomPlaylistsTabState.kt`, `CustomPlaylistDetailView.kt`, `CustomPlaylistGridRootView.kt`, `CustomPlaylistActionBarsAndDialogs.kt`, and `CustomPlaylistCard.kt`.
- **Adding items to a playlist**: open `library/playlists/AddToPlaylistPickerDialog.kt` and `CustomPlaylistStore.kt`.
- **Opened playlist screen or track row cards**: open `library/playlists/SharedPlaylistPage.kt` and `SharedPlaylistHeaderCard.kt`.
- **Edge-to-edge `PlaylistBottomSheet` container**: open `library/playlists/PlaylistOptionsAndCreateSheets.kt`.
- **Importing M3U / IPTV links or `.m3u` files**: open `library/playlists/PlaylistFileImporter.kt` and `library/m3u/M3uPlaylistTextParser.kt`.
- **Playing videos inside ZIP/TAR/RAR without extracting**: open `library/archive/ArchiveTocEngine.kt` and `ArchiveLoopbackStreamServer.kt`.
- **Recently played tab UI, recents cards, or resume timestamps**: open `library/history/RecentlyPlayedTab.kt`, `RecentlyPlayedCardsAndFormatters.kt`, and `VideoPlaybackHistoryStore.kt`.
- **Seen/unplayed badge tracking**: open `library/history/SeenUnplayedTracker.kt`.
- **Favourites or Saved marks**: open `library/playlists/FavouritesFolderStore.kt` and `PlaylistFavouriteMarkStore.kt`.
- **Private vault PIN or locked folders**: open `library/vault/PrivateVaultStore.kt`.

## 4. Data Flow
`HomeScreen` (`library/home/HomeLibraryScreen.kt`) hosts `CustomPlaylistsTabContent` and `RecentlyPlayedTabContent`. Playlists persist via `PlaylistManager`, `ArchiveStore`, and `PlaylistMarkStore`; playback positions persist via `PlaybackHistoryManager` and `MediaSeenManager`. When an archive entry is played, `ArchiveStreamServer` serves byte ranges over loopback HTTP to `MpvPlayerController`.

## 5. Related Categories & Files
- `categories/library-home-and-scan.md`: `library/home/HomeLibraryScreen.kt`, `library/home/HomeFolderTreeHelpers.kt`.
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt` (`setArchiveStream`, `setDirectStream`).
- `categories/settings.md`: `settings/folders/FoldersSettingsTab.kt` (Private Vault setup/unlock UI).
- `categories/network-and-media-server.md`: `network/stream/StreamEntryRecordStore.kt` (IPTV stream metadata).

## 6. Hazards
- `M3uPlaylistTextParser.kt` and `ArchiveTocEngine.kt` have JVM unit tests (`M3uPlaylistTextParsingTest.kt`, `ArchiveTocScanTest.kt`) — keep pure-JVM compatibility where tested.
- `PlaylistBottomSheet` (`PlaylistOptionsAndCreateSheets.kt`) defines the canonical edge-to-edge Liquid Glass modal sheet style reused across settings/audio sheets.

## 7. Zipped Parts
- Unit tests in `app/src/packed/unit-tests-src.zip`: `library/archive/ArchiveTocScanTest.kt`, `library/m3u/M3uPlaylistTextParsingTest.kt`.
