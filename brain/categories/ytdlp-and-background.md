# Category: yt-dlp Runtime & Animated Canvas Backdrops

## 1. Purpose & Folders Covered
Manages the bundled yt-dlp + CPython 3.13 + QuickJS-NG runtime (installation, updates, persistent worker loop, URL routing) and the 15 animated canvas backdrop engines used behind Viaura's Liquid Glass UI.
Folders: `ytdlp/`, `background/`. *(For background foreground services, see `audio/notification/AudioPlaybackForegroundService.kt`, `player/mini/VideoMiniForegroundService.kt`, and `download/DownloadForegroundNotificationService.kt`.)*

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `background/AuroraBackdrop.kt` | Renders animated aurora borealis backdrop | `drawAurora` | 57 |
| `background/BackgroundAnimationSettings.kt` | Persists chosen backdrop, animation speed, and hosts `AnimatedBackground` | `BackgroundAnimationSettings`, `AnimatedBackground`, `ActiveBackground` | 231 |
| `background/BackgroundEngine.kt` | Shared backdrop palette, frame clock, and tilt sensor hooks | `BackdropPalette`, `rememberBackdropPalette`, `rememberBackdropClock`, `rememberTilt` | 413 |
| `background/BackgroundType.kt` | Enum of all backdrop styles and random rotation intervals | `BackgroundType`, `RandomInterval` | 108 |
| `background/BasicBackdrops.kt` | Geometric backdrops (circles, rings, shapes, grid) | `drawCircles`, `drawRings`, `drawShapes`, `drawGrid` | 241 |
| `background/ClickBackdrops.kt` | Interactive touch-reactive crystal shatter backdrop | `drawCrystalShatter` | 103 |
| `background/ClickBackdropsMore.kt` | Interactive comet trail, firefly swarm, and spirograph backdrops | `drawCometTrail`, `drawFireflySwarm`, `drawSpirograph` | 184 |
| `background/ClickGlassBackdrops.kt` | Interactive glass crack, elastic mesh, frost spread, wave lines | `drawGlassCrack`, `drawElasticMesh`, `drawFrostSpread`, `drawWaveLines` | 452 |
| `background/FreshBackdrops.kt` | Silk, nebula, ripples, and neon pulse backdrops | `drawSilk`, `drawNebula`, `drawRipples`, `drawNeonPulse` | 244 |
| `background/NatureBackdrops.kt` | Snow, rain, sakura, and fireflies backdrops | `drawSnow`, `drawRain`, `drawSakura`, `drawFireflies` | 268 |
| `background/NewBackdrops.kt` | Waves, meteors, embers, and hexagon backdrops | `drawWaves`, `drawMeteors`, `drawEmbers`, `drawHexagons` | 368 |
| `background/SceneBackdrops.kt` | Misty mountains, moonlit night, koi pond, drifting planets | `drawMistyMountains`, `drawMoonlitNight`, `drawKoiPond`, `drawDriftingPlanets` | 466 |
| `background/SeasonalBackdrops.kt` | Holiday backdrops (Halloween, fireworks, winter, Diwali) | `drawHalloween`, `drawFireworks`, `drawWinter`, `drawDiwali` | 528 |
| `background/SeasonalEvent.kt` | Date calculation for seasonal/festival auto-backdrops | `SeasonalEvent`, `FestivalDates` | 98 |
| `background/SkyBackdrops.kt` | Space, particles, and constellation backdrops | `drawSpace`, `drawParticles`, `drawConstellation` | 160 |
| `ytdlp/YtdlpHttpsFetcher.kt` | HTTPS helper for checking and downloading yt-dlp releases | `YtdlpFetch` | 151 |
| `ytdlp/YtdlpInstallInfoModels.kt` | Release channel and installation status models | `YtdlpReleaseChannel`, `YtdlpInstallationInfo` | 56 |
| `ytdlp/YtdlpLinkRouting.kt` | Decides which website URLs route through yt-dlp vs direct mpv | `YtdlpUrlRules` | 53 |
| `ytdlp/YtdlpPersistentWorker.kt` | Long-lived Python worker process avoiding cold-start per URL probe | `YtdlpWorkerUnavailable`, `YtdlpWorker` | 230 |
| `ytdlp/YtdlpPrefsStore.kt` | SharedPreferences store for yt-dlp channel & update state | `YtdlPref`, `YtdlPreferences` | 70 |
| `ytdlp/YtdlpRuntimeInstaller.kt` | Unpacks bundled `yt-dlp`/`python313.zip`/`cacert.pem`, runs `libytdl.so` & mpv hook | `YtdlpManager` | 859 |

