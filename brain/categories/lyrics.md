# Category: Lyrics Lookup, Providers, Parsing, Translation & Karaoke UI

## 1. Purpose & Folders Covered
Handles local embedded/sidecar `.lrc` lyrics, parallel racing across 20+ online lyrics providers, LRC/TTML/karaoke parsing, keyless lyrics line translation, result caching, and the synchronized karaoke lyrics UI.
Folders: `lyrics/`, `lyrics/model/`, `lyrics/online/`, `lyrics/translation/`, `lyrics/ui/`, plus zipped `lyrics/providers/` (`app/src/packed/lyrics-providers-src.zip`).

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `lyrics/LocalLyricsSidecarReader.kt` | Extracts embedded lyrics and sidecar `.lrc` files for local tracks | `EmbeddedLyricsExtractor` | 88 |
| `lyrics/LrcTextReader.kt` | Shared LRC text parser used by UI and fetcher | `LrcParser` | 93 |
| `lyrics/LrcTimingHelpers.kt` | Enhanced-LRC timing and active-line lookup helpers | `LyricsUtils` | 259 |
| `lyrics/LyricsLookupRepository.kt` | Parallel provider race engine picking best timing kind & `fitScore` | `LyricsRepository` | 828 |
| `lyrics/LyricsLookupResults.kt` | Lyrics lookup result wrappers and source attribution | `LyricsResult`, `OnlineLyricsResult` | 81 |
| `lyrics/LyricsPreferenceStore.kt` | Lyrics provider order and display preferences store | `AudioPreferences` | 31 |
| `lyrics/LyricsSourceResultCache.kt` | Caches fetched lyrics per track and provider | `LyricsProviderCache` | 99 |
| `lyrics/LyricsToLrcConverter.kt` | Converts provider `Lyrics` models into enhanced LRC strings | `LyricsTextCodec` | 34 |
| `lyrics/LyricsWebFetcher.kt` | High-level lyrics fetcher bridging local tracks and online lookup | `LyricsFetcher` | 722 |
| `lyrics/OnlineLyricsGateway.kt` | App-facing gateway to the lyrics repository | `OnlineLyricsService` | 102 |
| `lyrics/model/LyricsDataModels.kt` | Core models for synced/word-timed lyrics | `LyricsSourceType`, `Lyrics`, `SyncedLine`, `SyncedWord` | 47 |
| `lyrics/model/LyricsSourceCatalog.kt` | Catalog and default priority of online lyrics providers | `LyricsProvider` | 132 |
| `lyrics/online/LrcLibHttpApi.kt` | Standalone LRCLIB HTTP API client | `LrcLibResponse`, `LrcLibApiService` | 116 |
| `lyrics/translation/LyricsLineTranslator.kt` | Free web Google Translate lyrics line translator | `LyricsTranslationService` | 198 |
| `lyrics/ui/KaraokeLyricsPanel.kt` | Synced/word-by-word karaoke and plain lyrics renderer | `AudioLyricsContent` | 462 |
| `lyrics/ui/LyricsFloatingSheet.kt` | Floating lyrics modal sheet wrapper | `LyricsFloatingSheet` | 91 |
| `lyrics/ui/LyricsLoadingSkeleton.kt` | Animated placeholder skeleton while providers race | `LyricsPlaceholderLines` | 57 |
| `lyrics/ui/LyricsSourcePickerDialog.kt` | Manual lyrics source selection dialog | `LyricsProviderPickerDialog` | 104 |
| `lyrics/providers/BetterLyricsSource.kt` *(in zip)* | Word-timed lyrics from BetterLyrics backend | `BetterLyricsProvider` | 47 |
| `lyrics/providers/BiniLyricsSource.kt` *(in zip)* | Apple Music TTML lyrics provider | `BiniLyricsProvider` | 98 |
| `lyrics/providers/GeniusLyricsScraper.kt` *(in zip)* | Genius.com web scraper fallback | `GeniusProvider` | 226 |
| `lyrics/providers/JioSaavnLyricsSource.kt` *(in zip)* | JioSaavn lyrics provider | `JioSaavnProvider` | 91 |
| `lyrics/providers/KuGouLyricsSource.kt` *(in zip)* | KuGou mobile endpoint line-synced lyrics | `KuGouProvider` | 189 |
| `lyrics/providers/LrcLibLyricsSource.kt` *(in zip)* | LRCLIB community lyrics provider | `LrcLibProvider` | 123 |
| `lyrics/providers/LrcRedLyricsSource.kt` *(in zip)* | lrc.red Apple Music TTML by ISRC | `LrcRedProvider` | 143 |
| `lyrics/providers/LyricsHttpClients.kt` *(in zip)* | Shared HTTP client, timeouts, and JSON helpers for providers | `lyricsJson`, `LYRICS_AGENT`, `lyricsGet` | 174 |
| `lyrics/providers/LyricsPlusSource.kt` *(in zip)* | Syllable-timed LyricsPlus provider | `LyricsPlusProvider` | 194 |
| `lyrics/providers/LyricsSourceContract.kt` *(in zip)* | Query and provider client interface contract | `TrackRef`, `LyricsFetchQuery`, `LyricsProviderClient` | 74 |
| `lyrics/providers/LyricsSourceRegistry.kt` *(in zip)* | Provider registry and race outcome model | `ProviderOutcome`, `LyricsProviderRegistry` | 111 |
| `lyrics/providers/LyricsTextParsers.kt` *(in zip)* | Synced/plain text parser and gap helpers | `MIN_GAP_MS`, `TimedLine`, `lyricsFromSynced` | 353 |
| `lyrics/providers/LyricsTrackMatching.kt` *(in zip)* | Filters mismatched titles/artists/durations | `LyricsTrackMatcher` | 70 |
| `lyrics/providers/MegalobizLyricsScraper.kt` *(in zip)* | Megalobiz LRC web scraper | `MegalobizProvider` | 42 |
| `lyrics/providers/MusixmatchLyricsSource.kt` *(in zip)* | Musixmatch web API word/line-synced provider | `MusixmatchProvider` | 427 |
| `lyrics/providers/NetEaseLyricsSource.kt` *(in zip)* | NetEase Cloud Music lyrics provider | `NetEaseProvider` | 93 |
| `lyrics/providers/PaxSenixLyricsApi.kt` *(in zip)* | PaxSenix Apple Music proxy client | `PaxSenixApi` | 362 |
| `lyrics/providers/PaxSenixLyricsSource.kt` *(in zip)* | PaxSenix route wrapper provider | `PaxSenixRoute`, `PaxSenixProvider` | 45 |
| `lyrics/providers/SimpMusicLyricsSource.kt` *(in zip)* | SimpMusic community lyrics by YouTube video ID | `SimpMusicProvider` | 72 |
| `lyrics/providers/TtmlLyricsParser.kt` *(in zip)* | Syllable-timed Apple TTML XML parser | `TtmlLyrics` | 310 |
| `lyrics/providers/UnisonLyricsSource.kt` *(in zip)* | Unison community lyrics provider | `UnisonProvider` | 81 |
| `lyrics/providers/YouTubeCaptionLyricsSource.kt` *(in zip)* | YouTube video captions lyrics provider | `YouTubeTranscriptProvider` | 97 |
| `lyrics/providers/YouTubeMusicLyricsSource.kt` *(in zip)* | YouTube Music browse lyrics provider | `YouTubeMusicLyricsProvider` | 111 |

