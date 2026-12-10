<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/readme/hero-dark.svg">
    <img src=".github/readme/hero-light.svg" width="420" alt="Viaura — animated gradient play icon above the Viaura wordmark in the app's bundled font and tapered gradient line.">
  </picture>
</div>

<p align="center">
  <b>All-in-one Liquid Glass &amp; Material 3 Expressive Android media player &amp; streaming hub powered by libmpv.</b>
  <br>
  <i>No ads. No trackers. No noise. Local video, lossless music, synced lyrics, Jellyfin/Plex/Emby, LAN shares, torrents, and plugins in one calm surface.</i>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android_8.0%2B-brightgreen.svg" />
  <img src="https://img.shields.io/badge/Engine-libmpv-8A2BE2.svg" />
  <img src="https://img.shields.io/badge/License-AGPL_v3-blue.svg" />
  <img src="https://img.shields.io/badge/UI-Jetpack_Compose-4285F4.svg" />
  <img src="https://img.shields.io/github/v/release/karrtik-xe/Viaura.svg?logo=github&label=Release&cacheSeconds=3600" />
  <img src="https://img.shields.io/github/downloads/karrtik-xe/Viaura/total?logo=github&cacheSeconds=3600" />
</p>

<p align="center">
  <a href="https://github.com/karrtik-xe/Viaura/releases/latest"
  ><img src="https://img.shields.io/badge/Download-Latest_Release-24292F?style=for-the-badge&logo=github&logoColor=white" alt="Download Latest Release on GitHub" height="44" align="middle" /></a>
</p>

<p align="center">
  <a href="https://github.com/karrtik-xe/Viaura/releases?q=prerelease%3Atrue"
  ><img src="https://img.shields.io/badge/Nightly-Preview_Builds-E94B9C?style=for-the-badge&logo=githubactions&logoColor=white" alt="Nightly Preview Builds" height="32" align="middle" /></a><img
    src=".github/readme/badge-gap.svg" alt="" width="14" height="1" align="middle"
  /><a href="https://t.me/god_kartik_viaura"
  ><img src="https://img.shields.io/badge/Telegram-Join_Community-26A5E4?style=for-the-badge&logo=telegram&logoColor=white" alt="Join Viaura Telegram Community" height="32" align="middle" /></a><img
    src=".github/readme/badge-gap.svg" alt="" width="14" height="1" align="middle"
  /><a href="https://kotlinlang.org" target="_blank" rel="noopener noreferrer"
  ><img src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/built-with/kotlin/cozy.svg" alt="Built with Kotlin" height="32" align="middle" /></a>
</p>

---

## Showcase

<p align="center"><i>Real screenshots from the app. Every image is stripped of metadata.</i></p>

<div align="center">
  <img src="assets/screenshots/player/video-player-subtitles.jpg" width="100%" alt="Viaura video playback with styled ASS subtitles">
</div>

<div align="center">
  <img src="assets/screenshots/player/player-controls.jpg" width="100%" alt="Viaura player controls overlay">
</div>

<div align="center">
  <img src="assets/screenshots/player/audio-track-panel.jpg" width="49%" alt="Viaura audio track selection panel">
  <img src="assets/screenshots/player/subtitle-track-panel.jpg" width="49%" alt="Viaura dual subtitle track panel">
</div>

<div align="center">
  <img src="assets/screenshots/player/playlist-panel.jpg" width="100%" alt="Viaura in-player playlist and episode queue panel">
</div>

<div align="center">
  <img src="assets/screenshots/library/home-videos.jpg" width="32%" alt="Viaura Videos library home screen">
  <img src="assets/screenshots/music/now-playing.jpg" width="32%" alt="Viaura Music Now Playing screen">
  <img src="assets/screenshots/music/karaoke-lyrics.jpg" width="32%" alt="Viaura full-screen karaoke synced lyrics">
</div>

<div align="center">
  <img src="assets/screenshots/player/pip-mini-player.jpg" width="32%" alt="Viaura Picture-in-Picture floating player">
  <img src="assets/screenshots/settings/about-dashboard.jpg" width="32%" alt="Viaura Settings Dashboard About tab">
</div>

---

## Features

Viaura combines **libmpv** precision with a dual **Material 3 Expressive** and **Liquid Glass** interface built 100% in Jetpack Compose. Tap any category below to inspect every feature:

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/appearance-dark.svg"><img src=".github/readme/icons/appearance-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Theme, Material 3 Expressive &amp; Liquid Glass (2 UI Styles)</b></summary>