## 3. Quick Answers ("If you want to change…")
- **yt-dlp installation, Python unpacking, or mpv `ytdl_hook` setup**: open `ytdlp/YtdlpRuntimeInstaller.kt`.
- **Persistent Python worker timeouts or JSON commands**: open `ytdlp/YtdlpPersistentWorker.kt` and `app/src/ytdlp/assets/ytdl/ytdlp_worker_loop.py`.
- **Which URLs get sent to yt-dlp vs played directly**: open `ytdlp/YtdlpLinkRouting.kt`.
- **Native `libytdl.so` / `libqjs.so` launcher**: open `app/src/main/cpp/ytdl_exec_bridge.c` and `app/src/main/cpp/CMakeLists.txt`.
- **Adding a new animated backdrop style**: open `background/BackgroundType.kt` and `BackgroundAnimationSettings.kt`.
- **Touch-reactive / tilt-reactive backdrop physics**: open `background/BackgroundEngine.kt` and `ClickGlassBackdrops.kt`.
- **Seasonal festival auto-backdrops**: open `background/SeasonalEvent.kt` and `SeasonalBackdrops.kt`.
- **yt-dlp release channel updates**: open `ytdlp/YtdlpHttpsFetcher.kt` and `YtdlpPrefsStore.kt`.

## 4. Data Flow
- **yt-dlp**: At startup/playback, `YtdlpManager` extracts `app/src/ytdlp/assets/ytdl/{yt-dlp,python313.zip,ytdl_env_setup.py,ytdlp_worker_loop.py}` and `cacert.pem`, sets mpv's `ytdl` hook path before `MPVLib.init()`, and answers probes from `NetworkStreamResolver` / `MediaProbe` via `YtdlpWorker` (running `libytdl.so` + `libpython.so` + `libqjs.so`).
- **Backdrops**: `HomeScreen` / `SettingsSheet` render `AnimatedBackground` (`BackgroundAnimationSettings.kt`), which reads `rememberBackdropClock`, `rememberBackdropPalette`, and `rememberTilt` (`BackgroundEngine.kt`) to draw the active `BackgroundType`.

## 5. Related Categories & Files
- `categories/network-and-media-server.md`: `network/stream/DirectStreamUrlResolver.kt`.
- `categories/download-and-torrent.md`: `download/probe/OnlineMediaProber.kt`.
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt`.
- `categories/glass-theme-ui.md`: `glass/LiquidGlassModifiers.kt`, `theme/ViauraAppTheme.kt`.

## 6. Hazards
- **ProGuard**: `com.example.ytdlp.**` is kept wholesale in `app/proguard-rules.pro`.
- **CI-Fetched Binaries (Rule R5)**: `python313.zip`, `yt-dlp`, `cacert.pem`, `libpython.so`, and `third_party/quickjs/` are fetched by `.github/workflows/build-apk.yml` and git-ignored — never commit them.
- `YtdlpManager` configures the mpv hook BEFORE `MPVLib.init()` (otherwise mpv caches an empty path).
- `enableYtdlp` switch (`app/build.gradle.kts`) disables `ytdlp` native targets and assets when `false`.

## 7. Zipped Parts
- None committed (CI fetches `python313.zip` at build time).
