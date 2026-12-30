# Category: Liquid Glass UI, Theme, Typography, Widgets & Icons

## 1. Purpose & Folders Covered
Defines Viaura's Liquid Glass visual design system, glass modal sheets, `ViauraSlider` / `ViauraSwitch`, Material 3 expressive shapes, grouped segmented lists, pull-to-refresh, color theme & System dynamic tone palettes, `viaura.otf` typography, voice search field, and shared Compose widgets.
Folders: `glass/`, `glass/controls/`, `theme/`, `theme/picker/`, `util/`, plus zipped `widgets/` (`app/src/packed/widgets-src.zip`) and icons (`app/src/packed/viaura-icons.zip`).

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `glass/EdgeToEdgeDialogWindow.kt` | Expands Compose Dialog windows strictly edge-to-edge | `configureEdgeToEdgeDialogWindow`, `EdgeToEdgeSheetWindowEffect` | 382 |
| `glass/FullScreenGlassDialog.kt` | Non-floating full-screen translucent `ComponentDialog` for handle-only & full-height glass sheets | `FullScreenGlassDialog` | 249 |
| `glass/ExpressiveGlassShapes.kt` | M3 expressive segmented, grid, tab-bar and cookie/lobe shape builders | `SegmentPosition`, `segmentShape`, `expressiveIconShape`, `expressiveListSpacing` | 425 |
| `glass/ExpressiveToggleShape.kt` | Circle-to-squircle animated expressive toggle & segment shapes | `rememberExpressiveToggleShape`, `rememberExpressiveSegmentShape` | 57 |
| `glass/GlassPanelTokens.kt` | App scale, transparency, and liquid glass CompositionLocals | `LocalAppScale`, `LocalPanelTransparency`, `LiquidGlassParams` | 129 |
| `glass/GlassShadowModifier.kt` | Drop-in `Modifier.shadow` replacement respecting theme/glass | `shadow` | 32 |
| `glass/GroupedGlassList.kt` | Segmented grouped glass rows, headers, badges & connected tab bars | `GroupedGlassColumn`, `GlassSegment`, `ExpressiveSectionHeader`, `ExpressiveConnectedTabBar` | 753 |
| `glass/LiquidGlassModifiers.kt` | Core `liquidGlassBase`, `liquidGlassPanelFill`, `liquidGlassPlayerFill` | `liquidGlassBase`, `liquidGlassPanelFill`, `liquidGlassFill` | 489 |
| `glass/LiquidGlassPreviewCanvas.kt` | Live preview checkerboard widget for Appearance sliders | `LiquidGlassPreview` | 178 |
| `glass/LiquidGlassSurfaces.kt` | Reusable `LiquidGlassCard` and `LiquidGlassDialog` surfaces | `LiquidGlassDefaults`, `LiquidGlassCard`, `LiquidGlassDialog` | 165 |
| `glass/LiquidPullRefreshIndicator.kt` | Content-push pull-to-refresh & `ViauraExpressiveLoadingIndicator` | `LiquidPullToRefresh`, `ViauraExpressiveLoadingIndicator` | 661 |
| `glass/LiquidSearchSurface.kt` | Shared liquid glass search bar surface modifier | `liquidSearchSurface` | 30 |
| `glass/ViauraGlassSheetAndFields.kt` | Edge-to-edge `ViauraGlassBottomSheet`, headers, outlined text fields | `ViauraGlassBottomSheet`, `ViauraSheetHeader`, `ViauraOutlinedTextField` | 422 |
| `glass/VideoFrameGlassBackdrop.kt` | Samples video frames for real-time player HUD liquid glass blur | `VideoGlassSource`, `VideoGlassSampler`, `buildLiquidGlassRenderEffect` | 417 |
| `glass/PageGlassBackdrop.kt` | Player-style glass blur over normal Compose screens (manga reader) | `LocalPageGlassBackdrop` | 90 |
| `glass/controls/LiquidSeekbarDrawing.kt` | Custom seekbar track, thumb, gradient, and alpha math | `glassGradientColors`, `seekbarStyleHasThumb`, `liquidSeekTrackHeightDp` | 486 |
| `glass/controls/ViauraSlidersAndSwitches.kt` | Canonical `ViauraSlider`, `ViauraSwitch`, and `LiquidGlassVerticalBar` | `ViauraSlider`, `ViauraSwitch`, `LiquidGlassSlider`, `LiquidGlassSwitch` | 502 |
| `theme/AccentGradientColors.kt` | Global Sky-Blue-to-Pink accent gradient state | `AccentSkyBlue`, `AccentPink`, `AccentMid`, `AccentContainerLight` | 62 |
| `theme/MutedSwatchPalette.kt` | Curated muted & desaturated color swatches | `MutedSwatch`, `MutedPalette` | 54 |
| `theme/RotatedWindowConfiguration.kt` | Holds real rotated window `Configuration` CompositionLocal | `LocalRealConfiguration` | 13 |
| `theme/SurfaceAndTextColors.kt` | Dynamic Material You wallpaper tone and neutral surface colors | `SystemDynamic`, `Neutral`, `LightBackgroundStart` | 116 |
| `theme/SystemSurfaceTonePalette.kt` | Generates full dark/light surface palette from one hue | `SystemTonePalette` | 87 |
| `theme/ViauraAppTheme.kt` | Root `VideoPlayerTheme` composable and theme CompositionLocals | `VideoPlayerTheme`, `LocalIsDarkTheme`, `isAppInDarkTheme` | 285 |
| `theme/ViauraTypography.kt` | Loads `res/font/viaura.otf` (with Devanagari CFF OTF glyphs) | `AppCustomFontFamily`, `createViauraTypography`, `Typography` | 142 |
| `theme/picker/MutedCircleColorPicker.kt` | Interactive circular HSL muted color picker | `MutedCircularColorPicker`, `MutedCircularColorPickerCard` | 261 |
| `theme/picker/SystemTonePickerPanel.kt` | System tone hue/saturation/depth picker panel | `SystemTonePanel` | 111 |
| `util/VoiceSearchButton.kt` | Android SpeechRecognizer button and end-caret search field | `VoiceSearchButton`, `CaretEndTextField` | 220 |
| `widgets/BottomNavigationTabs.kt` *(in zip)* | Floating pill-shaped bottom navigation bar | `NavigationTab`, `DynamicBottomNavigation` | 612 |
| `widgets/DeleteConfirmationSheet.kt` *(in zip)* | Bottom-anchored delete confirmation glass sheet | `DeleteConfirmSheet` | 214 |
| `widgets/DeleteItemAnimation.kt` *(in zip)* | Animated collapse/fade box for deleting list items | `DeleteAnimState`, `deleteAnimation`, `DeleteAnimatedBox` | 90 |
| `widgets/FullWidthHdImage.kt` *(in zip)* | Full-width high-res network image loader & composable | `HighResImageLoader`, `HighResImage` | 163 |
| `widgets/GradientPlayLogoIcon.kt` *(in zip)* | Gradient play emblem vector composable | `PlayGradientLogoIcon` | 75 |
| `widgets/LinkThumbnailImage.kt` *(in zip)* | Cached 480px link/download row thumbnail composable | `LinkThumbnail` | 71 |
| `widgets/ListGlideScroll.kt` *(in zip)* | Smooth finger-like scroll-to-item helper for lazy lists/grids | `glideToItem` | 73 |
| `widgets/LongTextInputField.kt` *(in zip)* | Single-line text field following cursor for long URLs/keys | `FollowCursorTextField` | 188 |
| `widgets/MarqueeTitleText.kt` *(in zip)* | Smooth marquee scrolling text fading only when overflowing | `AutoScrollingText` | 116 |
| `widgets/PlayedProgressWash.kt` *(in zip)* | Subtle played-progress wash modifier on cards | `playedProgressFill` | 34 |
| `widgets/PressBounceModifiers.kt` *(in zip)* | Debounced bounce-on-press click modifiers | `bounceClick`, `cardBounceClick`, `cardBounceCombinedClick` | 198 |
| `widgets/ShineAppLogoIcon.kt` *(in zip)* | Animated Viaura shine logo icon | `ShineLogoIcon` | 91 |
| `widgets/SkipSeekAnimatedIcon.kt` *(in zip)* | Bouncy spinning skip back/forward icon | `SeekIcon` | 157 |
| `widgets/TabSwipeNavigation.kt` *(in zip)* | Finger-follow horizontal swipe modifier between top tabs | `swipeBetweenTabs` | 109 |
| `widgets/TopHeaderBar.kt` *(in zip)* | Shared top header bar with search, Sort, Settings, and icon | `HeaderBar` | 326 |
| `widgets/ViauraStyledIcon.kt` *(in zip)* | Central `StyledIcon` mapping tinted/gradient vector icons | `StyledIcon` | 182 |