| Feature | Description |
|---|---|
| **Two Global UI Styles** | Switch anytime under **Settings → Appearance → UI Style** between **Material 3** (Material 3 Expressive segmented containers, scalloped/cookie icon badges, connected pill tab bars, morphing player toggle buttons, and M3 loading indicators) and **Original** (classic Viaura uniform rounded cards and flat headers). |
| **Dedicated Liquid Glass Engine** | Configure **15+ live optical parameters** under **Settings → Liquid glass** with a real-time preview: opacity, blur transparency, tint, refraction height &amp; amount, depth effect, chromatic aberration, vibrancy, saturation, brightness, contrast, and glowing border highlights (style, strength, width, blur), plus one-tap reset. |
| **Glass Sliders &amp; Switches** | Apply the frosted Liquid Glass look to seek bars, settings sliders, and ON/OFF switches across the entire app. |
| **Remove Card UI** | Toggle under **Settings → Appearance → Display &amp; Feel** to strip card backgrounds behind folders and videos so live animated backgrounds shine through clearly. |
| **10 Gradient App Themes + Custom Editor** | Choose from Sky-Violet-Pink (Dynamic), Sunset, Aurora, Candy, Fire, Ocean, Forest, Orchid, Lava, and Lagoon — double-tap to customize your own gradient colors. |
| **System Tone &amp; AMOLED Black** | Tint surfaces from your Android 12+ wallpaper hue (Material You) or pick a custom muted tone with the circle picker; enable pure pitch-black `#000000` **AMOLED Black Mode** in Dark or System theme. |
| **48 Live Background Animations** | **10 Interactive Click Effects** (Bubble pop, Neon pulse, Crystal shatter, Glass crack, Elastic mesh, Frost spread, Wave lines, Mirror shards, Star net, Tile flip), **9 Calm Scenes** (Misty mountains, Moonlit night, Koi pond, Drifting planets, Coral reef, Pine night aurora, Sea of clouds, Shoreline, Lotus pond), and **29 Classics** — with optional tilt parallax, auto-rotation (every launch / daily / every 3 days), and toggleable seasonal festival themes (Diwali, Holi, Halloween, New Year, Winter). |
| **Custom Viaura Typeface** | Ships with Viaura's custom bundled display font (`viaura.otf`), or toggle **Use System Font** in Appearance. |
| **Transitions &amp; Motion Scale** | Choose **Video Opening Animation** (*Default, Fade from Black, Zoom Burst, Slide Up, Cinema Bars, None*), **Player Controls Animation**, **Screen Navigation**, **Tab Navigation**, **Display Zoom**, **Haptic Feedback**, and **Global Motion Scale** (`0.25×`–`2.0×`). |
| **3 Interface Languages** | Full instant switching between **English**, **Hinglish**, and **Hindi (हिन्दी)**. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/cinema-dark.svg"><img src=".github/readme/icons/cinema-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Media Servers — Jellyfin, Plex &amp; Emby</b></summary>

| Feature | Description |
|---|---|
| **Three Native Media Server Clients** | Connect and stream directly from **Jellyfin**, **Plex**, and **Emby** servers with multi-server / multi-account management and quick switching. |
| **Jellyfin Sign-In** | Connect using **Password**, **Quick Connect** (generates an authorization code and automatically polls your server), or **API Key**. |
| **Plex PIN &amp; Auto-Discovery** | Sign in effortlessly via a **4-character Plex PIN** (`plex.tv/link`) with persistent session recovery across browser switches and automatic discovery of your owned and shared Plex servers — or connect manually with **URL + Token**. |
| **Emby Sign-In** | Authenticate with **Username &amp; Password** or **API Key** with custom server URLs. |
| **Rich Server Browser** | Branded headers with subtle shine animation, skeleton shimmer loading, **Continue Watching** carousels with progress bars, library category chips (Movies, Shows, Anime, Music), **Seasons &amp; Episodes** browser, and detail sheets with backdrops, posters, synopsis, and resolution badges. |
| **Direct Play &amp; Progress Sync** | Streams directly into libmpv with authentication headers and reports watch progress and resume positions back to your server. |
| **Optional Home Dock Tabs** | Enable **Media Servers (Jellyfin / Plex / Emby)** under **Settings → Appearance → Bottom Bar Tab Visibility** to add dedicated server tabs straight to your bottom navigation bar and reorder them as you like. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/plugins-dark.svg"><img src=".github/readme/icons/plugins-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Media Plugins — Network → Media &amp; <code>viaurax</code> Shortcut (CloudStream &amp; Vega)</b></summary>

| Feature | Description |
|---|---|
| **Quick-Test Shortcut (`viaurax`)** | Open **Network → Media**, type **`viaurax`** *(any capitalization)* into the repository input box and load it — Viaura automatically fetches the **ViauraX Curated** bundle of working **Vega** (`vega-providers`) and **CloudStream** (`.cs3`) providers (*HdHub4u, Kartoons, MX Player, VMovies, MultiStream, 4khdHub, UHDMovies, MovieBox Web, Toonstream, MovieBox, Animedubhindi*) in one step. |
| **CloudStream &amp; Vega Repositories** | Paste any **CloudStream (`.cs3`)** or **Vega** repository link, GitHub project URL, short code, or `cloudstreamrepo://` link to browse and manage multiple repositories. |
| **Parallel Installer &amp; Diagnostics** | One-tap **Install**, **Update**, and **Install All** (installs up to 3 plugins in parallel) with per-plugin status and built-in failure diagnostics. |
| **Provider Pages &amp; Discovery** | Auto-advancing Hero banner, *Continue Watching*, *Watch Later*, category rows, genre filters, and provider-wide search. |
| **Smart Server Failover &amp; Adaptive HLS** | Retries failed links, refreshes fresh server URLs from the provider, switches mirrors automatically, and adapts HLS quality based on measured speed and stalls. |
| **In-App Browser Challenges** | Automatically opens Cloudflare / DDoS-Guard checks or login walls inside Viaura's built-in WebView and retries playback with the active session cookies. |
| **Manga / Comic Reader** | Vertical-scroll reader with page prefetch, tap-to-retry, and tall-strip slicing. |

