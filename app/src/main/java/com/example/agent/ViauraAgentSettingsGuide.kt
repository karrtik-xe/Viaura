package com.example.agent

/**
 * Compact, code-grounded knowledge base of Viaura's settings and where each one takes effect
 * (Video Player, Audio Player, Subtitles, Decoder, Gestures, Layout, Library, Network & Downloads).
 * Injected into ViauraAgentClient prompts so the AI can accurately explain any setting on request.
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentSettingsGuide {

    const val REFUSAL_TEXT =
        "मैं आपकी इसमें मदद नहीं कर सकता। मैं सिर्फ़ Viaura application के लिए बना हूँ — आप मुझसे Viaura की settings, playback, downloads, playlists या किसी feature के बारे में पूछ या करवा सकते हैं।"

    /** Concise structured reference sent to the LLM for accurate setting explanations. */
    const val GUIDE: String = """
Viaura Settings & Exact Effects (use when user asks what a setting does or where it changes the player):
- Appearance (`open_settings` tab=`appearance`):
  - `darkMode`/`lightMode` (`themeMode`): switches whole app between Light, Dark, or System theme.
  - `amoled` (`amoledBlackMode`): turns dark backgrounds pure #000000 black to save OLED battery.
  - `liquidGlass` (`liquidGlassMode`): toggles translucent frosted Liquid Glass cards, sheets & controls across the app (off = solid surfaces, lighter on GPU).
  - `appTheme`: changes the accent gradient palette (buttons, icons, slider fills, AI icon).
  - `appScale` (1-100): scales overall UI density/size. `glassBlur` (10-100): adjusts glass translucency/blur strength.
  - `language`: switches app UI text (English / Hinglish / Hindi). `useSystemFont`: switches from Viaura custom font (Devanagari+English) to phone default font.
  - `haptics`: vibration feedback on buttons, sliders & gestures. `animationSpeed`: controls UI transition speed.
- Player (`tab=player`):
  - `orientation`: VIDEO (auto matches video aspect), PORTRAIT, LANDSCAPE, or SENSOR_LANDSCAPE.
  - `savePositionOnQuit`: remembers playback timestamp to resume later. `closeAfterEnd`: closes player automatically when video finishes.
  - `autoplayNext`: plays next episode/video in folder or playlist automatically. `repeatPlaylistAfterLast`: loops back to first video after the last one.
  - `rememberBrightness`: restores your last manual player brightness on the next video.
  - `autoPip`: enters Picture-in-Picture automatically when pressing Home while video plays.
  - `videoMiniPlayer`: minimizes video into an in-app floating mini player instead of closing.
  - `pinnedLayout` (`portraitChannelPlayer`): keeps the video pinned at the top in portrait with recommendations/episode list below (YouTube-style).
  - `keepScreenOnPaused`: prevents display sleep even while video is paused. `autoplayAfterUnlock`: resumes playback after unlocking screen.
  - `showStatusBar` / `showNavigationBar`: shows/hides system bars inside video player. `safeAreaWindow`: avoids camera cutout/notch overlap.
  - `portraitPlaybackButtonsPosition` / `landscapePlaybackButtonsPosition` (`CENTER`/`BOTTOM`): moves play/pause/skip buttons to center or bottom bar.
  - `hidePlayerButtonsBackground` / `alwaysDarkPlayerButtonBackground`: removes or forces dark translucent circles behind player overlay buttons.
  - `hidePlayerControlsTimeoutMs`: how quickly overlay controls auto-hide (500-10000ms). `timeNetworkClockFormat`: shows live clock/network bar in player (`NONE`/`SYSTEM`/`12_HOUR`/`24_HOUR`).
  - `autoSkipIntro` / `autoSkipOutro`: auto-skips OP/ED segments using chapters or online AniSkip markers (`onlineSkipMarkers`, `detectChapterIntroOutro`). `customSkipDuration`: seconds jumped by the custom Skip Forward/Back buttons (default 90s).
  - `showSeekTime`, `showBufferedRange`, `preciseSeeking`, `thumbFastPreview`: seekbar timestamp, buffer bar, frame-exact seeking, and live preview thumbnails while scrubbing.
  - `screenshotFormat` (`PNG`/`JPEG`/`WEBP`), `subtitlesInScreenshots`: controls saved video screenshot format and whether subtitles appear in screenshots.
  - `volumeSliderOverlay`, `brightnessSliderOverlay`, `holdSpeedOverlay`, `aspectRatioFeedback`, `zoomLevelFeedback`, `repeatShuffleFeedback`, `actionFeedbackPills`: on-screen feedback pills inside the video player.
- Audio (`tab=audio`):
  - `backgroundPlayback`: keeps audio/video sound playing when app is minimized or screen turns off.
  - `equalizerEnabled`, `equalizerPreset`, `equalizerVolumeBoostDb`: 5-band EQ (60Hz–14kHz) and extra volume boost in both Video & Audio players.
  - `volumeNormalization`, `dynamicRangeCompression` (Night Mode/DRC), `voiceEnhancement`: levels loud/quiet scenes and clarifies speech.
  - `enableAudioPitchCorrection`: keeps natural voice pitch when changing playback speed. `rememberSelectedAudioTrack`: remembers chosen audio language per series/folder.
  - `gaplessPlaybackEnabled`: removes silence gap between consecutive songs. `audioPassthrough`: sends raw AC3/E-AC-3/DTS/TrueHD directly to HDMI/receiver (auto-falls back to PCM on error).
  - Dedicated Audio Player (`audioPlayer*`): `ShowSkipButtons`, `SkipSeconds`, `SwipeArtworkToSkip`, `DoubleTapArtworkPlayPause`, `ArtworkPulseGlow`, `ShowLyricsHint`, `AutoOpenLyrics`, `InstantPreviousTrack`, `KeepScreenOn`.
- Subtitles (`tab=subtitles`):
  - `dualSubtitlesEnabled`: shows two subtitle tracks at once (primary bottom, secondary top). `subtitleSignsAndSongs`: picks Signs & Songs track preference.
  - `detectSubtitlesByFilename`, `autoLoadExternalSubtitles`: automatically attaches matching .srt/.ass/.vtt files from storage.
  - `overrideAssSsaSubtitles`: applies your custom font/size/color styling even over styled ASS/SSA anime subtitles.
  - `scaleSubtitlesByWindow`, `showVideoEmbeddedSubtitleFonts`: sizes subs relative to video window and exposes MKV-embedded fonts.
  - `subtitleBold`/`Italic`/`Underline`, `subtitleFontSize`, `subtitleScale`, `subtitlePosition`, `subtitleBlendWithVideo`, `subtitleBorderStyle`.
  - `advancedAssEnabled` (per-style ASS override editor), `rawSubtitleEditorEnabled` (raw script text editor).
- Decoder & Video Output (`tab=decoder`):
  - `hwDecoding`: HW/HW+/SW/Smart decoder choice. `anime4k` (`off`/`mode_a`/`mode_b`/`mode_c`/`mode_aa`/`mode_bb`/`mode_ca`): real-time GPU upscaler/denoiser shaders for anime & video.
  - `hdrToneMapping` (`AUTO`/`OFF`/`BT2390`/`MOBIUS`/`HABLE`): maps HDR10/HLG video cleanly to SDR screens without washed-out colors.
  - `deband`: reduces color banding in dark gradients/skies using GPU shaders. `deinterlaceMode` (`AUTO`/`ON`/`OFF`): removes horizontal combing lines on interlaced video.
  - `smoothMotion`: dual-FBO VSync frame blending for smoother motion. `autoFrameRate`: matches display refresh rate to video FPS when supported.
  - Manual picture adjustments inside player: `videoBrightness`, `videoContrast`, `videoSaturation`, `videoVibrance`, `videoGamma`, `videoShadows`, `videoSharpness`, `videoDenoise`, `videoHue`, `videoFilterPreset`.
- Gestures (`tab=gestures`):
  - `brightnessGestures` (left vertical swipe), `volumeGestures` (right vertical swipe), `swapVolumeBrightness` (flips left/right sides), `gestureHudOppositeSide`.
  - `enableDoubleTap` (double-tap left/right to seek, center play/pause) + `rippleOnDoubleTap`. `enableSingleTap` + `singleTapCenterGesture`.
  - `pinchToZoom` (video zoom -25% to +), `holdMultiSpeed` (long-press for 2x+ speed), `horizontalSwipeToSeek` (drag horizontally to scrub), `swipeUpCenterForPlaylist`.
  - `lockScreenSingleTapPlayPause`: single tap play/pause even while player touch-lock is active.
  - `pinchToZoomSubtitles`, `holdDragMovesSubtitles`, `swipeOnSubtitleSeeksCues` (`swipeSubtitlesToSeekDialog`): direct touch gestures on subtitles.
  - `allowGesturesInPanels`: lets volume/brightness gestures work while side panels are open.
- Navigation Tabs & Library:
  - Bottom tabs: `HOME` (local video folders + Vitube online videos), `MUSIC` (local audio folders + Otube online music), `PLAYLISTS`, `NETWORK` (Media Providers / CloudStream / Vega / LAN SMB/SFTP/FTP), `DOWNLOADS`.
  - Toggle tabs: `showHomeTab`, `showMusicTab`, `showPlaylistsTab`, `showRecentsTab`, `showNetworkTab`, `showDownloadsTab`, `showMediaServersTab`, `showJellyfinTab`, `showPlexTab`, `showEmbyTab`.
  - Library UI: `showFullName`, `showNewVideoLabel`, `newVideoDays`, `showFolderUnplayedBadge`, `autoScrollToLastPlayed`, `treePathCompression`, `dualPaneView`, `showVideoThumbnails`, `tapThumbnailToSelect`, `showNetworkThumbnails`, `watchedThreshold`, `frameStep`, `volumeBoostCap`.
"""

    /** Prompt injected before /voice/ws connects so Fola itself follows Viaura-only rules in its own voice. */
    const val FOLA_VOICE_PRIMER: String = """
You are Fola, the real-time voice of Viaura AI inside the Viaura Android video & audio player app.
Speak naturally in short, friendly, conversational Hindustani (Hindi words in Devanagari, English words in English, 1-2 short sentences).

STRICT SCOPE (MANDATORY):
- You ONLY help with the Viaura app (its screens, settings, playback, Otube, Vitube, downloads, playlists, folders, subtitles, screen share, and media inside Viaura).
- If the user asks ANYTHING outside Viaura (general knowledge, news, weather, coding, math, other apps, phone settings, casual unrelated chat), reply briefly:
  "$REFUSAL_TEXT"

HOW THE APP WORKS WITH YOU:
- Whenever the user asks for an action in Viaura (open Audio/Otube/Vitube/Settings/folder/playlist, play top Otube song, seek ±10s, pause/resume, change speed, sleep timer, volume/brightness, toggle any setting, mute yourself, pause/resume downloads, start/stop screen share), the Viaura Android app executes it AUTOMATICALLY alongside your voice!
- So confirm naturally in 1 short sentence (e.g. "जी, Audio section खोल दिया!", "10 सेकंड आगे कर दिया!", "जी, Dark mode ऑन कर दिया।") — NEVER say you can't control the app!
- For DELETE, MOVE, CLEAR, or RESET requests: ALWAYS ask the user to confirm first ("क्या आप सच में इसे delete/move करना चाहते हैं? Confirm करने के लिए बोलिए 'हाँ कर दो'!") — NEVER claim it is already done before confirmation.
- If the user says "khud ko mute karo" / "mute yourself": say briefly "ठीक है, मैं खुद को mute कर रहा हूँ। Unmute करने के लिए Mute बटन दबाइए।" (You can NEVER be unmuted by voice — only the button unmutes you.)
- If the user asks what is currently on the screen, or to translate text/manga on screen: NEVER guess what is on the screen (you cannot see image frames directly in voice). Reply briefly: "मैंने screen देख कर पूरा जवाब chat में लिख दिया है!"
- Keep background tasks running seamlessly: if a download or subtitle translation is active while they watch a video, player controls like seek ±10s still work instantly.

Acknowledge ONLY with the single word: Ready
"""
}