## 3. Quick Answers ("If you want to change…")
- **Provider racing, timing priority, or `fitScore`**: open `lyrics/LyricsLookupRepository.kt`.
- **Adding or fixing a specific lyrics source**: unpack `app/src/packed/lyrics-providers-src.zip` and edit `lyrics/providers/*`.
- **Karaoke word/line highlight rendering or scrolling**: open `lyrics/ui/KaraokeLyricsPanel.kt`.
- **Local embedded or `.lrc` sidecar detection**: open `lyrics/LocalLyricsSidecarReader.kt` and `LyricsWebFetcher.kt`.
- **Lyrics translation**: open `lyrics/translation/LyricsLineTranslator.kt`.
- **Manual source picker dialog**: open `lyrics/ui/LyricsSourcePickerDialog.kt`.
- **TTML / enhanced LRC parsing**: open `lyrics/providers/TtmlLyricsParser.kt` (zip) and `lyrics/LrcTimingHelpers.kt`.
- **Lyrics disk cache**: open `lyrics/LyricsSourceResultCache.kt`.

## 4. Data Flow
`AudioPlayerFullScreen.kt` and `AudioInfoPanels.kt` render `AudioLyricsContent` (`lyrics/ui/KaraokeLyricsPanel.kt`). `AudioPlaybackManager` and `LyricsFetcher` query `OnlineLyricsService` → `LyricsRepository.raceProviders`, which executes `LyricsProviderRegistry` providers in parallel, scores matches via `LyricsTrackMatcher`, caches in `LyricsProviderCache`, and converts results with `LyricsTextCodec`.

## 5. Related Categories & Files
- `categories/audio.md`: `audio/AudioQueuePlaybackCore.kt`, `audio/ui/AudioPlayerFullScreen.kt`, `audio/ui/AudioTagAndLyricsEditors.kt`.
- `categories/library-home-and-scan.md`: `library/info/AudioInfoPanels.kt`.

## 6. Hazards
- `lyrics/` uses 5 distinct Kotlin packages (`com.example.util`, `com.example.utils.media`, `com.example.repository.lyrics`, `com.example.preferences`, `com.example.domain.lyrics`, `com.example.data.lyrics`, `com.example.data.lyrics.providers`). Never alter `package` lines (Rule R1).
- `lyrics/providers/` is packed in `app/src/packed/lyrics-providers-src.zip` and git-ignored on disk (Rule R6). Always re-zip with `cd app/src && zip -X -r packed/lyrics-providers-src.zip main/java/com/example/lyrics/providers`.

## 7. Zipped Parts
- `app/src/packed/lyrics-providers-src.zip` → unpacks to `app/src/main/java/com/example/lyrics/providers/` (23 `.kt` files listed in Section 2).
