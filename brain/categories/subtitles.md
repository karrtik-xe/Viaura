# Category: Subtitles Pipeline, Styles, ASS Editor, Fonts & Online Search

## 1. Purpose & Folders Covered
Provides subtitle track selection, delay control, visual styling (typography/colors/misc), native ASS/SSA per-style rewriting, SRT/VTT/TTML-to-ASS conversion, font resolution (embedded, local, Google Fonts, Go-Noto), Bazarr-style online search, and raw text editing.
Folders: `subtitles/ass/`, `subtitles/engine/`, `subtitles/fonts/`, `subtitles/online/`, `subtitles/panels/`, `subtitles/store/`, `subtitles/style/`, `subtitles/ui/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `ai/SubtitleTranslationMemory.kt` | Line-level AI translation memory | `SubtitleTranslationMemory` | 60 |
| `player/panels/shared/SubtitleGenerateProgressRing.kt` | Generate-subtitle waveform icon with spinning circular progress ring | `SubtitleGenerateProgressRing`, `SubtitleGenerateTopIconWithRing` | 120 |
| `player/panels/shared/SubtitleTranslateProgressRing.kt` | Translate icon with circular progress | `SubtitleTranslateProgressRing` | 69 |
| `subtitles/ass/AssOverrideStores.kt` | JSON stores for per-subtitle ASS style overrides and raw text edits | `AssOverridesStore`, `AssRawTextStore` | 135 |
| `subtitles/ass/AssStyleEditorContent.kt` | Expandable per-style ASS/SSA editor UI cards | `AdvancedAssStyleEditorContent` | 588 |
| `subtitles/ass/AssStyleFieldWidgets.kt` | Reusable form inputs and font pickers for ASS style editing | `AssSectionTitle`, `AssFieldRow`, `AssTextField`, `AssFontField` | 435 |
| `subtitles/ass/AssStyleModels.kt` | Data models for parsed ASS styles and overrides | `AssFields`, `AssStyleInfo`, `AssStylesDocument`, `AssSubtitleOverrides` | 302 |
| `subtitles/ass/AssStyleRewriteEngine.kt` | Rewrites `[V4+ Styles]` in ASS scripts while preserving dialogue/events | `AdvancedAssStyleEngine` | 273 |
| `subtitles/engine/AssSubtitleParser.kt` | Parses and exports ASS/SSA documents and cues | `AssParser` | 419 |
| `subtitles/engine/SubtitleConversionEngine.kt` | General SRT/VTT/SUB parser and timing utilities | `SubtitleEngine` | 670 |
| `subtitles/engine/SubtitleCueModels.kt` | Subtitle cue and format enum models | `SubtitleCue`, `SubtitleFormat` | 68 |
| `subtitles/engine/SubtitleFormatToAssConverter.kt` | Universal converter turning non-ASS subtitles into styled ASS | `UniversalSubtitleEngine` | 924 |
| `subtitles/fonts/GoogleFontsDownloader.kt` | On-demand Google Fonts catalog lookup and `.ttf` downloader | `GoogleFontsManager` | 482 |
| `subtitles/fonts/SubtitleAssFallbackRewriter.kt` | ASS/SSA script font substitution, glyph-fallback tag injection & style sanitization | `SubtitleFontManager.applyGlyphFallbackImpl`, `forceSelectedFontEverywhereImpl`, `sanitizeAssForFallbackImpl` | 445 |
| `subtitles/fonts/SubtitleEmbeddedAndTtfFontExtractor.kt` | Embedded ASS/MKV font extraction & TTF/OTF `name` table family parsing | `SubtitleFontManager.extractEmbeddedAssFontsImpl`, `extractEmbeddedMkvFontsImpl`, `extractFontNamesFromTtfBytesImpl` | 378 |
| `subtitles/fonts/SubtitleFontResolver.kt` | Core font registry, dir sync, selection, user font import/delete & phone font linking | `SubtitleFontManager` | 938 |
| `subtitles/fonts/SubtitleSystemFallbackFonts.kt` | Glyph `cmap` coverage, Android system font scanning & Go-Noto fallback matching | `SubtitleFontManager.buildSystemFallbacks`, `coverageOf`, `pickSystemFallback`, `linkFontsForEmbeddedTextImpl` | 647 |
| `subtitles/online/OnlineSubtitleSearch.kt` | Parallel online subtitle HTTP providers & zip/text archive engine | `OnlineSubtitleLanguages`, `OnlineSubtitleTitleParser`, `SubtitleEpisodeMatcher`, `OnlineSubtitleEngine` | 745 |
| `subtitles/online/OnlineSubtitleSearchUiAndState.kt` | Online subtitle search state, season lookup & Compose search/language sheets | `SubtitleSearchState`, `SubtitleSearchHeader`, `SubtitleLanguageSheet`, `OnlineSubtitleSectionContent` | 748 |
| `subtitles/generate/GeneratedSubtitleStore.kt` | Persistent per-video generated subtitle store across reopen/delete | `GeneratedSubtitleRecord`, `GeneratedSubtitleStore` | 150 |
| `subtitles/generate/TinyAsrAudioExtractor.kt` | Streaming MediaExtractor+MediaCodec anti-aliased 16 kHz mono float32 PCM | `TinyAsrAudioExtractor` | 290 |
| `subtitles/generate/TinyAsrModelCatalog.kt` | HuggingFace models.json resolver, downloader & ISO-to-tinyasr mapper | `TinyAsrCatalogEntry`, `TinyAsrLanguageOption`, `TinyAsrModelCatalog` | 562 |
| `subtitles/generate/TinyAsrNative.kt` | JNI wrapper for native tinyasr & tinylid static library | `TinyAsrNative` | 65 |
| `subtitles/generate/SubtitleSpeechEvidence.kt` | Decoded-audio evidence: pauses, cue edge timing, cue loudness, missed-speech and off-centre voice windows | `SubtitleSpeechEvidence` | 407 |
| `subtitles/generate/SubtitleTextRules.kt` | Language-aware sentence ends, joining, line wrapping, noise and repeat detection | `SubtitleTextRules` | 242 |
| `subtitles/generate/TinyAsrSrtBuilder.kt` | Word JSON to SRT cues: dialogue segmentation, recovery merge, TOP/BOTTOM layers, final validation | `TinyAsrSrtBuilder` | 684 |
| `subtitles/generate/TinyAsrSubtitleGenerator.kt` | Orchestrates progressive on-device subtitle generation & live SRT updates | `TrackGenerationStatus`, `GenerateSubtitleRequest`, `GenerateSubtitleResult`, `TinyAsrSubtitleGenerator` | 366 |
| `subtitles/panels/SubtitleDelayPanel.kt` | Subtitle sync delay adjustment sheet | `SubtitleDelayPanel` | 575 |
| `subtitles/panels/SubtitleGeneratedSection.kt` | Collapsible Generated Subtitles (N) header and track list | `SubtitleGeneratedSectionHeader`, `SubtitleGeneratedSectionList` | 174 |
| `subtitles/panels/SubtitleLocalAndOnlineSearchSection.kt` | On-device subtitle scanner & combined Device + Online subtitle search UI section | `cleanVideoTitleForSearch`, `searchLocalDeviceSubtitles`, `SubtitleSearchResultsListSection` | 579 |
| `subtitles/panels/SubtitleSelectionPanel.kt` | Primary/secondary track picker, AI translate action & local/online header tabs | `SubtitleSelectionPanel` | 860 |
| `subtitles/store/ExternalSubtitleSelectionStore.kt` | Persists uploaded external subtitles and track picks per video | `CustomSubtitlePersistenceManager` | 600 |
| `subtitles/store/SubtitleSelectionRecords.kt` | Models for saved/attached subtitle references | `AttachedSubtitleRecord`, `SavedSubtitleRef`, `VideoSubtitleSelection` | 45 |
| `subtitles/store/SubtitleSessionRecall.kt` | In-memory recall of subtitle choices across player sessions | `SubtitleSessionMemory` | 105 |
| `subtitles/style/SubtitleColorSection.kt` | 3-arc circular color picker and underline tabs (`Text`/`Border`/`Bg`/`Shadow`) | `ColorTarget`, `EnhancedColorsContent`, `ThreeArcCircularColorPickerCard` | 595 |
| `subtitles/style/SubtitleMiscAndAdvancedSections.kt` | Alignment, position, scaling, ASS override switches | `EnhancedMiscContent`, `EnhancedAdvancedContent` | 394 |
| `subtitles/style/SubtitleStylePanelRoot.kt` | Subtitle style modal panel host and accordion sections | `SubtitleStyleAccordionSection`, `SubtitleStylePanel` | 421 |
| `subtitles/style/SubtitleTrackKindChecks.kt` | Detects native ASS/SSA vs bitmap/image subtitle tracks | `isNativeAssSsaTrack`, `isImageBasedSubtitleTrack` | 133 |
| `subtitles/style/SubtitleTypographySection.kt` | Typography underline tabs (`Border`/`Background`/`Shadow`/`Font`), sliders | `TypographySubTab`, `EnhancedTypographyContent` | 811 |
| `subtitles/ui/RawSubtitleTextEditor.kt` | Live raw subtitle text editor modal content | `RawEditorDraft`, `RawSubtitleEditorContent` | 325 |
| `subtitles/ui/SubtitleFilePickerDialog.kt` | Device subtitle file tree picker with `KEY_LAST_DIR` folder memory | `STRICT_SUBTITLE_EXTENSIONS`, `SubtitleFileTreeDialog` | 762 |

## 3. Quick Answers ("If you want to change…")
- **Subtitle track list, secondary subtitle, or AI translate trigger**: open `subtitles/panels/SubtitleSelectionPanel.kt` and `SubtitleLocalAndOnlineSearchSection.kt`.
- **Online subtitle search (OpenSubtitles / Podnapisi / SubDL) or search UI**: open `subtitles/online/OnlineSubtitleSearch.kt` and `OnlineSubtitleSearchUiAndState.kt`.
- **Subtitle style panel tabs/sliders**: open `subtitles/style/SubtitleTypographySection.kt`, `SubtitleColorSection.kt`, `SubtitleMiscAndAdvancedSections.kt`, `SubtitleStylePanelRoot.kt`.
- **Per-style ASS/SSA editor or override rewriting**: open `subtitles/ass/AssStyleEditorContent.kt` and `AssStyleRewriteEngine.kt`.
- **SRT/VTT → ASS conversion styling**: open `subtitles/engine/SubtitleFormatToAssConverter.kt`.
- **Font scanning, font fallback, ASS rewriting, or Google Fonts download**: open `subtitles/fonts/SubtitleFontResolver.kt`, `SubtitleSystemFallbackFonts.kt`, `SubtitleAssFallbackRewriter.kt`, `SubtitleEmbeddedAndTtfFontExtractor.kt`, and `GoogleFontsDownloader.kt`.
- **Subtitle delay panel**: open `subtitles/panels/SubtitleDelayPanel.kt`.
- **Remembering chosen subtitle per video or attached files**: open `subtitles/store/ExternalSubtitleSelectionStore.kt` and `SubtitleSessionRecall.kt`.
- **Subtitle file explorer folder memory (`KEY_LAST_DIR`)**: open `subtitles/ui/SubtitleFilePickerDialog.kt`.
- **Raw subtitle text editing**: open `subtitles/ui/RawSubtitleTextEditor.kt`.

## 4. Data Flow
`VideoPlayerScreenHost.kt` opens `SubtitleSelectionPanel`, `SubtitleStylePanel`, or `SubtitleDelayPanel` inside `PlayerGlassModalSheet`. Track selections and style settings flow to `ViauraPlayerController` (`player/xe/XePlayerEngineController.kt`), which consults `SubtitleFontManager`, `AdvancedAssStyleEngine`, `AssParser`, and `CustomSubtitlePersistenceManager`.

## 5. Related Categories & Files
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt` (`Xe` `AssHandler` + `SubtitleView` sync).
- `categories/settings.md`: `settings/subtitles/SubtitleSettingsTab.kt`, `ai/AiSubtitleTranslator.kt`, `settings/state/PlayerSettingsModel.kt`.
- `categories/library-home-and-scan.md`: `library/mkv/MkvEbmlEngine.kt` (embedded font/subtitle extraction).

