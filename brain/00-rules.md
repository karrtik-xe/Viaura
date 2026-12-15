# 00 — Project & Refactoring Rules

All rules below are mandatory for every human or AI tool editing Viaura.

## Core Architecture Rules (R1–R12)

- **R1 – Packages are NOT folders.** Folders are feature folders. Every Kotlin file MUST keep its original `package` line (e.g., `com.example.ui.components`, `com.example.util`, `com.example.player`). Manifest, ProGuard/R8, and imports rely on exact packages. Never change a `package` declaration.
- **R2 – File names are globally unique (case-insensitive).** Top-level functions/properties compile to `<FileName>Kt`. Two files with the same name in the same package collide at JVM compilation.
- **R3 – Split files share package-level symbols via `internal`.** Helpers that used to be `private` in a single file and are needed by sibling split files become `internal` (never `public` unless already `public`). Search the entire target `package` before introducing any top-level symbol.
- **R4 – `cloudstream-lib` file names and packages must never change.** `.cs3` extensions reflectively invoke facade classes (`MainAPIKt`, `UtilsKt`, etc.) by filename and package (`com.lagradost.*`). Edit only inside the archive and re-zip with the exact same internal layout.
- **R5 – No large binary/open-source blobs in git.** Fonts (`GoNotoCurrent-Regular.ttf`), Python stdlib (`python313.zip`), `yt-dlp`, QuickJS-NG, `cacert.pem`, Anime4K shaders, and `libpython.so` are downloaded by CI and git-ignored. Never commit them.
- **R6 – Small-file folders stay zipped.** Edit unpacked copies locally if needed, then re-zip with `cd app/src && zip -X -r <zip> <folder>` (or `cd app/src/main/res && zip -X ../../viaura-icons.zip drawable/viaura_*.xml` for icons) keeping exact relative entry paths.
- **R7 – Liquid Glass UI consistency.** Reuse `glass/` modifiers (`liquidGlassOr`, `PlayerGlassModalSheet`, `ViauraGlassBottomSheet`), `theme/` tokens, `ViauraSlider` / `ViauraSwitch` (never raw Material `Slider` / `Switch`), and `viaura_*` icons. Settings screens import `com.example.ui.i18n.Text`.
- **R8 – Multi-language i18n.** User-visible strings in code are English; add translations for every new UI key to all three files in `app/src/main/assets/lang/`: `lang_english.json`, `lang_hinglish.json`, and `lang_hindi_devanagari.json`.
- **R9 – Static checks only when no APK build runs.** Never claim "verified", "tested", or "builds successfully" for anything not actually executed. Report exact static checks run (`check_structure.py`, `check_file_sizes.py`).
- **R10 – Torrents are download-only in the UI.** `torrent/TorrentLoopbackStreamServer.kt` is used strictly for media-provider playback (`providers/playback/PluginStreamResolver.kt`, `providers/ProviderApiRepository.kt`), never exposed as a standalone torrent streamer.
- **R11 – Update legacy paths and `brain/` on any move/rename.** Whenever a tracked `.kt` file is moved, renamed, or split, add its old repo-relative path to `.github/legacy-paths.txt` (so CI removes stale copies), update `brain/categories/*.md`, `brain/02-task-to-file-finder.md`, `brain/03-folder-map.md`, `brain/changelog/REFACTOR_LOG.md`, and regenerate `brain/04-symbol-index.md`.
- **R12 – List top gap.** Every folder/video list directly beneath a header uses `contentPadding = PaddingValues(top = LIST_TOP_GAP, ...)` (12.dp) with no extra `Spacer` above it.

## Reorganization & Safety Rules

- **Hard Size Cap**: No `.kt` file outside `cloudstream-lib.zip` may exceed **1,000 lines** (`brain/tools/check_file_sizes.py`). Target **200–500 lines** per file; ~150 lines max per composable; ~500 lines max per class where safe.
- **Zero Behaviour Change During Refactors**: Pure structural splits/moves preserve exact `package`, class/function/property/parameter names, default values, `remember`/`rememberSaveable` keys, and synchronization locks.
- **Protected Symbols**: Never move or rename classes/methods listed in [`06-hazards.md`](06-hazards.md).

## How to Add a New File

1. **Choose the right feature folder** using [`03-folder-map.md`](03-folder-map.md) (e.g., a new player panel goes under `player/panels/...`, a new subtitle helper under `subtitles/...`).
2. **Choose the `package` declaration**: Match the Kotlin package expected by callers (usually the package of the feature it extends, e.g. `com.example.ui.components`, `com.example.player`, `com.example.util`). Check Rule R1.
3. **Follow the naming pattern**:
   - Start with the feature prefix (e.g., `Player...`, `Home...`, `Mpv...`, `Subtitle...`).
   - Describe exact responsibility (what + which feature). Never use `Utils.kt`, `Helpers.kt`, `Misc.kt`, or `Part2.kt`.
   - Verify global case-insensitive uniqueness across all `.kt` files (Rule R2).
4. **Add a 3–6 line header KDoc**: Document (a) what the file does, (b) its feature, (c) the entry-point file that owns it, and (d) which `brain/categories/*.md` file documents it.
5. **Keep size within bounds**: Aim for 200–500 lines (hard cap: 1,000 lines).
6. **Update `brain/` and verify**:
   - Add the file to the File Table (and quick answers if relevant) in the matching `brain/categories/*.md`.
   - Add task-finder or folder-map entries if a new subfolder/workflow was created.
   - Run `python3 brain/tools/gen_symbol_index.py` and `python3 brain/tools/check_structure.py`.
