# Viaura Knowledge Base (`brain/`)

**Read this first.** This folder is the single source of truth for navigating, maintaining, and refactoring Viaura.

## Quick Start (10 lines)
1. **Read rules**: Open [`00-rules.md`](00-rules.md) before touching any code (especially **R1** packages != folders and **R2** globally unique `.kt` filenames).
2. **Locate your task**: Open [`02-task-to-file-finder.md`](02-task-to-file-finder.md) to map any feature/bug to its category doc and exact file path.
3. **Open ONE category brain**: Read the single relevant file in `categories/` (it lists every file, main symbols, data flow, hazards, and zipped parts).
4. **Open only the listed files**: Avoid scanning the whole repo; read only the files identified by the category doc.
5. **Check symbols & zips**: Use [`04-symbol-index.md`](04-symbol-index.md) for any symbol lookup and [`07-zip-contents.md`](07-zip-contents.md) to browse inside zipped modules without unzipping.
6. **Check hazards**: Before editing manifest/proguard/mpv/plugins/reflection code, check [`06-hazards.md`](06-hazards.md).
7. **After moving/adding files**: Update `brain/` docs + `.github/legacy-paths.txt`, run `python3 brain/tools/gen_symbol_index.py`, and run `python3 brain/tools/check_structure.py`.

## Index of `brain/`
- [`00-rules.md`](00-rules.md) — Rules R1–R12, refactoring safety rules, and "How to add a new file"
- [`01-project-overview.md`](01-project-overview.md) — Architecture, tech stack, Gradle modules, build model
- [`02-task-to-file-finder.md`](02-task-to-file-finder.md) — Exhaustive task → category → file table
- [`03-folder-map.md`](03-folder-map.md) — Complete `app/src/main/java/com/example` tree with purpose & Kotlin packages
- [`04-symbol-index.md`](04-symbol-index.md) — Auto-generated symbol → file → line count table
- [`05-build-ci-and-zips.md`](05-build-ci-and-zips.md) — CI pipeline, zip unpacking map, edit & re-zip workflow
- [`06-hazards.md`](06-hazards.md) — DO NOT MOVE/RENAME list (JNI, manifest, ProGuard, reflection, `.cs3` facades) & fragile state
- [`07-zip-contents.md`](07-zip-contents.md) — Full file listings inside every packed `.zip`
- [`categories/`](categories/) — 15 domain category guides (open ONE per task)
- [`changelog/CHANGELOG.md`](changelog/CHANGELOG.md) — Feature & fix history (Updates 1–9, newest first)
- [`changelog/REFACTOR_LOG.md`](changelog/REFACTOR_LOG.md) — Structural reorganization log
- [`tools/`](tools/) — Static verification & index generation scripts (`python3` only)