> *Third-party plugin screenshots are intentionally omitted; Viaura is strictly a player and bundles zero built-in providers or media.*

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/network-dark.svg"><img src=".github/readme/icons/network-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Network, LAN Shares (SMB / WebDAV / FTP / SFTP) &amp; Online Streaming</b></summary>

| Feature | Description |
|---|---|
| **LAN Shares (SMB, WebDAV, FTP, SFTP)** | Built-in **Network → LAN Shares** client with automatic LAN host discovery, anonymous or credential/domain sign-in, TLS option for WebDAV, folder browsing for videos/audio/subtitles, and local loopback HTTP streaming into mpv. |
| **Direct Links, M3U &amp; Archives** | Play direct `MP4 / MKV / M3U8 / MPD` links, import **M3U / M3U8** IPTV playlists, and stream media directly inside **ZIP / RAR** archives. |
| **Online Music &amp; Video Search** | API-key-free YouTube-style music &amp; video search with "Did you mean…" suggestions, adaptive *Recommended for you* feed (*Not interested* feedback), channel pages (Home, Videos, Shorts, Playlists, Posts), *Watch Later*, playlist links, and **Share-to-Viaura**. |
| **AntiDPI &amp; DNS over HTTPS** | Bypass ISP SNI/DPI blocks **without a VPN** using Viaura's local TLS + TCP-split bypass proxy alongside secure **DNS over HTTPS (DoH)** and **yt-dlp / QuickJS-NG** runtime integration. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/library-dark.svg"><img src=".github/readme/icons/library-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>File Browser, Folders, Vault &amp; Storage Cleaner</b></summary>

| Feature | Description |
|---|---|
| **Folder Cards &amp; USB OTG** | Every folder card shows total video count, total size, and detected resolution; supports internal storage, SD cards, and **USB OTG** drives. |
| **Customizable Floating Dock** | Show, hide, and reorder tabs (**Videos, Music, Recents, Playlists, Network, Downloads, Jellyfin, Plex, Emby**) under **Settings → Appearance → Bottom Bar Tab Visibility**, with swipeable main tabs. |
| **Storage &amp; Duplicate Cleaner** | Located under **Settings → Folders → Storage Cleaner**: scans local videos and audio for **exact file-hash duplicates**, **similar-title groups**, and **large / watched files** with total recoverable space calculation and safe cleanup. |
| **Tree Compression &amp; Auto-Scroll** | Single-child folder chains auto-flatten for faster navigation, and folders smoothly auto-scroll back to your last-played video. |
| **Smart Thumbnails** | Choose **Smart** (analyzes frames to pick a clear representative shot) or **Embedded + Generated** (prefers MKV cover attachments), across **4 quality tiers** (Low 120px, Medium 240px, High 480px, Maximum 720px). |
| **Badges &amp; Multi-Select** | Configurable **"NEW" badge** day threshold, folder unplayed counters, watched progress threshold, full-filename toggle, tap-thumbnail multi-select, global search, sorting, and **Dual-Pane Tablet Layout**. |
| **Private Vault &amp; Block List** | Move entire video or audio folders into a password-protected **Private Vault** (PBKDF2-hashed password + security recovery question) and restore anytime, or hide folders non-destructively via the **Block List**. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/controls-dark.svg"><img src=".github/readme/icons/controls-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Video Playback Engine &amp; Player Layout Customizer</b></summary>

| Feature | Description |
|---|---|
| **libmpv + Hardware Decoding** | Powered by `mpv-android-lib` (FFmpeg + libass) with **Smart Auto Playback**, **Force MediaCodec**, **Prefer (Auto Copy)**, and **Software CPU** decoder modes plus an in-player decoder switcher. |
| **Control Layout Customizer** | Drag-and-drop tools across **5 zones** (*Top Right, Bottom Left, Bottom Right* for landscape; *Portrait Top Bar, Portrait Bottom Bar*) under **Settings → Player Layout**. Includes **Skip Back / Skip Forward** layout buttons, Cast, Chapters, Decoder, Audio, Subtitles, Seekbar Style, Audio-Only, Lock, Rotate, Speed, Repeat, Shuffle, A-B Loop, Screenshot, Zoom, PiP, Display Mode, Flip, Mirror, Filters, Pitch, and Playlist. |
| **6 Seek Bar Styles** | **Normal** (sleek line + knob), **Standard** (rounded bar + pill divider), **Wavy** (animated sine curve), **Thick** (bold pill), **Slim** (flat continuous pill), and **Material** (Material 3 slider with stop dots and rounded glass thumb) — with ThumbFast scrub preview and buffered range indicator. |
| **Playback Precision &amp; Speed** | Frame-accurate seeking, `0.25×`–`4.0×` playback speed with audio pitch correction, **A-B Loop**, **Frame-by-Frame** stepping (1–30 frames), **50%–500% Pan &amp; Zoom**, Fit/Fill/Zoom/Full-screen modes, Vertical Flip &amp; Horizontal Mirror, and Side-by-Side dual view. |
| **PiP, Mini Player &amp; Background Play** | Floating **Picture-in-Picture** (with Auto-PiP), draggable **Video Mini Player** while browsing, **Audio-Only Background Playback**, **Sleep Timer**, **Remember Brightness**, **Autoplay After Unlock**, **Safe Area / Cutout** handling, and **Copy Timestamp** on double-tap. |
| **Screenshots** | Save frames as **PNG**, **JPG**, or **WebP** with optional subtitle burn-in, configurable quality/compression, and custom filename templates. |
| **Lock Controls &amp; Visual Polish** | Lock touch inputs with configurable lock-tap behavior, hide button backgrounds for icon-only controls, force always-dark player buttons, toggle top clock &amp; battery/network status, and show sleek glass action notifications. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/gestures-dark.svg"><img src=".github/readme/icons/gestures-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Gesture System</b></summary>

