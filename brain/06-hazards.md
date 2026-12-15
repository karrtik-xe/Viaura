# 06 — Hazards (DO NOT MOVE OR RENAME)

Any symbol, class, method, or file listed here is bound by AndroidManifest, ProGuard/R8, JNI/native code, WebView JS bridges, reflection, or `.cs3` binary compatibility.

## 1. AndroidManifest.xml Entry Points (Bound to `namespace = "com.example"`)
Moving or renaming these classes or changing their `package` breaks app launch, intents, foreground services, notifications, or widgets:
- `com.example.MainActivity` (`app/AppEntryActivity.kt`)
- `com.example.QuickDownloadActivity` (`download/ui/ShareLinkQuickDownloadActivity.kt`)
- `com.example.player.AudioNotificationReceiver` (`audio/notification/AudioNotificationActionReceiver.kt`)
- `com.example.util.DownloadForegroundService` (`download/DownloadForegroundNotificationService.kt`)
- `com.example.player.AudioPlaybackService` (`audio/notification/AudioPlaybackForegroundService.kt`)
- `com.example.player.AudioMediaBrowserService` (`audio/notification/AudioMediaBrowserService.kt`)
- `com.example.player.VideoMiniPlaybackService` (`player/mini/VideoMiniForegroundService.kt`)
- `com.example.system.widgets.MusicPlayerAppWidgetProvider` (`system/widgets/MusicPlayerAppWidgetProvider.kt`)
- `com.example.system.widgets.CompactMusicWidgetProvider` (`system/widgets/CompactMusicWidgetProvider.kt`)
- `com.example.system.widgets.SlimMusicWidgetProvider` (`system/widgets/SlimMusicWidgetProvider.kt`)
- `com.example.system.widgets.ContinueWatchingAppWidgetProvider` (`system/widgets/ContinueWatchingAppWidgetProvider.kt`)

## 2. ProGuard / R8 Keep Rules (`app/proguard-rules.pro`, `app/proguard-cloudstream.pro`, `assrender/consumer-rules.pro`)
- **`io.github.assrender.**`**: JNI `NativeBridge`, `AssDirectBridge`, and `MatroskaExtractor.extractorOutput` reflection kept by `assrender/consumer-rules.pro`.
- **`com.example.util.media.PluginJsEngine$Bridge`** (`providers/runtime/ProviderJsRuntimeHost.kt`): `@JavascriptInterface` exposed to WebView as `ViauraHost` and called by `app/src/main/assets/media/provider_js_runtime.js`. Keep exact class name, inner class name `Bridge`, package `com.example.util.media`, and all `@JavascriptInterface` method names/signatures.
- **`com.example.util.media.PluginWebViewSolver$WafBridge`** (`providers/browser/HiddenWebViewChallengeSolver.kt`): `@JavascriptInterface` exposed as `ViauraWafHost`. Keep method signatures intact.
- **`com.example.ui.state.**`** (`settings/state/`, `player/layout/PlayerControlLayoutModels.kt`): kept wholesale by ProGuard.
- **`com.example.player.AudioSettings**`** & **`com.example.player.Track**`** (`audio/settings/`): kept wholesale by ProGuard.
- **`com.example.torrent.**`** (`torrent/`): libtorrent4j native/SWIG callbacks; kept wholesale by ProGuard.
- **`com.example.ytdlp.**`** (`ytdlp/`): driven by name from mpv options and child processes; kept wholesale by ProGuard.
- **`com.lagradost.**`** (`app/src/packed/cloudstream-lib.zip`): `.cs3` extensions load `MainAPI`, `MainAPIKt`, `UtilsKt`, extractors, and models by exact class & `*Kt` facade name at runtime (**Rule R4**).

## 3. Native C/C++ Code (`app/src/main/cpp/`)
- `ytdl_exec_bridge.c` compiles to `libytdl.so` (standalone `main()` executable that `dlopen`s `libpython.so` and looks up `Py_SetProgramName` / `Py_BytesMain`). No JNI `FindClass`/`GetMethodID`/`RegisterNatives` calls exist in `app/src/main/cpp/`.
- `CMakeLists.txt` also builds `libqjs.so` from CI-fetched `app/src/main/cpp/third_party/quickjs`. Never hardcode absolute paths or remove `third_party/quickjs` expectation.

## 4. Reflection Sites in Kotlin
- `download/probe/OnlineMediaProber.kt` (lines ~543, ~554): calls `getMethod("getCodec")` and `getMethod("getBitrate")` via reflection on NewPipe `VideoStream` objects.
- `online/video/YouTubeVideoStreamService.kt` (line ~249): calls `getMethod("getCommentCount")` via reflection on NewPipe `StreamInfo`.
- `settings/about/DeviceHardwareProbe.kt` (lines ~74–75): `Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)`.

## 5. Baseline Profile (`app/src/main/baseline-prof.txt`)
- Uses package wildcards (`HSPLcom/example/**;->**(**)**` and `Lcom/example/**;`). Moving files within `com.example` packages does not break it, provided `package` lines stay unchanged (Rule R1).

## 6. Fragile Shared Mutable State & Concurrency Hazards
- **`ViauraPlayerController`** (`player/xe/XePlayerEngineController.kt`):
  - Coordinates `ExoPlayer`, `AssHandler`, `Equalizer`/`LoudnessEnhancer`, and state flows across main thread and `playerScope`.
- **`HomeScreen()`** (`library/home/HomeLibraryScreen.kt`) & **`VideoPlayerScreenImpl()`** (`player/screen/VideoPlayerScreenHost.kt`):
  - ~185 and ~177 local Compose state variables respectively, interleaved with `LaunchedEffect` / `DisposableEffect` / `rememberSaveable` keys and `ActivePlayerSession.currentId` guards. State extraction MUST preserve exact `remember` / `rememberSaveable` keys and composition lifetimes.
- **Package-wide R3 Collision Hazard**:
  - `com.example.ui.components` spans `app/`, `glass/`, `audio/`, `library/`, `providers/`, `settings/`, `subtitles/`, `widgets/`, and `util/`.
  - `com.example.player` spans `player/`, `audio/`, and `subtitles/`.
  - Always check all files in the same `package` before promoting any `private` top-level helper to `internal`.
