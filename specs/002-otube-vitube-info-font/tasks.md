# Tasks: Otube/Vitube Separation, Search, Media Info Sheets, Audio Cache & Font/README

## Phase 1 — Font Conversion, Hindi Font Binding & README/Repo Metadata
- [ ] T001 Convert `Viaura.ttf` -> compact CFF `app/src/main/res/font/viaura.otf` (with Devanagari + OpenType tables) and verify `ViauraTypography` / `TranslatedTextComposable` keeps custom `viaura.otf` active for Hindi when `Use System Font` is OFF.
- [ ] T002 Verify `Viaura-README-Bundle.zip` files in working tree (without overwriting new `res/font/viaura.otf`) and prepare GitHub `karrtik-xe/Viaura` About/Description update.

## Phase 2 — Otube/Vitube Separation & Search Accuracy
- [ ] T003 Audit and enforce strict separation between Audio (`KIND_AUDIO`, `MusicTaste`, `MusicCache`) and Video (`KIND_VIDEO`, `OnlineVideoRecommender`, blocked channels).
- [ ] T004 Upgrade `OnlineMusicModels.kt`, `YouTubeMusicSearchService.kt`, and `OnlineSearchResultRanker.kt`: add `MUSIC_SONGS` filter search with safe fallback, `audioTrackScore` constants (`>= 30` filter), Audio duplicate grouping & ranking, and Video duplicate grouping / `log10(views)` / channel-search fallback / unrequested keyword penalties.

## Phase 3 — Otube & Vitube Recommendations
- [ ] T005 Upgrade `MusicRecommendationBlender.kt` (`RD<videoId>` + category/language/mood/era + artist-diverse Songs-filter + max 2 consecutive per artist + share cap + disliked channel isolation + `audioTrackScore >= 30`, preserving connected YTM bypass).
- [ ] T006 Upgrade `VideoFeedRecommender.kt`, `OnlineVideoHomePanel.kt`, and `VideoPlayerScreenHost.kt` for endless recommendations (trigger at 3–4 remaining, a/b/c/d sources, topic/category match, max 2 consecutive per channel, live/shorts/spam filter, inline loader + retry on error without clearing list, dislike blocking & completion weighting).

## Phase 4 — Online Audio Cache (250 MB LRU + 6h URL Refresh)
- [ ] T007 Upgrade `DisabledOnlineAudioCacheStub.kt` (`OnlineAudioCache`), `AudioQueuePlaybackCore.kt`, and `AppEntryActivity.kt`: persist played + next 3 tracks across restarts, 250 MB single constant LRU eviction, 6-hour & startup expired-stream-URL-only refresh without deleting `.audio` data.

## Phase 5 — Online Audio Info Sheet & Video Player Information Modal
- [ ] T008 Upgrade `MediaInformationPage.kt`, `AudioInfoPanels.kt`, `MediaInfoSectionsContent.kt`, `MediaInfoExtras.kt`, and `AudioPlayerFullScreen.kt` for Online Audio Info (`Overview`, `Audio` with `"Download"` instead of `"Extract"`, copyable direct stream URL, identical live `Lyrics` panel).
- [ ] T009 Add `"Information"` as the last item in `PlayerMoreMenuPanel.kt` three-dot menu and wire centered modal (`SubtitleTracks`-style) in `VideoPlayerScreenHost.kt` showing offline & online video sections/metadata + copyable direct link.

## Phase 6 — i18n, Verification, Documentation & GitHub Push
- [ ] T010 Add new UI strings to `lang_english.json`, `lang_hinglish.json`, `lang_hindi_devanagari.json`; update `brain.md` and `README` bundle consistency check.
- [ ] T011 Run JSON/static validations, push to `origin/main` (`karrtik-xe/Viaura`), update GitHub repo About/Description, verify GitHub Actions build passes (`gh run watch`), and deliver Devanagari summary.
