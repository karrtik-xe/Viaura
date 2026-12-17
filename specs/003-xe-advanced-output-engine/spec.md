# Feature Specification: Advanced `:xe` Video & Audio Output Engine

**Feature Branch**: `003-xe-advanced-output-engine`  
**Created**: 2026-12-17  
**Status**: Approved

## User Scenarios & Testing

### User Story 1 — Real GPU HDR → SDR Tone Mapping, Deinterlace & Smooth Motion in `:xe` (Priority: P1)
As a Viaura user, I want the `:xe` OpenGL ES video pipeline (`XeAnime4kGlView` + `VideoPlayerEngineView`) to genuinely execute HDR → SDR tone mapping (`Auto`, `BT.2390`, `Mobius`, `Hable`, `Off`), GPU edge-adaptive deinterlacing (`Auto`, `On`, `Off`), GPU Smooth Motion frame blending, and upgraded multi-tap thresholded debanding instead of stubbing `setVideoOutputOptions`.

**Acceptance Scenarios**:
1. When an HDR10 (PQ / ST.2084) or HLG stream plays, `toneMappingControlAvailable` becomes `true`, and `XeAnime4kGlView` converts PQ/HLG + BT.2020 → BT.709 using the chosen curve (`BT.2390` in `Auto` on SDR screens or when the GL shader surface is active).
2. When `deinterlaceMode` is `ON` (or `AUTO` on MPEG-2 / interlaced streams), GPU edge-adaptive de-combing runs cleanly without softening progressive areas.
3. When `smoothMotion` is enabled on capable devices while playing < display-Hz video, `XeAnime4kGlView` blends previous and current frames at display VSync and publishes `smoothMotionActive = true`, dropping back to `RENDERMODE_WHEN_DIRTY` when paused.

### User Story 2 — Real HDMI/USB Audio Passthrough & Safe PCM Fallback (Priority: P1)
When `audioPassthrough` is enabled on a supported HDMI/eARC/USB output, `ViauraRenderersFactory` routes AC3/E-AC3/DTS/DTS-HD/TrueHD directly to `DefaultAudioSink` without DSP interception; when disabled, encoded tracks decode to PCM so Equalizer/Boost/DRC work. Any `AudioSink` / `AudioTrack` bitstream error triggers `_passthroughFailedEvents` and falls back to PCM seamlessly.

### User Story 3 — Quality Profiles & Complete Liquid Glass Output Controls (Priority: P1)
Both the in-player Video Setting sheet (`PlayerVideoOutputSettingsPanel`) and Settings → Decoder (`SettingsLiquidGlassAndDecoderTabs`) expose one-tap Smart Quality Profiles (`Anime HD`, `Cinema / 4K HDR`, `Ultra Clarity`, `Battery Saver`), HDR tone mapping, Deinterlace, Smooth Motion, and Auto Frame Rate using Viaura's Liquid Glass controls and 3-language i18n.
