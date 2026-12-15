# Viaura AI Agent Instructions

This repo's knowledge base is in `brain/`.
1. Read `brain/README.md` and `brain/00-rules.md` first.
2. Open `brain/02-task-to-file-finder.md`, then open ONE `brain/categories/*.md` file and only the listed source files.
3. **NEVER** change any `package` line in any Kotlin file (folders are feature folders, NOT packages — Rule R1).
4. **NEVER** create duplicate `.kt` filenames across the project (case-insensitive — Rule R2).
5. **NEVER** rename, move, or split files without updating `.github/legacy-paths.txt` (Rule R11), `brain/` docs, and running `python3 brain/tools/gen_symbol_index.py` + `python3 brain/tools/check_structure.py`.
6. Preserve Viaura's Liquid Glass UI (`glass/`, `theme/`, `ViauraSlider`, `ViauraSwitch`, `viaura_*` icons — Rule R7) and add new UI strings to all 3 `app/src/main/assets/lang/lang_*.json` files (Rule R8).
7. Edit `cloudstream-lib` only inside its zip without changing file or package names (Rule R4).
8. Never claim an APK build or emulator test passed unless actually executed (Rule R9).