| Feature | Description |
|---|---|
| **Vertical Brightness &amp; Volume Swipes** | Swipe vertically on the left for brightness and right for volume, with **Swap Sides** option and software **Volume Boost** beyond 100% up to a configurable cap. |
| **Linear &amp; Exponential Sensitivity** | Choose **Linear (1:1 Uniform)** or **Exponential (Perceptual Curve)** response for fine-grain control at low levels. |
| **Unlinked Double-Tap &amp; Single-Tap Zones** | Independently assign actions to left, center, and right tap zones with adjustable zone width and seek duration — unlinked from custom skip buttons, with optional ripple and relative seek-time feedback. |
| **Horizontal Swipe Seek** | Scrub smoothly across the picture with live target timestamp and delta overlay. |
| **Hold for Dynamic Speed** | Press and hold anywhere to boost playback speed cleanly with an animated speed pill. |
| **Subtitle Touch Gestures** | **Pinch-to-Zoom Subtitles** to resize text, **Hold &amp; Drag Subtitles** to reposition them vertically, and **Swipe Subtitles to Seek** between dialogue lines. |
| **Pinch-to-Zoom &amp; Swipe-Up Playlist** | Pinch with two fingers to zoom/pan the video up to 500%, and swipe up from the center to open the episode/playlist queue. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/subtitles-dark.svg"><img src=".github/readme/icons/subtitles-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Subtitle System &amp; Online Subtitles</b></summary>

| Feature | Description |
|---|---|
| **Wide Format Support &amp; libass** | Renders **ASS/SSA, SRT, WebVTT, SAMI, LRC, MPL2, TTML/DFXP, STL, and MicroDVD** through pixel-perfect `libass` typesetting. |
| **Dual Subtitles** | Display **Primary** and **Secondary** subtitle tracks simultaneously with independent track selection and positioning. |
| **Online Subtitle Search &amp; Download** | Search and download matching subtitles online directly from inside the player without leaving your video. |
| **Preferred Languages &amp; Signs/Songs** | Priority-ordered language codes (e.g., `eng, hin, jpn`) with folder/video-specific scopes and **Signs &amp; Songs** priority. |
| **Comprehensive Style Panel &amp; ASS Editor** | Customize font, size, bold/italic/underline, alignment, text/border/shadow/background colors &amp; opacity, corner radius, spacing, vertical offset, **Override ASS/SSA**, plus an **Advanced ASS Style Editor** (edit every `[V4+ Styles]` field per track) and **Raw Script Editor**. |
| **Custom &amp; Embedded Fonts** | Import `.ttf` / `.otf` fonts or pick a fonts folder, auto-extract fonts embedded inside MKV/MP4 containers, and rely on bundled **Go Noto Universal** fallback glyphs to prevent missing-character boxes. |
| **MKV Manager Engine** | Built-in EBML reader/writer extracts and re-muxes subtitle tracks, chapters, and font attachments without transcoding. |
| **AI Subtitle Translation** | Translate entire subtitle tracks with your own AI API key while preserving timing and ASS styling tags, with source auto-detect and custom `.txt` prompts. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/music-dark.svg"><img src=".github/readme/icons/music-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Music Library, Audio Player, 10-Band EQ &amp; Lyrics</b></summary>