## 3. Quick Answers ("If you want to change…")
- **Liquid glass fill, blur, or border transparency**: open `glass/LiquidGlassModifiers.kt` and `GlassPanelTokens.kt`.
- **Sliders, switches, or custom seekbar styles**: open `glass/controls/ViauraSlidersAndSwitches.kt` and `LiquidSeekbarDrawing.kt`.
- **Segmented grouped lists or Material 3 expressive shapes/spacing**: open `glass/GroupedGlassList.kt`, `ExpressiveGlassShapes.kt`, and `ExpressiveToggleShape.kt`.
- **Modal bottom sheets (`ViauraGlassBottomSheet`)**: open `glass/ViauraGlassSheetAndFields.kt` and `EdgeToEdgeDialogWindow.kt`.
- **Pull-to-refresh or expressive loading indicator**: open `glass/LiquidPullRefreshIndicator.kt`.
- **App theme, dark/AMOLED mode, or System dynamic palette**: open `theme/ViauraAppTheme.kt`, `SurfaceAndTextColors.kt`, `SystemSurfaceTonePalette.kt`.
- **App font (`viaura.otf`)**: open `theme/ViauraTypography.kt`.
- **Bottom navigation pill bar or top header bar**: unpack `app/src/packed/widgets-src.zip` and edit `BottomNavigationTabs.kt` / `TopHeaderBar.kt`.
- **Voice search or search input caret behavior**: open `util/VoiceSearchButton.kt`.
- **Vector icons (`viaura_*.xml`)**: unpack `app/src/packed/viaura-icons.zip`.

