# Category: Media3 ExoPlayer Engine & Xe Surface

## 1. Purpose & Folders Covered
Wraps AndroidX Media3 `ExoPlayer` playback (`:xe` `AssRenderersFactory`, `AssExtractorsFactory`, `AssHandler`, `SubtitleOverlayView` for libass ASS/SSA rendering), `SurfaceView` + `TextureView` fallback inside `AspectRatioFrameLayout`, hardware/software decoder selection, track/chapter discovery, live/online stream merging, `Equalizer` / `LoudnessEnhancer` audio FX, `ColorMatrix` video adjustments, live libass selective style overrides, PGS/`.sup` parsing, and local MKV subtitle track preloading for seek-accurate playback and instant raw/advanced editing.
Folder: `player/xe/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `player/xe/XeAnime4kGlView.kt` | GPU OpenGL ES 2.0 multi-pass Anime4K, HDR tone-mapping, deinterlace, deband & VSync Smooth Motion FBO renderer | `Anime4kMode`, `XeGlOutputConfig`, `XeAnime4kGlView` | 620 |
| `player/xe/XeGlShaderPrograms.kt` | GLSL ES 2.0 shaders (BT.2390/Mobius/Hable HDR->SDR, ELA deinterlace, multi-tap deband, CAS, Smooth Motion) & output option enums | `XeGlShaderPrograms`, `HdrToneMapCurve`, `HdrTransferKind`, `DeinterlaceModeOpt` | 350 |
| `player/xe/XeAudioDecoderSupport.kt` | Built-in FFmpeg software audio renderer wiring (`org.jellyfin.media3:media3-ffmpeg-decoder`: E-AC-3, AC-3, DTS, DTS-HD, TrueHD, ALAC, FLAC, Opus, Vorbis, AAC, MP3/MP2/MP1, AMR, G.711), `ViauraRenderersFactory`, `PassthroughGuardedAudioSink`, `ViauraStereoDownmixProcessor` & alternative audio track lookup | `ViauraRenderersFactory`, `arrangeViauraAudioRenderers`, `isFfmpegAudioFormatSupported`, `findAlternativePlayableAudioTrack`, `PassthroughGuardedAudioSink`, `ViauraStereoDownmixProcessor` | 350 |
| `player/xe/XePlayerAudioAndVideoFx.kt` | Equalizer, LoudnessEnhancer, ColorMatrix, video output options, HDR/FPS signal detection, passthrough control & decoder selection | `attachAudioEffectsSession`, `applyColorMatrixToView`, `setVideoOutputOptionsImpl`, `setAudioPassthroughImpl`, `setDecoderChoiceImpl` | 420 |
| `player/xe/XePlayerDecoderFallback.kt` | Decoder blacklist/selector, local playback recovery ladder (damaged data → in-place jump to next clean key frame via `trySkipDamagedSpot`; only then next decoder → sync MediaCodec → drop failing track) | `DecoderPolicy`, `buildViauraCodecSelector`, `tryLocalPlaybackFallback` | 234 |
| `player/xe/XePlayerEngineController.kt` | Facade class, StateFlows, locks & public API delegators | `ViauraPlayerController`, `ExternalSubtitleEntry`, `ExternalAudioEntry` | 530 |
| `player/xe/XePlayerLifecycleAndSurface.kt` | View attach, mini/PiP handover, lifecycle pause/resume, frame capture & AFR | `attachImpl`, `releaseImpl`, `captureCurrentFrameImpl`, `setAutoFrameRateImpl` | 245 |
| `player/xe/XePlayerMediaAndStreaming.kt` | ExoPlayer creation, OkHttp/fd DataSource, PassthroughGuardedAudioSink, MergingMediaSource, HLS & polling | `ensureExoPlayerCreated`, `loadVideoInternal`, `startPollingLoop` | 980 |
| `player/xe/XePlayerSmartRecovery.kt` | Smart playback recovery (stall ladder with NEXT_SYNC jumps, in-place damaged-data skip), adaptive frame-drop resolution cap & surface output restore | `SmartRecoveryState`, `installSmartPlaybackHooks`, `smartRecoveryTick`, `smartRecoverFromPlayerError`, `trySkipDamagedSpot`, `recoverVideoOutput` | 862 |
| `player/xe/XePlayerSubtitlePipeline.kt` | Xe + SubtitleView coordination, secondary PGS/`.sup` support, dual subs, raw/adv ASS & AI translate | `selectSubtitleTracksAtomicImpl`, `addExternalSubtitleImpl`, `translateSubtitleTrackImpl` | 942 |
| `player/xe/XeSubtitleStyleAndMkvHelper.kt` | Live libass style override bridge (primary & secondary), PGS `.sup` parser, image-subtitle hub, font resolver & local MKV track preloader | `pushAssStyleOverrideNow`, `pushSecondaryAssStyleOverrideNow`, `resolveSubtitleRenderFontFamily`, `preloadLocalMkvTrackAsync`, `tickImageHub` | 917 |
| `player/xe/XePlayerTrackDiscovery.kt` | ExoPlayer Tracks mapping, audio switching, chapters & cue seek | `refreshTracksAndChaptersImpl`, `setAudioTrackImpl`, `seekToChapterImpl` | 210 |
| `xe/.../ImageSubtitleStore.kt`, `xe/.../VobSubDecoder.kt` | Module `:xe`: raw PGS / VobSub packets of Matroska tracks (fed by `AssTrackOutput`, owned by `AssHandler.imageSubs`) decoded on demand into bitmap cues; independent of ExoPlayer's single text slot | `ImageSubtitleStore.cuesAt`, `VobSubDecoder.decode`, `tickImageHub` (in `XeSubtitleStyleAndMkvHelper.kt`) | 393 |
| `player/xe/XeTrackAndChapterModels.kt` | Track, online audio source, live seek range & chapter data models | `PlayerMediaTrack`, `OnlineAudioSource`, `LiveSeekRange`, `PlayerVideoChapter` | 40 |
| `player/xe/XeVideoEngineView.kt` | Hosts `AspectRatioFrameLayout`, `SurfaceView`, `TextureView`, `XeAnime4kGlView`, `AssHandler` overlays & `SubtitleView` | `VideoPlayerEngineView` | 679 |

## 3. Quick Answers ("If you want to change…")
- **Public API or `StateFlow` fields**: open `player/xe/XePlayerEngineController.kt`.
- **ExoPlayer loading, `OkHttpDataSource`, `fd://`, or polling loop**: open `player/xe/XePlayerMediaAndStreaming.kt`.
- **Decoder failures ("Decoder failed: c2.…"), decoder order or retry ladder**: open `player/xe/XePlayerDecoderFallback.kt`.
- **Audio EQ, LoudnessEnhancer, ColorMatrix filters, or SW/HW decoder choice**: open `player/xe/XePlayerAudioAndVideoFx.kt`.
- **Subtitle rendering (`Xe` vs `SubtitleView`), dual subs, or AI translation**: open `player/xe/XePlayerSubtitlePipeline.kt`.
- **Surface capture, mini/PiP handover, or Auto Frame Rate**: open `player/xe/XePlayerLifecycleAndSurface.kt` and `XeVideoEngineView.kt`.

