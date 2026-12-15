# Category: Audio Playback Engine, Library, Notification & Player UI

## 1. Purpose & Folders Covered
Implements the standalone audio playback queue engine, 250 MB persistent online audio cache, full-screen & mini audio player UIs, Audio tab library/cards, Android Auto & MediaSession notifications, equalizer/language matching, and video-player audio track/delay panels.
Folders: `audio/`, `audio/artwork/`, `audio/library/`, `audio/notification/`, `audio/panels/`, `audio/queue/`, `audio/settings/`, `audio/ui/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `audio/AudioQueuePlaybackCore.kt` | Global singleton audio playback engine facade, `MutableStateFlow`s & A-B loop state | `AudioRepeatMode`, `AudioPlaybackManager` | 810 |
| `audio/AudioResumeHistoryStore.kt` | Persistent audio resume history and queue snapshot store | `AudioPlaybackHistoryManager`, `AudioPlaybackResume`, `AudioQueueSnapshotStore` | 304 |
| `audio/AudioTagMetadataReader.kt` | Reads audio tags, bitrates, artwork, and embedded lyrics | `AudioMetadataExtractor` | 660 |
| `audio/DisabledOnlineAudioCacheStub.kt` | 250 MB LRU persistent online audio disk cache & URL refresher | `OnlineAudioCache` | 347 |
| `audio/PerVideoAudioChoiceStore.kt` | Remembers chosen audio track language per video | `SavedAudioRef`, `VideoAudioSelectionMemory` | 195 |
| `audio/SmartAudioBoosterEngine.kt` | Distortion-free 32-bit float AGC/DRC/Compressor/Limiter processor & `DynamicsProcessing` session DSP | `SmartAudioBoosterProcessor`, `SmartAudioSessionDsp` | 309 |
| `audio/artwork/ArtworkColorExtractor.kt` | Extracts top/bottom adaptive palette colors from album art | `ArtworkColors`, `extractArtworkColors` | 78 |
| `audio/artwork/AudioArtworkDiskCaches.kt` | Disk caches for remote and local audio album artwork | `RemoteAudioThumbnailDiskCache`, `LocalAudioThumbnailDiskCache` | 141 |
| `audio/artwork/AudioArtworkLoader.kt` | Async multi-tier artwork loader and composable thumbnail | `getCachedAudioArtwork`, `loadAudioThumbnail`, `AudioTrackThumbnail` | 408 |
| `audio/library/AudioEmptyStateViews.kt` | Empty-state UI views for the Audio tab | `EmptyAudioView`, `EmptyAudioFoldersInlineView` | 259 |
| `audio/library/AudioEqualizerBars.kt` | Animated 4-bar equalizer indicator for active track | `AnimatedAudioEqualizer` | 231 |
| `audio/library/AudioFileOperations.kt` | Move, copy, delete, rename, and share audio files | `AudioFileManager` | 559 |
| `audio/library/AudioFilePickerDialog.kt` | Device audio file tree picker dialog | `STRICT_AUDIO_EXTENSIONS`, `AudioFileItem`, `AudioFileTreeDialog` | 701 |
| `audio/library/AudioFolderCards.kt` | Virtual Online folder card and audio folder list/grid cards | `OnlineFolderCard`, `AudioFolderListCard`, `AudioFolderGridCard` | 567 |
| `audio/library/AudioFolderVideoPickerSheet.kt` | Sheet to pick folders/videos for preferred audio language rules | `AudioFolderVideoSelectorSheet` | 965 |
| `audio/library/AudioLibraryDiskCache.kt` | Disk cache for scanned local audio library | `AudioLibraryCache` | 476 |
| `audio/library/AudioLibraryModels.kt` | `AudioTrackItem`, `AudioFolderItem`, and Online sentinel path | `AudioTrackItem`, `AudioFolderItem`, `ONLINE_FOLDER_SENTINEL_PATH` | 255 |
| `audio/library/AudioMusicTab.kt` | Audio bottom tab coordinator, scan/filter/sort state & bottom selection actions | `AudioMusicTabContent` | 824 |
| `audio/library/AudioMusicTabFolderAndTrackViews.kt` | Audio tab folder-root grid/list views & inside-folder track list/grid views | `AudioMusicTabFolderRootView`, `AudioMusicTabTrackListView` | 406 |
| `audio/library/AudioTrackCards.kt` | List and grid cards for local audio tracks | `AudioTrackListCard`, `AudioTrackGridCard` | 838 |
| `audio/notification/AudioMediaBrowserService.kt` | Android Auto / Bluetooth / Assistant `MediaBrowserService` | `AudioMediaBrowserService`, `AutoLibrary` | 157 |
| `audio/notification/AudioNotificationActionReceiver.kt` | BroadcastReceiver for notification Play/Pause/Prev/Next/Stop | `AudioNotificationReceiver` | 43 |
| `audio/notification/AudioNotificationBuilder.kt` | Builds MediaSessionCompat and playback notification | `AudioNotificationManager` | 514 |
| `audio/notification/AudioPlaybackForegroundService.kt` | Foreground service keeping background audio alive | `AudioPlaybackService` | 177 |
| `audio/panels/AudioDelayPanel.kt` | Video player audio sync delay modal panel | `AudioDelayPanel` | 562 |
| `audio/panels/AudioTrackSelectionPanel.kt` | Video player audio track selection & external audio picker panel | `AudioSelectionPanel` | 733 |
| `audio/queue/AudioEffectsFocusAndFader.kt` | Hardware EQ/bass/virtualizer, audio focus, `VolumeShaper` fading & progress tracker | `setupAudioEffects`, `handleAudioFocusChange`, `fadeOutAndRelease`, `startProgressTracker` | 676 |
| `audio/queue/AudioLyricsAndMetadataCoordinator.kt` | Lyrics loading, provider search, metadata edit sync & upcoming lyrics prefetch | `loadLyricsForImpl`, `prefetchUpcomingLyricsImpl`, `applyEditedTrackMetadataImpl` | 412 |
| `audio/queue/AudioQueueOperationsAndPlayLauncher.kt` | Queue update/reorder/remove, `playNextAll`, `playTrack` & recent track launcher | `playRecentTrackImpl`, `playTrackImpl`, `playNextAllImpl`, `updateQueueImpl` | 318 |
| `audio/queue/AudioStandbyAndStreamPreloader.kt` | `MediaPlayer` start, standby pre-buffer, gapless attach, stream preload & completion | `startMediaPlayer`, `prepareStandbyForUpcoming`, `preloadUpcomingOnlineStreams` | 724 |
| `audio/settings/AudioChannelAndEqModels.kt` | Channel, surround, track config, and equalizer preset enums | `AudioChannelMode`, `AudioSurroundMode`, `TrackAudioConfig`, `EqualizerPreset` | 123 |
| `audio/settings/AudioLanguageMatching.kt` | Language code normalization and fuzzy matching for auto track pick | `AudioLanguageMatcher` | 307 |
| `audio/settings/CustomEqPresetStore.kt` | Persists user custom 5-band equalizer presets | `CustomEqPreset`, `SavedEqState`, `CustomEqStore` | 181 |
| `audio/ui/AudioPlayerControlsAndToolSheets.kt` | Playlist dialog, speed picker, A-B loop sheet, EQ, tag/LRC & sleep timer sheets | `AudioPlayerControlsAndToolSheets` | 427 |
| `audio/ui/AudioPlayerControlsSection.kt` | Seekbar scrubber, transport playback buttons, shuffle/repeat & quick action row | `AudioPlayerControlsSection` | 420 |
| `audio/ui/AudioPlayerFullScreen.kt` | Full-screen music player host, `ExpandedLyricsContainer` & time/size formatters | `AudioPlayerScreen`, `ExpandedLyricsContainer`, `formatAudioTime` | 440 |
| `audio/ui/AudioPlayerInfoSection.kt` | Track title, artist marquee, bookmark/share/playlist actions & A-B loop control strip | `AudioPlayerInfoSection` | 489 |
| `audio/ui/AudioPlayerLyricsAndInfoSheets.kt` | Lyrics translation picker, track info inspector sheet & lyrics modal sheets | `AudioPlayerLyricsLanguagePickerOverlay`, `AudioPlayerInfoModalSheets`, `AudioPlayerLyricsModalSheets` | 512 |
| `audio/ui/AudioPlayerQueueSheet.kt` | Up-Next queue reorder/remove modal bottom sheet | `AudioPlayerQueueSheetSection` | 624 |
| `audio/ui/AudioPlayerScreenState.kt` | Remembered state holder, EQ FX sync, notification perm & orientation effects | `AudioPlayerScreenState`, `rememberAudioPlayerScreenState`, `BindAudioPlayerTrackRuntime` | 618 |
| `audio/ui/AudioPlayerTopAndCenterSections.kt` | Player top bar and center artwork / swipe-to-lyrics switcher section | `AudioPlayerTopBarSection`, `AudioPlayerCenterArtworkSection` | 630 |
| `audio/ui/AudioSeekScrubber.kt` | Interactive audio seekbar scrubber | `InteractiveAudioScrubber` | 349 |
| `audio/ui/AudioTagAndLyricsEditors.kt` | Modal editors for audio ID3/FLAC tags and synced LRC timing | `AudioTagEditorSheet`, `LyricsSyncEditorSheet` | 481 |
| `audio/ui/MiniAudioPlayerBar.kt` | Floating mini audio bar with drag-to-expand preview | `MinimizedAudioPlayer`, `AudioPlayerExpandHost` | 709 |

## 3. Quick Answers ("If you want to change…")
- **Audio queue, `playNextAll`, or look-ahead online preload**: open `audio/AudioQueuePlaybackCore.kt`, `audio/queue/AudioQueueOperationsAndPlayLauncher.kt`, `audio/queue/AudioStandbyAndStreamPreloader.kt`, `audio/queue/AudioLyricsAndMetadataCoordinator.kt`, or `audio/queue/AudioEffectsFocusAndFader.kt`.
- **250 MB persistent online audio cache (`cache_index.json`)**: open `audio/DisabledOnlineAudioCacheStub.kt`.
- **Full-screen audio player layout, buttons, or sheets**: open `audio/ui/AudioPlayerFullScreen.kt`, `AudioPlayerScreenState.kt`, `AudioPlayerTopAndCenterSections.kt`, `AudioPlayerInfoSection.kt`, `AudioPlayerControlsSection.kt`, `AudioPlayerQueueSheet.kt`, `AudioPlayerLyricsAndInfoSheets.kt`, or `AudioPlayerControlsAndToolSheets.kt`.
- **Mini audio bar or expand drag gesture**: open `audio/ui/MiniAudioPlayerBar.kt`.
- **Audio tab UI, folder/track lists, Otube card, or inline permissions**: open `audio/library/AudioMusicTab.kt` and `AudioMusicTabFolderAndTrackViews.kt`.
- **Audio playback notification or MediaSession**: open `audio/notification/AudioNotificationBuilder.kt` and `AudioPlaybackForegroundService.kt`.
- **Android Auto browse tree**: open `audio/notification/AudioMediaBrowserService.kt`.
- **Video player audio track picker or delay panel**: open `audio/panels/AudioTrackSelectionPanel.kt` and `AudioDelayPanel.kt`.
- **Preferred audio language matching**: open `audio/settings/AudioLanguageMatching.kt` and `audio/PerVideoAudioChoiceStore.kt`.
- **Tag editor or LRC sync editor**: open `audio/ui/AudioTagAndLyricsEditors.kt`.

## 4. Data Flow
`AudioMusicTabContent` (`audio/library/AudioMusicTab.kt`) scans local audio or opens `OnlineMusicPanel` (`online/ui/`). Playback requests go to `AudioPlaybackManager` (`audio/AudioQueuePlaybackCore.kt`), which starts `AudioPlaybackService` + `AudioNotificationManager`, preloads next 3 tracks via `OnlineAudioCache` (`audio/DisabledOnlineAudioCacheStub.kt`) and lyrics via `LyricsRepository`, and persists resume state in `AudioPlaybackHistoryManager` / `AudioQueueSnapshotStore`.

## 5. Related Categories & Files
- `categories/online-music-and-video.md`: `online/music/YouTubeMusicSearchService.kt`, `online/ui/OnlineMusicHomePanel.kt`.
- `categories/lyrics.md`: `lyrics/LyricsLookupRepository.kt`, `lyrics/ui/KaraokeLyricsPanel.kt`.
- `categories/library-home-and-scan.md`: `library/info/AudioInfoPanels.kt`, `library/info/MediaInformationPage.kt`.
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt`.

## 6. Hazards
- **DO NOT MOVE OR RENAME**: `AudioNotificationReceiver`, `AudioPlaybackService`, `AudioMediaBrowserService` (all in `com.example.player`, registered in `AndroidManifest.xml`).
- `AudioChannelAndEqModels.kt`, `AudioLanguageMatching.kt`, `CustomEqPresetStore.kt` live in `com.example.player` (`AudioSettings**` ProGuard rule).
- `audio/DisabledOnlineAudioCacheStub.kt` keeps its legacy filename intentionally while housing the active `OnlineAudioCache` implementation.

## 7. Zipped Parts
- Uses `viaura_*.xml` icons (`app/src/packed/viaura-icons.zip`) and `widgets/*` (`app/src/packed/widgets-src.zip`).
