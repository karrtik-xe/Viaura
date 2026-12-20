# Category: Video Player UI, Controls, Panels, Mini Player & Chapters

## 1. Purpose & Folders Covered
Manages the full-screen video player host, touch/pinch gestures, control overlay, 3-dot overflow panels (speed, zoom, EQ, playlist, layout, quality), sleep timer, chapter/intro skip, filters, Cast/DLNA picker, and floating mini video player.
Folders: `player/`, `player/chapters/`, `player/filters/`, `player/layout/`, `player/mini/`, `player/overlay/`, `player/panels/`, `player/panels/menu/`, `player/panels/shared/`, `player/screen/`, `player/screen/effects/`, `player/screen/pinned/`, `player/screen/playback/`, `player/screen/sections/`, `player/screen/state/`, `player/screen/streams/`, `player/screen/tracks/`, `player/smart/`. *(Excludes `player/xe/`, covered in `player-xe-engine.md`.)*

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `player/PlayerScreenshotSaver.kt` | Saves captured video frame bitmaps to Pictures/Viaura | `VideoScreenshotSaver` | 180 |
| `player/PortraitHeaderButtonRequest.kt` | Bridges portrait pinned-player header button clicks back to Home | `PlayerHeaderAction`, `PlayerHeaderRequest` | 14 |
| `player/SleepTimerController.kt` | App-wide shared countdown sleep timer | `SleepTimerManager` | 108 |
| `player/chapters/ChapterSkipButton.kt` | Floating Skip Intro/Outro overlay button | `PlayerChapterSkipButton` | 126 |
| `player/chapters/ChapterSkipDetection.kt` | Matches playback time to chapter/online skip intervals | `ChapterSkipDetector` | 165 |
| `player/chapters/ChapterSkipModels.kt` | Skip marker type and interval models | `SkipMarkerType`, `ChapterSkipMarker` | 29 |
| `player/chapters/IntroSkipMarkerClients.kt` | Clients for AniSkip, IntroDB, and TheIntroDB skip markers | `OnlineSkipMarkerService` | 169 |
| `player/filters/VideoFilterPresets.kt` | Color filter presets, manual adjustment values & `XeQualityProfile` presets | `VideoFilterPreset`, `ManualVideoAdjustments`, `XeQualityProfile` | 230 |
| `player/layout/ControlLayoutEditorScreen.kt` | Drag-and-drop player button layout editor screen | `ControlLayoutEditor` | 886 |
| `player/layout/PlayerControlLayoutModels.kt` | Orientation layouts, control IDs, default button placements | `LayoutOrientationMode`, `ControlArea`, `PlayerControlId`, `PlayerLayoutConfig` | 521 |
| `player/mini/MiniVideoPlayerBar.kt` | Floating pill mini video player UI | `MinimizedVideoPlayer` | 374 |
| `player/mini/MiniVideoPlayerPopup.kt` | PiP / mini player surface wrapper | `MiniPlayerPipSurface` | 49 |
| `player/mini/VideoMiniForegroundService.kt` | Foreground service keeping mini video audio alive off-screen | `VideoMiniPlaybackService` | 153 |
| `player/mini/VideoMiniSessionManager.kt` | Holds active mini session & `ActivePlayerSession` ID guard | `VideoMiniSession`, `ActivePlayerSession`, `VideoMiniPlayerManager` | 252 |
| `player/overlay/ClockBatteryBadge.kt` | Top-bar time, battery, and network speed badge | `TimeNetworkClockBadge` | 373 |
| `player/overlay/GoogleCastClient.kt` | Chromecast discovery and media casting client | `GoogleCastDevice`, `GoogleCastClient` | 686 |
| `player/overlay/PlayerGlassStyling.kt` | Player overlay glass fill/border/icon tint CompositionLocals | `LocalGlassBlurTransparency`, `LocalPlayerSettings`, `getEffectiveGlassBg` | 386 |
| `player/overlay/PlayerModeEnums.kt` | Panel, decoder, repeat, and aspect-ratio enums | `PlayerPanelType`, `DecoderMode`, `PlayerRepeatMode`, `AspectRatioMode` | 317 |
| `player/overlay/PlayerOverlayButtonsAndFormatting.kt` | Circular overlay buttons, inline morph toggles & time formatting | `FloatingCircleButton`, `AbLoopInlineMorphButton`, `CameraFrameCaptureInlineMorphButton` | 538 |
| `player/overlay/PlayerOverlayControlsHud.kt` | Top bar, center transport controls, bottom control bar & scrub strip | `PlayerOverlayControlsHud` | 836 |
| `player/overlay/PlayerOverlayDynamicControlItem.kt` | Renders customizable player layout controls inside HUD bars | `PlayerOverlayDynamicControlItem` | 401 |
| `player/overlay/PlayerOverlayFeedbackHuds.kt` | Center seek, 2x speed, lock, pinch zoom & scrub thumbnail HUDs | `PlayerOverlayFeedbackHuds` | 560 |
| `player/overlay/PlayerOverlayHudPills.kt` | Vertical/horizontal brightness & volume feedback pills | `PlayerBrightnessPillHud`, `PlayerVolumePillHud`, `themedHudFillColors` | 387 |
| `player/overlay/PlayerOverlayPanelsHost.kt` | Renders active player glass sheet panels (Audio/Sub/Menu/Speed/EQ/etc.) | `PlayerOverlayPanelsHost` | 408 |
| `player/overlay/PlayerOverlayTouchGestureSurface.kt` | Touch drag (volume/brightness/seek), tap, 2x hold & pinch-zoom surface | `PlayerOverlayTouchGestureSurface`, `GestureLockMode` | 603 |
| `player/overlay/PlayerScrubberBar.kt` | Custom interactive player seekbar supporting all 6 seekbar styles | `PlayerScrubberBar` | 615 |
| `player/overlay/PlayerScrubberMarkersAndChapterPill.kt` | Chapter/loop canvas markers & clickable active chapter pill | `ChapterPillButton`, `drawPlayerScrubberChapterMarkers`, `drawPlayerScrubberLoopMarkers` | 421 |
| `player/overlay/SeekPreviewFrameSource.kt` | Extracts scrub preview frames for seekbar thumbnails | `SeekPreviewFrameSource` | 119 |
| `player/overlay/SystemCastPicker.kt` | System Cast / DLNA / Wireless Display picker sheet | `openSystemCastPicker`, `DlnaCast`, `CastDeviceSheet` | 877 |
| `player/overlay/VideoPlayerControlsOverlay.kt` | Thin player overlay coordinator connecting gestures, HUD, pills & panels | `VideoPlayerOverlay` | 517 |
| `player/overlay/VideoPlayerOverlayModels.kt` | Parameter bundle and mutable Compose state holder for player overlay | `VideoPlayerOverlayProps`, `VideoPlayerOverlayState` | 449 |
| `player/overlay/VideoPlayerOverlayStateFactory.kt` | Remembered overlay state factory, auto-hide timer, toast & scrub effects | `rememberVideoPlayerOverlayState` | 489 |
| `player/panels/ChapterSelectionPanel.kt` | Chapter list modal sheet | `ChapterSelectionPanel` | 311 |
| `player/panels/DelayPanelControls.kt` | Delay ms text formatter and hold-to-repeat step buttons | `DelayMsSuffixTransformation`, `HoldRepeatStepButton` | 309 |
| `player/panels/PlayerGlassModalSheet.kt` | Shared liquid-glass bottom/side modal sheet container (`openOnLeftSide`) | `PlayerGlassModalSheet` | 766 |
| `player/panels/PlayerPanelGlassTokens.kt` | Persistent panel custom heights and glass color tokens | `PlayerPanelHeightStore`, `ScrimColor`, `ActiveHighlightColor` | 330 |
| `player/panels/SleepTimerPanel.kt` | Sleep timer configuration panel | `SleepTimerPanel` | 456 |
| `player/panels/menu/PlayerAudioEqualizerPanel.kt` | 5-band audio EQ, presets, channel mode, normalization, DRC, boost | `AudioEqualizerPanel` | 586 |
| `player/panels/menu/PlayerLayoutSelectionPanel.kt` | Player Layout modal switching Control Layout and Seekbar Style | `PlayerLayoutSelectionPanel` | 204 |
| `player/panels/menu/PlayerManualVideoAdjustPanel.kt` | Manual brightness/contrast/saturation/vibrance/shadows/denoise panel | `ManualVideoAdjustmentPanel`, `ManualAdjustmentSliderItem` | 445 |
| `player/panels/menu/PlayerMoreMenuOverflowPanel.kt` | 3-dot overflow menu panel and shared `MenuActionItem` row | `MoreMenuSelectionPanel`, `MenuActionItem` | 451 |
| `player/panels/menu/PlayerPlaylistEpisodeRow.kt` | List view episode row and LRU thumbnail cache for player playlist | `PlaylistEpisodeRow` | 406 |
| `player/panels/menu/PlayerPlaylistGridCard.kt` | Grid view episode card for player playlist | `PlaylistEpisodeGridCard` | 264 |
| `player/panels/menu/PlayerPlaylistSelectionPanel.kt` | In-player playlist/episode modal with search and drag reorder | `PlaylistSelectionPanel` | 752 |
| `player/panels/menu/PlayerSeekbarStylePreview.kt` | Seekbar style preview track and selection card | `SeekbarPreviewTrack`, `SeekbarStyleSelectionCard` | 442 |
| `player/panels/menu/PlayerSpeedAndAbLoopPanels.kt` | Playback speed selector and A-B repeat loop modal panels | `SpeedSelectionPanel`, `AbLoopSelectionPanel` | 373 |
| `player/panels/menu/PlayerStreamAndQualityPanels.kt` | Online video quality and media provider server/quality chooser panels | `PluginStreamPanel`, `VideoQualitySelectionPanel` | 362 |
| `player/panels/menu/PlayerVideoEqualizerSliders.kt` | Video EQ wrapper and chunky vertical/horizontal EQ slider widgets | `VideoEqSelectionPanel`, `VerticalEqChunkySlider`, `HorizontalBoostChunkySlider` | 471 |
| `player/panels/menu/PlayerVideoOutputSettingsPanel.kt` | Video filters, Anime4K, Xe Quality Profiles, tone mapping, smooth motion, deinterlace, HDR | `VideoSettingSelectionPanel`, `XeQualityProfilesSection` | 502 |
| `player/panels/menu/PlayerVideoZoomPanel.kt` | Video zoom scale/pan panel and -25%..400% zoom slider row | `VideoZoomSelectionPanel` | 339 |
| `player/panels/shared/PlayerPanelChipAndLabelHelpers.kt` | Glass preset chips, stepper sliders, track/chapter title & codec formatters | `GlassPresetChip`, `GlassStepperSliderRow`, `formatLanguageName` | 299 |
| `player/panels/shared/PlayerTrackAndChapterItems.kt` | Swipeable/selectable track rows and chapter row items | `trackMetadataTags`, `SwipeableTrackItem`, `SelectableTrackItem`, `SelectableChapterItem` | 550 |
| `player/screen/ContainerTrackFallbacks.kt` | MediaExtractor fallback for container audio/subtitle metadata | `resolveContainerAudioFallback`, `resolveContainerSubtitleFallback` | 252 |
| `player/screen/PinnedHeaderPanels.kt` | Portrait pinned-player header and search layer | `PinnedHeaderUi`, `PinnedSearchLayer` | 376 |
| `player/screen/VideoPlayerPathResolver.kt` | Content URI/archive/online path resolver, glass bounds, subtitle persistence lock | `getPlayableFilePath`, `AmbienceGlassSync`, `formatPlaybackTime`, `persistSubtitleChoiceInBackground` | 164 |
| `player/screen/VideoPlayerScreenHost.kt` | Thin player screen entry point & Box/BoxWithConstraints layout container | `VideoPlayerScreen`, `VideoPlayerScreenImpl` | 240 |
| `player/screen/effects/VideoPlayerLifecycleEffects.kt` | Orientation, haptics, window bars/cutout, PiP, Cast, preferred track & Back effects | `VideoPlayerLifecycleEffects` | 694 |
| `player/screen/effects/VideoPlayerPlaybackEffects.kt` | Media load, EOF repeat, A-B loop, skip markers, error failover & output effects | `VideoPlayerPlaybackEffects` | 493 |
| `player/screen/pinned/ChannelModeLayer.kt` | Portrait pinned-player header, draggable handle, search & channel sheet host | `ChannelModeLayer` | 209 |
| `player/screen/pinned/ChannelPlayerSection.kt` | Portrait YouTube/local video metadata card, subscribe, comments & recommendations | `ChannelPlayerSection`, `ChannelActionChip` | 878 |
| `player/screen/pinned/ProviderPlayerSection.kt` | Portrait provider episode info cards, save/download/playlist actions & episode list | `ProviderPlayerSection`, `isProviderPlayback` | 225 |
| `player/screen/playback/VideoPlayerEpisodeAndExitActions.kt` | Playback history persistence, display rotation query, smooth exit & episode switching | `persistPlaybackPosition`, `exitPlayerNow`, `playEpisodeAtIndex` | 349 |
| `player/screen/sections/VideoPlayerOverlayHost.kt` | Mounts `VideoPlayerOverlay` with live playback, EQ, subtitle & gesture bindings | `VideoPlayerOverlayHost` | 493 |
| `player/screen/sections/VideoPlayerOverlayTrackCallbacks.kt` | EQ, track processing, clipboard subtitle paste, screenshot, PiP & quality helpers | `buildPluginStreamPanelData`, `handleSelectVideoQuality`, `handleTakeScreenshot` | 453 |
| `player/screen/sections/VideoPlayerStatusOverlays.kt` | Failure explanation card, retry/refresh-links sheets & subtitle/audio tree pickers | `VideoFailureExplanationCard`, `VideoAllServersFailedOverlay`, `VideoResolveErrorOverlay`, `VideoSubtitleAndAudioFileTrees` | 284 |
| `player/screen/sections/VideoPlayerSurfaceLayer.kt` | Native `VideoPlayerXeView` zoom/pan/freeze surface and 4-edge Ambience Mode glow canvas | `VideoScalableSurfaceLayer`, `VideoAmbienceGlowLayer` | 367 |
| `player/screen/state/VideoPlayerScreenState.kt` | State holder class for player playback, tracks, zoom, failover & pinned metrics | `VideoPlayerScreenState` | 395 |
| `player/screen/state/VideoPlayerStateFactory.kt` | Remembered state factory preserving keys, flow collectors & Document file pickers | `rememberVideoPlayerScreenState` | 795 |
| `player/screen/streams/VideoPlayerOnlineAndPluginStreams.kt` | YouTube, Network-tab, HLS rendition & media-plugin stream resolution/failover | `openPluginStream`, `startOnlinePlayback`, `startNetworkPlayback`, `failoverToWorkingServer` | 597 |
| `player/screen/tracks/VideoPlayerTrackAndSubtitleMemory.kt` | Per-video audio/subtitle track memory, external subtitle restore/import & translation | `selectSubtitleTracks`, `restoreSubtitlesForVideo`, `importSubtitleFileSafely`, `translateSubtitleTrackAction` | 463 |
| `player/smart/SmartAutoPlaybackAdvisor.kt` | Analyzes codec/HDR/FPS against device capabilities for Smart Auto | `SmartTier`, `SmartDeviceProfile`, `SmartStreamInfo`, `SmartTuning` | 325 |