## 6. Hazards
- `subtitles/` uses mixed packages (`com.example.player`, `com.example.ui.components`, `com.example.ui.screens`, `com.example.util`). Keep exact packages (Rule R1).
- `GoNotoCurrent-Regular.ttf` fallback font is downloaded by CI into `app/src/main/assets/fonts/` (git-ignored, Rule R5).

## 6b. Large-file rules
- Large MKV safety (Xe): `AssHandler` never calls libass from the ExoPlayer loader thread. Fonts are queued (`onFontAttachment`) and added by a background thread with ONE `nativeReloadFonts` per batch; dialogue chunks are queued and fed by the render thread; `AssMatroskaExtractor` asks `wantsFontAttachment` before reading a font. Do not re-add `ass_set_fonts` to `ass_direct_add_font`, and do not take `nativeLock` in `onSubtitleSample`/`onFontAttachment`/`onTrackHeader`.
- `GoogleFontsManager.ensureForMkv` samples only the first 256 MB of the file (`extractSubtitleTrackToString(..., maxScanBytes)`); never scan a whole multi-GB video there.

## 7. Zipped Parts
- None inside `subtitles/` (uses `viaura_*.xml` icons from `app/src/packed/viaura-icons.zip`; unit test `subtitles/AssCueDurationResolveTest.kt` lives in `app/src/packed/unit-tests-src.zip`).