| Feature | Description |
|---|---|
| **Local &amp; Online Music Player** | Browse local audio folders with cover art and metadata, featuring a dedicated **Now Playing** screen with **Liquid Seek Bar**, shuffle, repeat, A-B loop, playback speed, favorites, share, queue swipe actions, and **Mini Audio Player**. |
| **10-Band EQ &amp; Custom Preset Saver** | Choose from **16 Built-in Equalizer Presets** (Flat, Rock, Pop, Jazz, Classical, Electronic, Bass Boost, Treble Boost, Voice Boost, Loudness, Cinema 3D, Deep Bass, Vocal Clarity, Acoustic, Hi-Fi Master, Night Dialog) or sculpt the **10-band EQ** and save/delete your own **Custom EQ Presets**. |
| **Gapless Playback &amp; Crossfade** | Seamless **Gapless Playback** and configurable **Crossfade (0–12s)** under **Settings → Audio → Gapless &amp; Crossfade**. |
| **Channel Modes, Surround &amp; Passthrough** | Auto, Auto Safe, Mono, Stereo, Reversed Stereo, Left/Right only, **Headphone Surround** (3D, Virtual Room, Crossfeed), **Volume Normalization**, **Audio Passthrough**, and pitch correction. |
| **In-Sheet Audio Tag &amp; Cover Editor** | Inspect deep audio format/sample-rate/bit-depth details and edit track tags, artwork, and lyrics right inside the **Media Info** sheet. |
| **Android Auto &amp; Car Bluetooth** | Browse your music library on **Android Auto**, car Bluetooth AVRCP displays, and Google Assistant via `AudioMediaBrowserService`. |
| **Karaoke Lyrics &amp; 12+ Providers** | Swipe up on album artwork for **word-by-word karaoke synced lyrics** with tap-to-seek, local/embedded `.lrc` reading, neighbor pre-loading, translation/transliteration, lyrics download, and parallel fetching across **12+ providers** (LRCLIB, Musixmatch, Genius, KuGou, YouTube, BetterLyrics, PaxSenix, LyricsPlus, SimpMusic, Unison, Megalobiz, LrcRed, BiniLyrics). |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/cast-dark.svg"><img src=".github/readme/icons/cast-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Chromecast &amp; DLNA Casting</b></summary>

| Feature | Description |
|---|---|
| **Google Cast v2 &amp; DLNA Discovery** | Self-contained Chromecast / Google TV and DLNA Smart TV discovery on your local Wi-Fi network without heavy Play Services boilerplate. |
| **Synchronized Remote Playback** | Cast local or network streams to your TV while keeping play, pause, and seek synchronized from your phone. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/downloads-dark.svg"><img src=".github/readme/icons/downloads-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Downloads &amp; Torrent Manager</b></summary>

| Feature | Description |
|---|---|
| **Magnet &amp; `.torrent` Downloads** | Open magnet links, info hashes, or `.torrent` files directly from the **Network** tab or external apps via `libtorrent4j`. |
| **Per-File Picker** | Inspect all files inside a torrent and select only the episodes or tracks you want. |
| **Fast Download Muxing &amp; Background Service** | Downloads run reliably in a foreground service with pause, resume, stop, cancel, and fast stream/audio-video muxing. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/upscaling-dark.svg"><img src=".github/readme/icons/upscaling-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Video Filters &amp; Skip Intro / Outro</b></summary>

| Feature | Description |
|---|---|
| **11 Real-Time Video Filter Presets** | Vivid, Warm Tone, Cool Tone, Soft Pastel, Cinematic, Dramatic, Night Mode, Nostalgic, Ghibli Style, Neon Pop, and Deep Black. |
| **Manual Color Grading &amp; Deband** | Adjust brightness, contrast, saturation, gamma, hue, color temperature, tint, sharpness, and deband live during playback. |
| **Smart Skip Intro / Outro** | Combines embedded **chapter-title keyword detection** (*OP, Opening, Intro / ED, Ending, Outro*) with online skip markers (**IntroDB, TIDB, AniSkip**), dedicated on-screen skip button, configurable **Auto-Skip**, and unlinked custom skip intervals. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/orientation-dark.svg"><img src=".github/readme/icons/orientation-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Smart Orientation, Home Widgets &amp; App Shortcuts</b></summary>

| Feature | Description |
|---|---|
| **8 Orientation Modes** | Free, Video (auto aspect ratio), Portrait, Reverse Portrait, Sensor Portrait, Landscape, Reverse Landscape, and Sensor Landscape. |
| **4 Liquid Glass Home Screen Widgets** | Pin **Continue Watching**, **Music Player**, **Compact Music** (circular artwork + controls), and **Slim Music** (with live synced lyric line) directly to your Android launcher. |
| **Static &amp; Dynamic App Shortcuts** | Long-press the Viaura app icon to jump straight into **Music**, **Search**, **Network**, or **Resume** your last-played video. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/ai-dark.svg"><img src=".github/readme/icons/ai-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>AI Integration (Bring Your Own Key)</b></summary>

| Feature | Description |
|---|---|
| **Multi-Provider BYOK Support** | Works with **Google, OpenAI, Anthropic, DeepSeek, Groq, OpenRouter, Together, OpenCode**, or any **OpenAI-compatible** custom base URL. |
| **Key Verification &amp; Model Discovery** | Validates your API key, lists accessible models, queries account balance on supported providers, and auto-selects fast/lightweight models. |
| **Android Keystore Encryption** | Keys are encrypted locally using Android Keystore — Viaura bundles no key and operates no backend server. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/privacy-dark.svg"><img src=".github/readme/icons/privacy-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Privacy &amp; Security</b></summary>

| Feature | Description |
|---|---|
| **Private Vault** | Move sensitive video or audio folders into a hidden vault protected by a **PBKDF2-hashed password** and security recovery question, and restore them anytime. |
| **Folder Block List** | Hide selected folders from the library without moving or deleting files. |
| **Zero Telemetry** | No analytics SDKs, no crash uploaders, no ad frameworks, and no proprietary backend. |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/development-dark.svg"><img src=".github/readme/icons/development-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> <b>Scripting, Config Editors, Backup &amp; Diagnostics</b></summary>