## 3. Quick Answers ("If you want to change…")
- **Opening/closing player or `VideoPlayerScreen` layout**: open `player/screen/VideoPlayerScreenHost.kt` and `player/screen/playback/VideoPlayerEpisodeAndExitActions.kt`.
- **Player Compose state keys, defaults, or Document file pickers**: open `player/screen/state/VideoPlayerScreenState.kt` and `VideoPlayerStateFactory.kt`.
- **Pinned portrait `ChannelPlayerSection` / `ProviderPlayerSection`**: open `player/screen/pinned/ChannelModeLayer.kt`, `ChannelPlayerSection.kt`, or `ProviderPlayerSection.kt`.
- **Online/Network/Plugin/HLS stream loading or server failover**: open `player/screen/streams/VideoPlayerOnlineAndPluginStreams.kt` and `player/screen/effects/VideoPlayerPlaybackEffects.kt`.
- **Per-video audio/subtitle track memory or subtitle file import**: open `player/screen/tracks/VideoPlayerTrackAndSubtitleMemory.kt`.
- **Surface zoom/pan, exit freeze frame, or Ambience glow**: open `player/screen/sections/VideoPlayerSurfaceLayer.kt`.
- **Brightness/volume/seek/pinch-zoom gestures, HUD pills, seekbar, or overlay panels**: open `player/overlay/VideoPlayerControlsOverlay.kt`, `VideoPlayerOverlayModels.kt`, `VideoPlayerOverlayStateFactory.kt`, `PlayerOverlayTouchGestureSurface.kt`, `PlayerOverlayControlsHud.kt`, `PlayerOverlayFeedbackHuds.kt`, `PlayerOverlayHudPills.kt`, `PlayerOverlayPanelsHost.kt`, or `PlayerScrubberBar.kt`.
- **3-dot menu items, speed, zoom, video/audio EQ, A-B loop, playlist, layout, or quality**: open `player/panels/menu/PlayerMoreMenuOverflowPanel.kt`, `PlayerSpeedAndAbLoopPanels.kt`, `PlayerVideoZoomPanel.kt`, `PlayerVideoOutputSettingsPanel.kt`, `PlayerManualVideoAdjustPanel.kt`, `PlayerAudioEqualizerPanel.kt`, `PlayerPlaylistSelectionPanel.kt`, `PlayerLayoutSelectionPanel.kt`, or `PlayerStreamAndQualityPanels.kt`.
- **Glass modal sheet side/height behavior**: open `player/panels/PlayerGlassModalSheet.kt` and `PlayerPanelGlassTokens.kt`.
- **Mini player handover or background service**: open `player/mini/VideoMiniSessionManager.kt`, `MiniVideoPlayerBar.kt`, `VideoMiniForegroundService.kt`.
- **Skip Intro/Outro button or AniSkip/IntroDB clients**: open `player/chapters/ChapterSkipButton.kt` and `IntroSkipMarkerClients.kt`.
- **Custom button placement or adding a layout control**: open `player/layout/PlayerControlLayoutModels.kt` and `ControlLayoutEditorScreen.kt`.
- **Video color filter presets**: open `player/filters/VideoFilterPresets.kt`.
- **Cast / DLNA discovery**: open `player/overlay/SystemCastPicker.kt` and `GoogleCastClient.kt`.
- **Sleep timer duration or countdown**: open `player/SleepTimerController.kt` and `player/panels/SleepTimerPanel.kt`.

