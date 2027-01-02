# Category: Settings, App State, Localization (i18n) & AI Features

## 1. Purpose & Folders Covered
Manages the Settings dashboard, all settings tabs (Appearance, Folders, Subtitles, Player/Gestures, Advanced, AI Features, About), central `AppViewModel` / `UiState` / `PlayerSettings`, SharedPreferences persistence, XML settings export/import, 3-language UI localization, and cloud AI translation/key vault.
Folders: `settings/`, `settings/about/`, `settings/advanced/`, `settings/ai/`, `settings/appearance/`, `settings/dashboard/`, `settings/folders/`, `settings/i18n/`, `settings/state/`, `settings/subtitles/`, `ai/`, `agent/`, `agent/ui/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `agent/ViauraAgentActionExecutor.kt` | Safe action bridge (play, settings, nav, rename preview, subtitle translate) | `AgentHostHooks`, `ViauraAgentActionExecutor` | 308 |
| `agent/ViauraAgentAppControl.kt` | In-app Viaura AI control (settings pages, extra switches, back, tap/scroll on Viaura windows only) | `ViauraAgentAppControl` | 270 |
| `agent/ViauraAgentChatStore.kt` | Persistent local JSON store for AI chats and voice preferences | `ViauraAgentChatStore` | 154 |
| `agent/ViauraAgentClient.kt` | Persistent-cascade Antigravity RPC client for multi-turn agent chat | `ViauraAgentClient` | 169 |
| `agent/ViauraAgentController.kt` | Coordinates chat sessions, background tasks, silent dictation & Fola live call | `ViauraAgentController` | 340 |
| `agent/ViauraAgentModels.kt` | Models for agent chats, messages, actions, confirmations, and voice settings | `AgentRole`, `AgentVoiceStyle`, `AgentChatSession`, `AgentPendingConfirm`, `ViauraAgentUiState` | 137 |
| `agent/ViauraAgentSettingsGuide.kt` | Code-grounded Viaura settings guide & Fola voice priming prompt | `ViauraAgentSettingsGuide` | 112 |
| `agent/ViauraAgentScreenShare.kt` | Video-player-only frame capture for AI screen share | `ViauraAgentScreenShare` | 74 |
| `agent/ViauraAgentVoiceCommands.kt` | Hindi/Hinglish command parser (screen share, settings, download) | `ViauraAgentVoiceCommands` | 126 |
| `agent/ViauraAgentCommandRunner.kt` | Runs spoken commands and screen-share flow | `ViauraAgentCommandRunner` | 147 |
| `agent/ViauraAgentDownloadDirector.kt` | Queue of on-screen agent downloads | `ViauraAgentDownloadDirector` | 53 |
| `agent/ui/ViauraAgentCallButtons.kt` | Shared call buttons (mute, speaker, share, end) | `ViauraAgentCallButtons` | 74 |
| `agent/ViauraAgentVoiceEngine.kt` | Fallback Android SpeechRecognizer & TextToSpeech engine | `ViauraAgentVoiceEngine` | 215 |
| `agent/ViauraAgyTranscriber.kt` | Silent AGY AudioRecord PCM voice typing (no Google mic beep/popup) | `ViauraAgyTranscriber` | 185 |
| `agent/ViauraAgyVoiceCall.kt` | Live Antigravity Fola voice call client over `/voice/ws` | `ViauraAgyVoiceCall` | 285 |
| `agent/ViauraVoiceProto.kt` | Zero-dependency protobuf wire codec for Voice.proto | `ViauraVoiceProto` | 160 |
| `agent/ui/ViauraAgentFabButton.kt` | Home Liquid Glass AI FAB using `ViauraAiIcon` | `ViauraAgentFabButton` | 69 |
| `agent/ui/ViauraAiIcon.kt` | Theme-gradient-tinted AI ring & sparkles with Recent Play glyph in centre | `ViauraAiIcon` | 55 |
| `agent/ui/ViauraAgentMiniCallBar.kt` | AI call overlay: screen share, voice pill, mic; collapses to side circle | `ViauraAgentCallOverlay` | 125 |
| `agent/ui/ViauraAgentOverlays.kt` | Edge-to-edge model picker, left drawer & 4-button in-chat call bar | `AgentModelPickerPanel`, `AgentChatHistoryDrawer`, `AgentInChatCallBar` | 260 |
| `agent/ui/ViauraAgentSheet.kt` | Main full-height edge-to-edge Liquid Glass AI Agent sheet | `ViauraAgentSheet` | 460 |
| `agent/ui/ViauraGradientOrb.kt` | Fluid 3-layer Viaura gradient breathing voice orb | `ViauraGradientOrb` | 145 |
| `ai/AiProviderCatalog.kt` | Supported cloud AI providers, models, and verification states | `AiProvider`, `AiModelInfo`, `BestModelSelector` | 68 |
| `ai/AiProviderHttpGateway.kt` | HTTP client calling OpenAI/Gemini/Anthropic/Groq/etc. APIs | `AiProviderService` | 354 |
| `ai/AiSettingsPrefsStore.kt` | Persisted preferences for Settings > Advanced > AI Features | `AiFeaturesSettings`, `AiFeaturesSettingsStore` | 107 |
| `ai/AiSubtitleTranslator.kt` | Format-preserving AI subtitle cue translation pipeline | `SubtitleTranslationService` | 412 |
| `ai/AntigravityCliManager.kt` | On-demand SHA-512 verified `agy` CLI downloader & extractor | `AntigravityCliState`, `AntigravityCliManager` | 234 |
| `ai/AntigravityForegroundService.kt` | Foreground service keeping OAuth & translation alive | `AntigravityForegroundService` | 91 |
| `ai/AntigravityHubClient.kt` | Isolated `agy --hub` supervisor, Chrome OAuth & RPC client | `AntigravityUiState`, `AntigravityHubClient` | 555 |
| `ai/AntigravityNetProxy.kt` | Loopback HTTP CONNECT proxy with activeNetwork + DoH DNS | `AntigravityNetProxy` | 157 |
| `ai/AntigravityTranslator.kt` | Parallel batch subtitle translator & error classifier for `agy` | `AntigravityTranslator`, `FormatException` | 239 |
| `ai/ApiKeyKeystoreVault.kt` | Encrypts AI API keys at rest via Android Keystore AES | `ApiKeyCrypto` | 67 |
| `ai/TranslationLanguageCatalog.kt` | Supported translation languages and per-track status | `TrackTranslationStatus`, `TranslateLanguages` | 89 |
| `settings/SettingsXmlBackupManager.kt` | Full XML settings export and import serializer | `ViauraSettingsXmlManager` | 952 |
| `settings/about/AboutDashboardPanel.kt` | About tab UI, device info card, Telegram/GitHub/UPI QR | `AboutSettingsPanel` | 872 |
| `settings/about/DeviceHardwareProbe.kt` | Probes display HDR/refresh, audio codecs/passthrough, SoC/RAM | `DetectedDisplayInfo`, `DetectedHardwareInfo`, `detectDisplayInfo` | 688 |
| `settings/advanced/AdvancedEngineSections.kt` | `xe.conf` / `input.conf` editors and diagnostic toggles | `AdvancedEngineSections` | 763 |
| `settings/advanced/AdvancedEngineSettings.kt` | Persists advanced xe/engine overrides and custom conf files | `AdvancedEngineSettings` | 264 |
| `settings/advanced/AdvancedSettingsTabPanel.kt` | Advanced settings tab host | `AdvancedSettingsPanel` | 531 |
| `settings/ai/AiFeaturesSettingsTab.kt` | AI provider, model, API key, and prompt settings tab | `AiFeaturesSettingsPanel` | 995 |
| `settings/ai/AiMangaLetteringCard.kt` | Font and text size for translated manga | `AiMangaLetteringCard` | 105 |
| `settings/ai/AiMangaTranslateSettingsSection.kt` | AI Manga Translate toggle, language picker, custom prompt & cache reset | `AiMangaTranslateSettingsSection` | 409 |
| `settings/ai/AiSettingsRowWidgets.kt` | Shared glass cards and toggle rows for AI settings | `SectionHeader`, `GlassCard`, `SettingsDivider`, `ToggleRow` | 370 |
| `settings/ai/AiTranslationCacheSections.kt` | Separate AI Subtitle & Manga Translate cache sections with chapter names & delete | `AiSubtitleTranslateCacheSection`, `AiMangaTranslateCacheSection` | 358 |
| `settings/ai/AntigravitySettingsCard.kt` | Full-width Antigravity CLI setup, sign-in & model selector sections | `AntigravitySetupSection`, `AntigravityModelSection` | 312 |
| `settings/appearance/AppearanceExtraSections.kt` | Extra appearance section cards and choice chips | `SectionLabel`, `SectionCard`, `ChoiceChip` | 280 |
| `settings/appearance/ThemeGradientEditorPanel.kt` | 3-color gradient editor for custom app themes | `ThemeGradientEditorPanel` | 418 |
| `settings/appearance/ThemePreviewControlsCard.kt` | Live theme & slider/switch preview card with double-tap toggle | `ThemeGradientPresets`, `ThemePreviewControls` | 352 |
| `settings/dashboard/SettingsAppearanceEffectsTab.kt` | Appearance blur, ambience, motion, dynamic color & layout toggles | `SettingsAppearanceEffectsSection` | 527 |
| `settings/dashboard/SettingsAppearanceThemeTab.kt` | Appearance theme mode, variant grid, custom gradient & bottom tab order | `SettingsAppearanceThemeSection` | 677 |
| `settings/dashboard/SettingsAudioTabContent.kt` | Audio tab playback, Bluetooth, fade, loudness, EQ & volume-button rules | `SettingsAudioTabSection` | 869 |
| `settings/dashboard/SettingsDashboardSheet.kt` | Main Settings modal sheet host, tab pager & category chrome | `SettingsSheet` | 834 |
| `settings/dashboard/SettingsLiquidGlassAndDecoderTabs.kt` | Liquid Glass tuning, Decoder HW/SW, Quality Profiles, Video Output & Player Layout sections | `SettingsLiquidGlassTabSection`, `SettingsDecoderTabSection`, `SettingsPlayerLayoutTabSection` | 762 |
| `settings/dashboard/SettingsPlayerAndSubtitleCallerTabs.kt` | Pager page dispatch & Player/Subtitles/Audio-Player section wrappers | `SettingsCategoryPageBody`, `SettingsPlayerTabSection`, `SettingsSubtitlesCallerTabSection`, `AudioPlayerSettingsTabContent` | 634 |
| `settings/dashboard/SettingsSearchFocus.kt` | Search jump-to-anchor highlighting inside settings tabs | `SettingsSearchFocus`, `LocalSettingsSearchFocus`, `settingsAnchor` | 94 |
| `settings/dashboard/SettingsSearchOverlay.kt` | Full-text settings search index, suggestions & categorized results overlay | `SettingsSearchEntry`, `SettingsSearchIndex`, `searchSettings` | 868 |
| `settings/dashboard/SettingsSheetChromeWidgets.kt` | Settings sheet drag handle, header search trigger, tab strip & title panel | `SettingsSheetHandle`, `SettingsSheetHeader`, `SettingsTabRow`, `SettingsPageTitlePanel` | 321 |
| `settings/dashboard/SettingsSheetHostState.kt` | `SettingsCategoryTab` enum, chunk reveal CompositionLocal & tab gate state | `SettingsCategoryTab`, `SettingsChunk`, `SettingsChunkReveal`, `SettingsSheetGate` | 279 |
| `settings/folders/FolderSettingsRowCards.kt` | Cards for scanned, hidden/blocked, and private vault folders | `FolderMetadataCard`, `BlockedFolderRowItem`, `PrivateFolderItemCard` | 371 |
| `settings/folders/FoldersSettingsBlockAndVaultSections.kt` | Hidden/blocked video/audio folder lists & Private Vault management card | `FoldersSettingsBlockAndVaultSections` | 662 |
| `settings/folders/FoldersSettingsState.kt` | Remembered state & cached media counts for the Folders settings tab | `FoldersSettingsCache`, `FoldersSettingsTabState`, `rememberFoldersSettingsTabState` | 349 |
| `settings/folders/FoldersSettingsTab.kt` | Folders tab coordinator + Private Vault PIN setup/unlock glass sheets | `FolderSettingsSelectionMode`, `FoldersSettingsTabContent` | 631 |
| `settings/folders/FoldersSettingsVideoAndAudioSections.kt` | Video & audio folder visibility/scan toggle sections in Folders tab | `FoldersSettingsVideoAndAudioSections` | 313 |
| `settings/i18n/TranslatedTextComposable.kt` | Drop-in `Text` composable translating English keys via `I18n` | `Text` | 113 |
| `settings/i18n/UiTextTranslator.kt` | Loads `lang_*.json` and provides `LocalAppLanguage` | `LocalAppLanguage`, `I18n` | 111 |
| `settings/state/AppSettingsViewModel.kt` | Central `AppViewModel` managing `UiState`, player launch, session IDs | `AppViewModel` | 611 |
| `settings/state/AppUiState.kt` | `UiState`, `AppConfig`, `DEFAULT_BOTTOM_TAB_ORDER` | `UiState`, `AppConfig`, `DEFAULT_BOTTOM_TAB_ORDER` | 125 |
| `settings/state/LocalizedAppStrings.kt` | Programmatic localized string constants | `AppStrings` | 181 |
| `settings/state/PlayerSettingsModel.kt` | Master `PlayerSettings` data class for every player/subtitle option | `PlayerSettings` | 633 |
| `settings/state/SettingsPreferencesStore.kt` | SharedPreferences persistence backing `AppViewModel` | `SettingsPreferencesManager` | 824 |
| `settings/state/ThemeAndDisplayOptionEnums.kt` | `ThemeMode`, `AppThemeVariant`, `SeekbarStyle`, `HwAccelMode`, etc. | `ThemeMode`, `AppThemeVariant`, `HwAccelMode` | 227 |
| `settings/subtitles/NetworkSettingsPanel.kt` | Network DNS-over-HTTPS, AntiDPI, proxy & playback timeout settings panel | `NetworkSettingsPanel` | 391 |
| `settings/subtitles/PlayerGeneralSettingsPanel.kt` | Player tab toggles/sliders (HW accel, seek, resume, screenshot, PiP) | `PlayerSettingsPanel` | 552 |
| `settings/subtitles/PlayerGestureSettingsPanel.kt` | Gesture tab toggles (brightness/volume swipe, seek scrub, pinch zoom, 2x) | `GestureSettingsPanel` | 593 |
| `settings/subtitles/PlayerSettingsRowComponents.kt` | Reusable category header, action, slider & choice rows for settings tabs | `PlayerSettingsCategory`, `PlayerActionRow`, `PlayerSliderRow`, `PlayerChoiceRow` | 762 |
| `settings/subtitles/SubtitleGenerateSection.kt` | Settings > Subtitles Generate Subtitles model search/download/delete section | `SubtitleGenerateSection` | 592 |
| `settings/subtitles/SubtitleLoadedFontsSection.kt` | Subtitle user font library import, preview & delete section | `SubtitleLoadedFontsSection` | 423 |
| `settings/subtitles/SubtitlePreferredLanguageSection.kt` | Preferred subtitle/audio language tags, country hints & track matching section | `SubtitlePreferredLanguageSection` | 707 |
| `settings/subtitles/SubtitleSettingsTab.kt` | Settings > Subtitles tab coordinator (auto-load, AI translate, defaults) | `SubtitlesTab` | 313 |

## 3. Quick Answers ("If you want to change…")
- **Adding a setting to `PlayerSettings` or changing its default**: open `settings/state/PlayerSettingsModel.kt`, `SettingsPreferencesStore.kt`, and `settings/SettingsXmlBackupManager.kt`.
- **Settings categories, Appearance, Audio, Liquid Glass, Decoder, or Settings search**: open `settings/dashboard/SettingsDashboardSheet.kt`, `SettingsSheetHostState.kt`, `SettingsAppearanceThemeTab.kt`, `SettingsAppearanceEffectsTab.kt`, `SettingsLiquidGlassAndDecoderTabs.kt`, `SettingsAudioTabContent.kt`, `SettingsSearchOverlay.kt`, and `SettingsSearchFocus.kt`.
- **Settings > Subtitles, Player, Gesture, or Network panels**: open `settings/subtitles/SubtitleSettingsTab.kt`, `SubtitlePreferredLanguageSection.kt`, `SubtitleLoadedFontsSection.kt`, `PlayerGeneralSettingsPanel.kt`, `PlayerGestureSettingsPanel.kt`, `NetworkSettingsPanel.kt`, and `PlayerSettingsRowComponents.kt`.
- **Settings > Folders or Private Vault sheets**: open `settings/folders/FoldersSettingsTab.kt`, `FoldersSettingsState.kt`, `FoldersSettingsVideoAndAudioSections.kt`, and `FoldersSettingsBlockAndVaultSections.kt`.
- **Settings > Advanced (`xe.conf` / `input.conf`)**: open `settings/advanced/AdvancedSettingsTabPanel.kt` and `AdvancedEngineSections.kt`.
- **Settings > Advanced > AI Features or subtitle translation**: open `settings/ai/AiFeaturesSettingsTab.kt` and `ai/*`.
- **Settings > About or hardware probe**: open `settings/about/AboutDashboardPanel.kt` and `DeviceHardwareProbe.kt`.
- **XML settings backup/restore format**: open `settings/SettingsXmlBackupManager.kt`.
- **UI language translations (English/Hinglish/Hindi)**: edit `settings/i18n/*` and all three `app/src/main/assets/lang/lang_*.json` files (Rule R8).
- **Bottom tab order or `AppConfig` defaults**: open `settings/state/AppUiState.kt`.

## 4. Data Flow
`MainActivity` creates `AppViewModel` (`settings/state/AppSettingsViewModel.kt`), which loads persisted state from `SettingsPreferencesManager` into `StateFlow<UiState>`. Settings UI tabs read `uiState`, localize labels through `com.example.ui.i18n.Text` (`I18n`), and call `AppViewModel` setters or `ViauraSettingsXmlManager`.

## 5. Related Categories & Files
- `categories/glass-theme-ui.md`: `glass/*`, `theme/*`, `glass/controls/ViauraSlidersAndSwitches.kt`.
- `categories/app-core.md`: `app/AppEntryActivity.kt`, `app/update/UpdateSettingsCardAndSheet.kt`.
- `categories/subtitles.md`: `subtitles/panels/SubtitleSelectionPanel.kt` (invokes `SubtitleTranslationService`).
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt`.

## 6. Hazards
- **ProGuard**: `com.example.ui.state.**` (`settings/state/*`, `AdvancedEngineSettings.kt`) is kept wholesale in `app/proguard-rules.pro`.
- **Reflection**: `settings/about/DeviceHardwareProbe.kt` calls `Class.forName("android.os.SystemProperties")`.
- **Rule R7 & R8**: Settings files must use `com.example.ui.i18n.Text`, `ViauraSlider` / `ViauraSwitch`, and add new UI strings to all 3 `app/src/main/assets/lang/lang_*.json` files.

## 7. Zipped Parts
- Unit test in `app/src/packed/unit-tests-src.zip`: `settings/SettingsXmlAndAssFontSanitizeTest.kt`.
