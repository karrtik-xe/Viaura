# Category: App Core, Lifecycle, Permissions, Updater & System Integration

## 1. Purpose & Folders Covered
Handles application entry, top-level navigation (`HOME`/`PLAYER`), Picture-in-Picture, crash capture/tombstone decoding, stepped runtime permissions, GitHub Releases in-app updates, launcher shortcuts, and home-screen widgets.
Folders: `app/`, `app/permissions/`, `app/update/`, `system/shortcuts/`, `system/widgets/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `system/widgets/WidgetGlassRenderer.kt` | Bitmap drawing for glass widgets | `WidgetGlassRenderer` | 134 |
| `system/widgets/MusicPosterAppWidgetProvider.kt` | Album poster music widget | `MusicPosterAppWidgetProvider` | 76 |
| `system/widgets/RecentVideosAppWidgetProvider.kt` | Recent videos widget | `RecentVideosAppWidgetProvider` | 50 |
| `app/AppEntryActivity.kt` | Root Activity, PiP setup/params, runtime permissions & `Screen` AnimatedContent host | `Screen`, `MainActivity` | 782 |
| `app/AppStorageFolders.kt` | Resolves app-internal and public download/cache directories | `AppStorageManager` | 175 |
| `app/CrashReasonRecorder.kt` | Captures uncaught exceptions, logcat tail, and exit reasons to `last_crash.txt` | `CrashReporter` | 237 |
| `app/CrashReportSheet.kt` | Modal bottom sheet displaying previous crash with GitHub/Telegram `.txt` export | `CrashReportDialog` | 335 |
| `app/CrashTombstoneDecoder.kt` | Decodes Android 12+ binary native-crash tombstones into readable text | `CrashTombstoneDecoder` | 273 |
| `app/HapticFeedbackController.kt` | Global haptic feedback toggle and intensity controller | `AppHaptics` | 144 |
| `app/MainActivityIntentAndShareHandler.kt` | Incoming intent routing (shortcuts, recent resume, VIEW URIs & Spotify/YouTube shares) | `MainActivity.handleIncomingIntent`, `handleSharedGenericLink`, `resolveMediaUri` | 424 |
| `app/PictureInPictureState.kt` | Global state flag indicating active Android PiP mode | `PipModeState` | 23 |
| `app/StartupSplashScreen.kt` | Launch splash overlay shown on cold start | `AppLaunchSplash` | 303 |
| `app/permissions/StoragePermissionHelper.kt` | Stepped onboarding & inline cards for storage/media/notification permissions | `getRequiredMediaPermissions`, `InlineSteppedPermissionsCard`, `PermissionOnboardingState` | 825 |
| `app/update/AppUpdateModels.kt` | Release channel enum and parsed release metadata models | `UpdateChannel`, `AppUpdateInfo` | 60 |
| `app/update/GithubReleaseUpdater.kt` | Queries GitHub Releases API, compares build numbers, downloads/installs APK | `AppUpdater` | 490 |
| `app/update/ReleaseNotesMarkdownView.kt` | Lightweight Markdown renderer for release changelogs | `ReleaseNotesMarkdown` | 206 |
| `app/update/UpdateSettingsCardAndSheet.kt` | Settings > About > Updates card and update download modal | `UpdatesSettingsSection`, `AppUpdateHost` | 662 |
| `system/shortcuts/ViauraShortcuts.kt` | Registers dynamic Android app launcher shortcuts | `ViauraShortcuts` | 35 |
| `system/widgets/CompactMusicWidgetProvider.kt` | Compact home-screen music widget provider | `CompactMusicWidgetProvider` | 104 |
| `system/widgets/ContinueWatchingAppWidgetProvider.kt` | Continue Watching home-screen widget provider | `ContinueWatchingAppWidgetProvider` | 116 |
| `system/widgets/MusicPlayerAppWidgetProvider.kt` | Full home-screen music player widget provider | `MusicPlayerAppWidgetProvider` | 308 |
| `system/widgets/SlimMusicWidgetProvider.kt` | Slim home-screen music widget provider | `SlimMusicWidgetProvider` | 215 |

## 3. Quick Answers ("If you want to change…")
- **Intent handling (`VIEW`/`SEND`/magnet/deep links)**: open `app/MainActivityIntentAndShareHandler.kt` and `app/AppEntryActivity.kt`.
- **Home ↔ Video Player transition & `activePlayerSessionId` key**: open `app/AppEntryActivity.kt`.
- **Cold-start splash animation**: open `app/StartupSplashScreen.kt`.
- **Crash log capture or `.txt` export buttons**: open `app/CrashReasonRecorder.kt` and `app/CrashReportSheet.kt`.
- **Native tombstone decoding (SIGSEGV/SIGABRT)**: open `app/CrashTombstoneDecoder.kt`.
- **Inline stepped permissions card (Home / Audio)**: open `app/permissions/StoragePermissionHelper.kt`.
- **GitHub Releases check / nightly build marker regex**: open `app/update/GithubReleaseUpdater.kt`.
- **Release notes Markdown rendering**: open `app/update/ReleaseNotesMarkdownView.kt`.
- **Settings > About > Updates card UI**: open `app/update/UpdateSettingsCardAndSheet.kt`.
- **Home screen widget clicks or artwork updates**: open `system/widgets/MusicPlayerAppWidgetProvider.kt` or `ContinueWatchingAppWidgetProvider.kt`.

## 4. Data Flow
`MainActivity` (`app/AppEntryActivity.kt`) initializes `CrashReporter`, `AppStorageManager`, `AppHaptics`, `OnlineAudioCache`, and `AppViewModel` (`settings/state/`). It hosts `AnimatedContent` switching between `Screen.HOME` (`HomeLibraryScreen.kt`) and `Screen.PLAYER` (`VideoPlayerScreenHost.kt`, keyed by `activePlayerSessionId`), alongside global hosts (`AppUpdateHost`, `TorrentPickerHost`, `PluginBrowserHost`, `CrashReportDialog`). Home-screen widgets read playback/history state from `AudioPlaybackManager` and `PlaybackHistoryManager`.

## 5. Related Categories & Files
- `categories/settings.md`: `settings/state/AppSettingsViewModel.kt`, `settings/state/AppUiState.kt`, `settings/about/AboutDashboardPanel.kt`.
- `categories/library-home-and-scan.md`: `library/home/HomeLibraryScreen.kt`.
- `categories/player-video.md`: `player/screen/VideoPlayerScreenHost.kt`, `player/mini/VideoMiniSessionManager.kt`.
- `categories/download-and-torrent.md`: `download/ui/ShareLinkQuickDownloadActivity.kt`, `torrent/ui/TorrentFilePickerSheet.kt`.
- `categories/audio.md`: `audio/AudioQueuePlaybackCore.kt`, `audio/DisabledOnlineAudioCacheStub.kt`.

## 6. Hazards
- **DO NOT MOVE OR RENAME**: `MainActivity` (`com.example.MainActivity`), `MusicPlayerAppWidgetProvider`, `CompactMusicWidgetProvider`, `SlimMusicWidgetProvider`, `ContinueWatchingAppWidgetProvider` — all declared in `app/src/main/AndroidManifest.xml`.
- `crashReportCheckedThisProcess` in `app/AppEntryActivity.kt` must run once per process regardless of `savedInstanceState`.
- `enableUpdater` build switch (`app/build.gradle.kts`) controls `REQUEST_INSTALL_PACKAGES` permission placeholder.

## 7. Zipped Parts
- None (all files in this category are loose; widget layout XMLs live in `app/src/main/res/layout/widget_*.xml`).