## 4. Data Flow
`VideoPlayerScreenHost.kt` creates `ViauraPlayerController` and binds `VideoPlayerEngineView` via `controller.attach(view, scope)`. `VideoPlayerEngineView` hosts `TextureView`, `SubtitleOverlayView` (primary/secondary ASS via `AssHandler`), and Media3 `SubtitleView`. `startPollingLoop` publishes playback state into `StateFlow`s observed by Compose UI.

## 5. Related Categories & Files
- `categories/player-video.md`: `player/screen/VideoPlayerScreenHost.kt`, `player/mini/VideoMiniSessionManager.kt`, `player/smart/SmartAutoPlaybackAdvisor.kt`, `VideoFilterPresets.kt`.
- `categories/subtitles.md`: `subtitles/ass/AssStyleRewriteEngine.kt`, `subtitles/engine/SubtitleFormatToAssConverter.kt`, `subtitles/store/ExternalSubtitleSelectionStore.kt`.
- `categories/settings.md`: `ai/AiSubtitleTranslator.kt`, `settings/advanced/AdvancedEngineSettings.kt`.
- `categories/network-and-media-server.md`: `network/stream/StreamRequestHeaderOptions.kt`.

## 6. Hazards
- Corrupted-data skipping: `ResilientMatroskaExtractor` (module `:xe`, package `io.github.xe`, created by `AssExtractorsFactory`) wraps the Matroska extractor: on a parser error it resets the parser, scans to the next valid Cluster (`1F 43 B6 75`) and holds back video until a key frame. Player-side counterpart: `trySkipDamagedSpot` in `XePlayerSmartRecovery.kt` (in-place jump straight to the next key frame found with `MediaExtractor` (`nextKeyFrameMs`), growing steps only if that spot is damaged too; the video track is never switched off for damaged data). Do not blacklist decoders for damaged data.
- Keep `AssMatroskaExtractor`, `AssDirectBridge`, and `NativeBridge` protected by `xe/consumer-rules.pro` for release R8 builds.

## 7. Zipped Parts
- None (`:xe` module lives in `xe/`).
