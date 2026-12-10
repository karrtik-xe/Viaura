# Feature Specification: Otube/Vitube Separation, Search & Recommendations, Online Media Info Sheets, Persistent Audio Cache, Devanagari OTF Font & README Bundle

**Feature Branch**: `002-otube-vitube-info-font`  
**Created**: 2026-12-10  
**Status**: Approved

## User Scenarios & Testing

### User Story 1 — Complete Otube (Audio) & Vitube (Video) Separation (Priority: P1)
As a Viaura user, my Otube (Online Audio) taste profile and Vitube (Online Video) taste profile, watch/listen history, and disliked/blocked channels stay strictly isolated so listening to songs never alters video recommendations and watching videos never alters song recommendations.

**Acceptance Scenarios**:
1. Listening to songs updates only `OnlineInterestProfile.KIND_AUDIO` and `MusicTaste`, leaving `OnlineVideoRecommender` and `OnlineInterestProfile.KIND_VIDEO` unchanged.
2. Watching videos updates only `OnlineInterestProfile.KIND_VIDEO`, `OnlineVideoRecommender`, and `VideoRecoEngine`, leaving `MusicTaste` / `MusicRecoEngine` unchanged.
3. Blocking/"not interested" a channel in Audio does not block it in Video (and vice versa).

---

### User Story 2 — Otube (Audio) Search, `audioTrackScore`, Category Radio & YTM Bypass (Priority: P1)
When searching or browsing in Otube without a connected YouTube Music account:
- Search fetches NewPipe `MUSIC_SONGS` results first (safely falling back to normal search if `MUSIC_SONGS` is missing/fails) and merges normal results, giving `MUSIC_SONGS` results a strong ranking boost.
- Duplicate songs (normalized title + artist) collapse to one winner preferring `- Topic` / official / label channel, then oldest upload date, then highest views; covers/remixes/slowed/reverb/8D/lofi/karaoke/sped up/mashup only rank lower if the user didn't ask for them in the query.
- `audioTrackScore` scores candidates: `- Topic` channel (+40), verified/known label (+20), 1:1 thumbnail where `width == height` and `> 0` (+15; ignore `-1`), duration 90–480s (+10), non-music keywords (`reaction`, `shorts`, `status`, `jukebox`, `1 hour`, `full movie`, `gameplay`, `trailer`) (-40). Audio player auto-queue / radio keeps only items with score `>= 30`.
- Recommendations use YouTube Mix (`RD<videoId>`) + same detected language/genre/mood/era category across different artists + artist-diverse Songs-filter searches, enforcing max 2 consecutive tracks per artist and capping overall artist share, excluding remix/cover duplicates of the active track, blocking disliked channels, and boosting completed tracks.
- When a YouTube Music account IS connected (and working), custom logic is bypassed and `YtmAccountClient` renders YouTube Music home/sections/mixes directly (falling back cleanly if disconnected or failing).

---

### User Story 3 — Vitube (Video) Search Accuracy & Endless Recommendations (Priority: P1)
- Search puts original/official creator/verified/VEVO/label uploads & exact title/creator matches on top, using `log10(views)` for popularity so fake view-inflated re-uploads don't jump ahead; groups duplicate uploads (official/verified -> oldest -> highest views), penalizes unrequested cover/remix/reaction/shorts/clip/"full movie", and merges top/popular videos from matching channels via channel search when missing, falling back cleanly on error.
- Video playback & feed recommendations are endless (triggering next batch when 3–4 items remain) pulling from: (a) current video related items, (b) last 2–3 watched videos' related chain, (c) same channel's latest/popular videos, and (d) keyword search on title/topic. Dedupes shown/watched items, filters unrequested shorts/live/spam, caps consecutive same-channel videos to `<= 2`, shows subtle loading indicator and retry on error without clearing the list, respects per-video blocked channels, and increases weight for completed watches.

---

### User Story 4 — Online Audio Player Information Sheet (Priority: P1)
Pressing the Information button while online audio plays opens Viaura's existing Liquid Glass Information sheet (`Overview`, `Audio`, `Lyrics`) populated with live online data:
- Artwork thumbnail, metadata (bitrate/quality, format OPUS/M4A, channels e.g. Stereo, duration, artist/channel), original song title, and tappable direct online stream URL (copyable).
- Audio section displays live stream quality and renames `"Extract"` to `"Download"` (triggering download of the online track if not yet downloaded).
- Lyrics section renders the exact live Lyrics component/state currently used on the lyrics screen.

---

### User Story 5 — Persistent Online Audio LRU Cache (250 MB) & 6-Hour URL Refresh (Priority: P1)
- `OnlineAudioCache` keeps played tracks AND next 3 upcoming tracks persisted across app restarts (stop wiping on startup).
- Enforces a single configurable constant `MAX_CACHE_BYTES = 250L * 1024 * 1024` (250 MB) with LRU eviction (least-recently-used `.audio` entries removed first).
- Tracks stream URL metadata/expiry per cached track (`urls.json` or metadata file) and refreshes ONLY expired stream URLs on app startup and every 6 hours (`URL_REFRESH_INTERVAL_MS = 6L * 3600_000L`), NEVER deleting cached `.audio` files on expiry.

---

### User Story 6 — Video Player Information Button in Three-Dot Menu (Priority: P1)
- Adds `"Information"` as the last item in the video player's three-dot menu (`PlayerMoreMenuPanel`).
- Opening it shows a **centered Liquid Glass modal** matching the Subtitle Tracks dialog style (`PlayerGlassModalSheet` / centered modal card), with the same multi-section structure (`Overview`, `Video`, `Audio`, `Subtitles`, etc.) containing thumbnail, display name, resolution/quality, codec, size, duration, and (for online/provider videos) direct copyable stream URL.

---

### User Story 7 — Devanagari OTF Font, README Bundle & GitHub Repo About/Description (Priority: P1)
- Convert the attached `Viaura.ttf` (with Devanagari glyphs + GSUB/GPOS/GDEF) into compact CFF OTF (`app/src/main/res/font/viaura.otf`), removing the old Latin-only `viaura.otf`.
- Ensure when `Use System Font` is OFF (`false`), ALL UI text including Hindi (`AppLanguage.HINDI` Devanagari) renders in `viaura.otf` (custom font) without falling back to the system font; and when `Use System Font` is ON, `FontFamily.Default` applies across the UI.
- Include the complete `Viaura-README-Bundle.zip` (`README.md`, `README.hinglish.md`, `LICENSE`, `.github/readme/**`, `assets/branding/upiqr-code.png`) WITHOUT overwriting the new Devanagari `res/font/viaura.otf`, push everything to `origin/main` (`karrtik-xe/Viaura`), and polish the GitHub repository About/Description & topics so users clearly understand Viaura's features.
