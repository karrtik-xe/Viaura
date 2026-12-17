# Implementation Plan: Advanced `:xe` Video & Audio Output Engine

## Architecture & Module Boundaries
- **GPU Shaders (`player/xe/XeGlShaderPrograms.kt`, `XeAnime4kGlView.kt`, `XeVideoEngineView.kt`)**:
  - Extract GLSL shader sources and output enums (`HdrToneMapCurve`, `HdrTransferKind`, `DeinterlaceModeOpt`, `XeQualityProfile`) into `XeGlShaderPrograms.kt` (package `com.example.player`) to keep every `.kt` file well below 1,000 lines.
  - Extend `XeAnime4kGlView` with HDR PQ/HLG + BT.2020→BT.709 tone-mapping (`BT.2390`, `Mobius`, `Hable`), motion-aware edge-adaptive deinterlacing, multi-tap thresholded debanding, and dual-FBO VSync Smooth Motion blending with automatic GPU frame-time safety throttling.
  - Note on `:xe` prebuilts: prebuilt `libavcodec.so` is compiled with `--disable-everything` (subtitle decoders only), so all video/audio output enhancements run on Android Media3 + OpenGL ES 2.0 + `DefaultAudioSink` without breaking ABI compatibility or `Xe-prebuilts-v1`.
- **Engine & Passthrough Wiring (`XePlayerEngineController.kt`, `XePlayerAudioAndVideoFx.kt`, `XePlayerMediaAndStreaming.kt`, `XePlayerSmartRecovery.kt`)**:
  - Wire `setVideoOutputOptions` and `setAudioPassthrough` on `ViauraPlayerController`.
  - Detect HDR `ColorInfo`, peak luminance (`hdrStaticInfo`), FPS, and interlaced hints from `Tracks` and `VideoFrameMetadataListener`.
  - Guard `DefaultAudioSink` with `PassthroughGuardedAudioSink` (`ForwardingAudioSink`) and auto-recover via `onAudioSinkError` / `onPlayerError`.
- **UI & i18n (`VideoFilterPresets.kt`, `PlayerVideoOutputSettingsPanel.kt`, `SettingsLiquidGlassAndDecoderTabs.kt`, `lang_*.json`)**:
  - Add Smart Quality Profiles and full Video Output controls using Viaura Liquid Glass components and all 3 `lang_*.json` translation files.