| Feature | Description |
|---|---|
| **mpv.conf &amp; input.conf Editors** | Edit `mpv.conf` (with an **mpv.conf has priority** toggle) and custom keyboard/remote `input.conf` bindings directly inside **Settings → Advanced**. |
| **Lua &amp; JavaScript Script Manager** | Add, edit, enable, disable, and manage custom `.lua` and `.js` mpv scripts at runtime. |
| **XML Backup &amp; Auto-Backup** | Export and import all preferences as XML, or pick an **Auto Backup folder** for hands-free backups. |
| **Logging, Tombstones &amp; Device Report** | Toggle verbose mpv logging, dump logs to `Downloads/Viaura`, inspect decoded native crash tombstones, and view a live **Device &amp; System Specifications** report in **Settings → About**. |
| **In-App GitHub Updater** | Checks GitHub Releases automatically (toggleable) on **Stable** or **Nightly** channels, shows release notes, verifies packages, and installs updates in-app. |

</details>

---

## Settings Map (12 Dashboard Tabs)

Open the searchable **Settings Dashboard** from the gear button to jump straight to any of the 12 tabs:

| Tab | What You Configure There |
|---|---|
| **Appearance** | Theme (Light / Dark / System), 10 Gradient Themes + Custom Editor, System Tone, **UI Style (Material 3 vs Original)**, AMOLED Black, System Font, Haptics, **Remove Card UI**, Display Zoom, **Bottom Bar Tab Visibility &amp; Order** (including Jellyfin/Plex/Emby), Live Backgrounds (48 themes + Seasonal), Transition Styles, Motion Scale, Language |
| **Liquid glass** | Master toggle, Live Glass Preview, **Glass Sliders &amp; Switches**, Optics &amp; Refraction, Color &amp; Tone, Glowing Border Highlights, One-tap Reset |
| **Player** | Resume, Autoplay Next, Repeat, Close After Playback, Precise Seeking, ThumbFast Preview, Copy Timestamp, Sleep Timer, Auto-PiP, Brightness Memory, Safe Area, Screenshots, Skip Intro/Outro |
| **Audio** | Preferred Audio Languages &amp; Scopes, Pitch Correction, Volume Normalization, Background Playback, **Gapless Playback &amp; Crossfade (0–12s)**, Channel Modes, Volume Boost Cap, **Audio Passthrough** |
| **Subtitles** | Preferred Languages &amp; Scopes, Signs &amp; Songs, Auto-load external, Override ASS, Dual Subtitles, Full Style Editor, Font Manager, AI Subtitle Translation |
| **Decoder** | Smart Auto Playback, Hardware Acceleration Mode (Force MediaCodec / Prefer Auto Copy / Software CPU), Render Engine (`libass`, Embedded Fonts, Hardware EQ) |
| **Gestures** | Brightness &amp; Volume Swipes, Swap Sides, Sensitivity Curves (Linear / Exponential), Horizontal Seek, Hold-to-Speed, Single/Double-Tap Zones, Subtitle Drag/Zoom/Seek, Lock Tap Behavior |
| **Player Layout** | **Control Layout Customizer** (5 drag-and-drop zones + Skip Back/Forward buttons), **6 Seekbar Styles**, Play-Button Position, Hide Button Backgrounds, Always-Dark Buttons, Auto-Hide Timeout, Top Clock &amp; System Bars |
| **Folders** | **Storage &amp; Duplicate Cleaner**, Private Vault, Folder Block List, Tree Path Compression, Auto-Scroll to Last Played, NEW Badge, Unplayed Counter, Watched Threshold, Smart Thumbnails &amp; Quality |
| **Network** | AntiDPI Bypass Proxy, DNS over HTTPS (DoH), yt-dlp Runtime Updates, Network Thumbnails, Download Location |
| **Advanced** | XML Export/Import, **Automatic Backup Folder**, **`mpv.conf` &amp; `input.conf` Editors**, **Lua/JS Scripts Manager**, History &amp; Cache Clearing, Verbose Logging &amp; Log Dump |
| **About** | App Version &amp; Build, **In-App Updater (Stable / Nightly)**, Live **Device &amp; System Specifications**, Telegram / GitHub Links, UPI Support |

---

## Download &amp; Installation

<p align="center">
  <a href="https://github.com/karrtik-xe/Viaura/releases/latest"><b>Stable Releases</b></a> &nbsp;·&nbsp;
  <a href="https://github.com/karrtik-xe/Viaura/releases?q=prerelease%3Atrue"><b>Preview (Nightly) Builds</b></a> &nbsp;·&nbsp;
  <a href="https://github.com/karrtik-xe/Viaura/issues"><b>Report an Issue</b></a>
</p>