## 4. Data Flow
`MainActivity` launches `VideoPlayerScreen` (`player/screen/VideoPlayerScreenHost.kt`), which creates or adopts (`VideoMiniPlayerManager`) a `ViauraPlayerController` (`player/xe/`) and mounts `VideoPlayerEngineView` + `VideoPlayerOverlay`. User actions in `VideoPlayerOverlay` or `PlayerMoreMenuPanel` call methods on `ViauraPlayerController` and persist preferences via `AppViewModel` (`settings/state/`).

## 5. Related Categories & Files
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt`, `XeVideoEngineView.kt`.
- `categories/subtitles.md`: `subtitles/panels/SubtitleSelectionPanel.kt`, `SubtitleDelayPanel.kt`, `subtitles/style/SubtitleStylePanelRoot.kt`.
- `categories/audio.md`: `audio/panels/AudioTrackSelectionPanel.kt`, `AudioDelayPanel.kt`.
- `categories/providers-and-cloudstream.md`: `providers/playback/PluginStreamResolver.kt`.
- `categories/online-music-and-video.md`: `online/recommend/VideoFeedRecommender.kt`, `online/ui/OnlineVideoFeedHolder.kt`.

## 6. Hazards
- **DO NOT MOVE OR RENAME**: `VideoMiniPlaybackService` (`com.example.player.VideoMiniPlaybackService`, registered in `AndroidManifest.xml`).
- `rememberVideoPlayerScreenState` (`player/screen/state/VideoPlayerStateFactory.kt`) holds ~177 Compose state variables and `ActivePlayerSession.currentId` disposal guards — never alter `remember`/`rememberSaveable` keys or call order.
- `PlayerControlLayoutModels.kt` is in `com.example.ui.state`, covered by ProGuard `-keep class com.example.ui.state.**`.

## 7. Zipped Parts
- Uses `viaura_*.xml` icons (`app/src/packed/viaura-icons.zip`) and `widgets/*` (`app/src/packed/widgets-src.zip`).
