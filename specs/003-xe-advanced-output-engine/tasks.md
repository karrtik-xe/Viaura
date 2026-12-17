# Tasks: Advanced `:xe` Video & Audio Output Engine

- [x] T001 Inspect prebuilt `:xe` native flags, existing `PlayerSettingsModel`, `VideoPlayerPlaybackEffects`, `XeAnime4kGlView`, and `PlayerVideoOutputSettingsPanel`
- [x] T002 Create `player/xe/XeGlShaderPrograms.kt` with GLSL shaders (HDR BT.2390/Mobius/Hable, Deinterlace, Multi-tap Deband, CAS, Smooth Motion) and output option models
- [x] T003 Add `XeQualityProfile` presets in `player/filters/VideoFilterPresets.kt`
- [x] T004 Upgrade `XeAnime4kGlView.kt` and `XeVideoEngineView.kt` for HDR tone mapping, deinterlace, smooth motion VSync FBO blending, and adaptive GPU guard
- [x] T005 Wire `setVideoOutputOptions`, `setAudioPassthrough`, HDR/FPS signal detection, and `PassthroughGuardedAudioSink` + fallback in `XePlayerEngineController.kt`, `XePlayerAudioAndVideoFx.kt`, `XePlayerMediaAndStreaming.kt`, and `XePlayerSmartRecovery.kt`
- [x] T006 Complete Liquid Glass UI in `PlayerVideoOutputSettingsPanel.kt`, `SettingsLiquidGlassAndDecoderTabs.kt`, `SettingsSearchOverlay.kt` + update all 3 `lang_*.json` files
- [x] T007 Update `brain/` docs, `allowed_new_symbols.json`, regenerate `04-symbol-index.md`, and verify `check_structure.py` + `check_file_sizes.py` (local only, no git push)