## 4. Data Flow
`MainActivity` wraps the entire app in `VideoPlayerTheme` (`theme/ViauraAppTheme.kt`), which provides `LocalIsDarkTheme`, `LocalAppScale`, `LocalPanelTransparency`, `LocalLiquidGlass`, `LocalMaterial3Expressive`, `LocalSeekbarStyle`, and `Typography` down the tree. Screens compose with `HeaderBar`, `DynamicBottomNavigation`, `ViauraGlassBottomSheet`, `ViauraSlider`, `ViauraSwitch`, and `StyledIcon`.

## 5. Related Categories & Files
- `categories/settings.md`: `settings/dashboard/SettingsDashboardSheet.kt`, `settings/appearance/*`, `settings/state/ThemeAndDisplayOptionEnums.kt`.
- `categories/ytdlp-and-background.md`: `background/*` (animated canvas backdrops rendered behind `HomeScreen` / `SettingsSheet`).
- `categories/player-video.md`: `player/overlay/PlayerGlassStyling.kt`, `player/panels/PlayerGlassModalSheet.kt`.

## 6. Hazards
- **Rule R7**: All UI surfaces must reuse `glass/` modifiers, `ViauraSlider`, `ViauraSwitch`, and `viaura_*` icons.
- **Rule R6**: `widgets/` and `viaura_*.xml` live in zips (`app/src/packed/widgets-src.zip`, `app/src/packed/viaura-icons.zip`) and are git-ignored on disk.

## 7. Zipped Parts
- `app/src/packed/widgets-src.zip` → `app/src/main/java/com/example/widgets/` (16 `.kt` files listed in Section 2).
- `app/src/packed/viaura-icons.zip` → `app/src/main/res/drawable/` (165 `viaura_*.xml` vector icons).
