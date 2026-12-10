# Viaura Project Constitution

## Core Principles

### I. Preserve Original Liquid Glass UI & Design Tokens
All changes MUST stay strictly within Viaura's existing Jetpack Compose Liquid Glass UI (`app/src/main/java/com/example/glass/`, `app/src/main/java/com/example/theme/`). Reuse existing `liquidGlassOr`, `ViauraSlider`, `ViauraSwitch`, `ViauraExpressiveLoadingIndicator`, `viaura_*` vector icons, and `LIST_TOP_GAP` spacing (`brain.md` rules R7, R12). Never replace Viaura screens with CloudStream XML or Vega React Native layouts.

### II. Respect Viaura Architecture & Rules (R1–R12)
- **R1–R3**: Folders are feature folders, NOT package names. Keep every Kotlin file's original `package` declaration, keep file names globally unique (case-insensitive), and share package-level helpers via `internal`.
- **R4 & R6**: `cloudstream-lib` class/file/package names MUST never change (`app/src/cloudstream-lib.zip`). Edit unzipped sources cleanly and re-zip with `cd app/src && zip -X -r cloudstream-lib.zip cloudstream-lib` (and same for `widgets-src.zip`, `lyrics-providers-src.zip`, `unit-tests-src.zip`, `viaura-icons.zip`).
- **R5 & R9**: Never commit large external binaries/assets downloaded by CI. Static verification and unit tests only when no local Android SDK/emulator build is run.
- **R8**: Add any new user-visible UI strings to all three language files (`lang_english.json`, `lang_hinglish.json`, `lang_hindi_devanagari.json`) and use `com.example.ui.i18n.Text` in settings/UI where localized.

### III. Scope Discipline
Focus Network > Media provider upgrades strictly on the `Network` tab's `Media` providers, provider detail/playback/error reporting, provider download extraction, and the online video download size-stability / finishing-speed pipeline (`providers/`, `cloudstream-lib`, `network/`, `player/` session/error/chapters wiring, `download/`, and the Network > Media download option in `settings/`). Leave unrelated tabs and features untouched.

### IV. Engine Parity Under Viaura's Surface
Under the hood, CloudStream (`.cs3`) and Vega (`JS`) providers MUST share Viaura's resilient networking (DoH via `ViauraDns`, AntiDPI/bypass via `NetworkBypass`, cookies/WAF/WebView session headers, proper HTTP headers/Referer/UA), full metadata/chapters/skip-marker extraction, smart stream failover, clear failure diagnostics, and fast, stable downloads.

### V. Documentation & Delivery Workflow
Update `brain.md` whenever files or symbols are added/changed (`R11`). After pushing to `karrtik-xe/Viaura`, provide the final summary in Devanagari script (mixed English allowed) detailing: (1) fixed/updated files, (2) exact setting locations, and (3) what is built and ready.

## Governance

- Constitution supersedes ad-hoc shortcuts. Every implementation task MUST trace back to `spec.md`, `plan.md`, and `tasks.md`.
- Never fabricate test/build results (`R9`); report exact checks run after the final edit.

**Version**: 1.0.0 | **Ratified**: 2026-12-10 | **Last Amended**: 2026-12-10