1. Open the **[Releases](https://github.com/karrtik-xe/Viaura/releases)** page.
2. Download the APK matching your device architecture:
   - **`arm64-v8a`** — recommended for almost all modern Android phones and tablets
   - **`armeabi-v7a`** — older 32-bit ARM devices
   - **`x86` / `x86_64`** — emulators and Intel/AMD Android devices
   - **`universal`** — works on every supported ABI (larger file)
3. Open the APK and allow *Install unknown apps* for your browser or file manager if prompted.
4. Launch **Viaura** and grant storage / media permissions to scan your library.

**Requirements:** Android 8.0 (API 26) or newer.

> Every release is signed with the same key, so updates install seamlessly over your existing installation without losing data or settings.

---

## Updating

Open **Settings → About → Updates**. Viaura checks GitHub Releases automatically on launch (toggleable) and presents an *Update Available* sheet with full release notes:

- **Stable** — tested releases (`Viaura-v1.x_arm64-v8a.apk`)
- **Preview (Nightly)** — latest build from every push (`Viaura-v1.xbetaN_arm64-v8a.apk`, where `N` matches the GitHub Actions run number)

---

## Building from Source

Viaura is built via **GitHub Actions** (`.github/workflows/build-apk.yml`), which packages per-ABI and universal APKs on every push and release.

### Requirements

- **JDK 17**
- **Android SDK** (`compileSdk = 36`, NDK `27.3.13750724`, CMake `3.22.1`)
- **Git**

### Release Build

```bash
./gradlew :app:assembleRelease
```

Optional Gradle switches (all enabled by default):

- `-PenableCloudstream=false` — build without runtime `.cs3` plugin loading
- `-PenableUpdater=false` — build without the in-app updater and `REQUEST_INSTALL_PACKAGES`
- `-PenableYtdlp=false` — build without the bundled yt-dlp / Python native runtime

To cut signed releases in GitHub Actions, configure repository secrets `RELEASE_KEYSTORE_B64`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`.

---

## Acknowledgments &amp; Tech Stack

- **Kotlin** · **Jetpack Compose** · **Material 3 Expressive** (100% Compose UI)
- **[mpv-android-lib](https://github.com/mpv-android/mpv-android)** (`libmpv` + FFmpeg + `libass`) — core playback engine
- **NewPipeExtractor** — online music &amp; video search
- **libtorrent4j** — magnet &amp; `.torrent` downloads
- **CloudStream runtime** (GPL-3.0) &amp; **Vega providers** — plugin runtime support
- **yt-dlp** &amp; **QuickJS-NG** — online stream extraction runtime
- **Go Noto Universal** — multi-script subtitle fallback font
- **LRCLIB** &amp; partner lyrics providers
- Inspired by open-source **mpvRx**

---

## About the Developer

<table>
  <tr>
    <td width="96" align="center"><img src="assets/branding/viaura-icon.png" width="72" alt="Viaura"></td>
    <td>
      <b>GOD KARTiK</b> — creator and maintainer of Viaura.<br>
      Keeps Viaura free, ad-free, tracker-free, and actively improved with community feedback.<br><br>
      💬 <a href="https://t.me/god_kartik_viaura">Telegram Community</a> &nbsp;·&nbsp;
      🐙 <a href="https://github.com/karrtik-xe">GitHub</a> &nbsp;·&nbsp;
      🐞 <a href="https://github.com/karrtik-xe/Viaura/issues">Issues &amp; Feature Requests</a>
    </td>
  </tr>
</table>

---

## Disclaimer

Viaura is strictly a **media player**. It does **not** host, upload, distribute, or bundle any copyrighted content, streaming provider, or plugin repository. Third-party plugins and repositories are added solely at the user's discretion, and users are responsible for what they play, download, or stream and for complying with applicable local laws and terms of service. All screenshots in this README illustrate the player's own user interface only.

---

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/tips-dark.svg"><img src=".github/readme/icons/tips-light.svg" width="30" height="30" align="absmiddle" alt=""></picture> Tips &amp; Quick Guide (English / हिन्ग्लिश)

<details>
<summary><b>🇬🇧 English Tips — Get the best out of Viaura</b></summary>

- **Quick-test Network → Media plugins with `viaurax`**: Open the **Network** tab → **Media** section, type **`viaurax`** in the repository link box and load it — Viaura automatically fetches curated **Vega** &amp; **CloudStream** providers so you can install and test them right away.
- **Turn on Jellyfin / Plex / Emby tabs**: Go to **Settings → Appearance → Bottom Bar Tab Visibility** and enable **Media Servers (Jellyfin / Plex / Emby)**. For Plex, use the 4-character **Plex PIN** (`plex.tv/link`) for automatic server discovery.
- **Switch UI Style &amp; Liquid Glass**: Under **Settings → Appearance → UI Style**, switch between **Material 3** (Expressive segmented cards, scalloped icons, connected tabs) and **Original**. Enable **Remove Card UI** if you want the live animated backgrounds to show clearly behind folders, and fine-tune blur/refraction in **Settings → Liquid glass**.
- **Smooth Playback &amp; Battery**: Keep **Settings → Decoder** on **Force MediaCodec** (or **Smart Auto Playback**) and leave `mpv.conf` empty unless you need custom filters. Enable **AMOLED Black Mode** under **Appearance** on OLED displays to save battery.
- **Clean Duplicates &amp; Protect Private Folders**: Use **Settings → Folders → Storage Cleaner** to find exact-hash duplicate files, and move sensitive folders into **Private Vault** (PBKDF2 password-protected).

</details>

<details>
<summary><b>🇮🇳 हिन्ग्लिश टिप्स — आसान हिन्दुस्तानी में (Devanagari)</b></summary>

- **Network → Media में `viaurax` से प्लगइन्स टेस्ट करें**: नीचे **Network** टैब खोलें और **Media** सेक्शन में जाएँ। वहाँ लिंक बॉक्स में **`viaurax`** लिखकर लोड करें — **Vega** और **CloudStream** के चुने हुए काम करने वाले प्रोवाइडर अपने आप आ जाएंगे, जिन्हें आप एक टैप में इंस्टॉल और चेक कर सकते हैं।
- **Jellyfin, Plex या Emby सर्वर कैसे जोड़ें**: **Settings → Appearance → Bottom Bar Tab Visibility** में जाकर **Media Servers (Jellyfin / Plex / Emby)** को ऑन करें। Plex लॉगिन के लिए 4-अक्षर वाला **Plex PIN** (`plex.tv/link`) सबसे आसान है — लॉगिन करते ही आपके सर्वर खुद दिखने लगेंगे।
- **UI Style और Liquid Glass सेट करना**: **Settings → Appearance → UI Style** में जाकर आप **Material 3** (मॉडर्न सेगमेंटेड कार्ड, कुकी-शेप आइकन और कनेक्टेड टैब्स) या **Original** स्टाइल चुन सकते हैं। अगर आप चाहते हैं कि पीछे का लाइव एनीमेशन साफ दिखे, तो **Remove Card UI** ऑन करें और **Settings → Liquid glass** से ग्लास और ब्लर को अपने हिसाब से सेट करें।
- **स्मूद प्लेबैक और बैटरी बचाने के लिए**: **Settings → Decoder** में **Force MediaCodec** (या Smart Auto Playback) ही रखें और बिना जरूरत `mpv.conf` में भारी सेटिंग न डालें। अगर फोन में OLED स्क्रीन है, तो **Settings → Appearance** में **AMOLED Black Mode** ऑन कर लें।
- **डुप्लीकेट फाइलें हटाएँ और प्राइवेट फोल्डर छुपाएँ**: फोन की स्टोरेज खाली करने के लिए **Settings → Folders → Storage Cleaner** चलाएं (यह एक जैसी डुप्लीकेट फाइलों को तुरंत पकड़ लेता है) और पर्सनल फोल्डरों को सुरक्षित रखने के लिए **Private Vault** का इस्तेमाल करें।

</details>

---

## License (English / हिन्ग्लिश)

Distributed under the **GNU Affero General Public License v3.0 (AGPL-3.0-or-later)** — see the full [LICENSE](LICENSE) file for complete terms.
README icons use Google's [Material Symbols Rounded](https://github.com/google/material-design-icons), recolored on Material 3 Expressive tonal shapes for light and dark themes ([Apache 2.0 license](.github/readme/LICENSE-Material-Symbols)).

<details>
<summary><b>🇮🇳 लाइसेंस आसान हिन्ग्लिश में (License Summary in Hindustani)</b></summary>

- **ओपन-सोर्स और फ्री**: Viaura **GNU AGPL v3.0** लाइसेंस के तहत एक फ्री और ओपन-सोर्स प्रोजेक्ट है ([LICENSE](LICENSE) देखें)। आप इसे मुफ्त में इस्तेमाल कर सकते हैं, इसका कोड देख सकते हैं और इसमें सुधार कर सकते हैं।
- **शेयर करने के नियम**: अगर कोई इस ऐप के कोड में बदलाव करके अपना नया वर्ज़न या ऐप बनाता/चलाता है, तो उसे भी अपना सोर्स कोड इसी **AGPL v3.0** लाइसेंस के साथ ओपन रखना होगा और मूल क्रिएटर का क्रेडिट देना होगा।
- **कोई वारंटी नहीं**: यह सॉफ्टवेयर "जैसा है वैसा" (As-Is) दिया जाता है — यूज़र जो भी मीडिया या थर्ड-पार्टी प्लगइन इस्तेमाल करता है, उसकी जिम्मेदारी खुद यूज़र की होती है।
- **आइकन्स लाइसेंस**: इस README में इस्तेमाल किए गए सेक्शन आइकन्स Google के **Material Symbols Rounded** से लिए गए हैं, जो **Apache 2.0** लाइसेंस ([LICENSE-Material-Symbols](.github/readme/LICENSE-Material-Symbols)) के तहत आते हैं।

</details>

---

## Support

If you find Viaura useful and would like to support its development, every contribution helps keep the project alive and moving forward.

<div align="center">

### <picture><source media="(prefers-color-scheme: dark)" srcset=".github/readme/icons/coffee-dark.svg"><img src=".github/readme/icons/coffee-light.svg" width="28" height="28" align="absmiddle" alt=""></picture> Support via UPI

`kartiik.gpay@okicici`

<a href="upi://pay?pa=kartiik.gpay@okicici&pn=GOD%20KARTiK&cu=INR&tn=Support%20Viaura">
  <img src="assets/branding/upiqr-code.png" width="250" height="250" alt="Viaura UPI QR Code">
</a>

Scan with any UPI app (Google Pay, PhonePe, Paytm, BHIM) · Also available under **Settings → About**

</div>

---

## Star History

<a href="https://www.star-history.com/#karrtik-xe/Viaura&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=karrtik-xe/Viaura&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=karrtik-xe/Viaura&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=karrtik-xe/Viaura&type=date&legend=top-left" />
 </picture>
</a>
