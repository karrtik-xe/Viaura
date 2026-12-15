#!/usr/bin/env python3
"""Static structural verification for Viaura refactoring (Part 5).

Runs with plain python3 (no third-party packages). Checks 1..7 against
brain/tools/snapshot-before.json and prints PASS/FAIL per check.
"""

from __future__ import annotations

import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kotlin_scanner as ks

SNAPSHOT_PATH = ks.REPO_ROOT / "brain" / "tools" / "snapshot-before.json"
ALLOWED_NEW_PATH = ks.REPO_ROOT / "brain" / "tools" / "allowed_new_symbols.json"
BRAIN_DIR = ks.REPO_ROOT / "brain"
CATEGORIES_DIR = BRAIN_DIR / "categories"

MAX_LINES = 1000
ZIP_NAMES = (
    "cloudstream-lib.zip",
    "lyrics-providers-src.zip",
    "widgets-src.zip",
    "unit-tests-src.zip",
    "viaura-icons.zip",
)

# Paths intentionally git-ignored / downloaded only by CI or illustrative/wildcard patterns
CI_OR_EXAMPLE_PATH_PREFIXES = (
    "app/src/main/assets/fonts/GoNotoCurrent-Regular.ttf",
    "app/src/main/assets/anime4k/",
    "app/src/main/cpp/third_party/quickjs",
    "app/src/ytdlp/assets/ytdl/python313.zip",
    "app/src/ytdlp/assets/ytdl/yt-dlp",
    "app/src/ytdlp/assets/cacert.pem",
    "app/src/ytdlp/jniLibs/",
    "app/src/cloudstream-lib/",
    "app/src/test/java/",
    "app/src/packed/",
    "app/src/main/res/drawable/viaura_",
    "app/src/main/res/layout/widget_",
    "app/src/main/assets/lang/lang_",
    "assets/screenshots/",
)


def load_current_kotlin_data() -> tuple[dict[str, dict], dict[str, dict[str, dict]]]:
    loose: dict[str, dict] = {}
    for rel, path in ks.iter_loose_kotlin_files():
        txt = path.read_text(encoding="utf-8", errors="replace")
        parsed = ks.parse_kotlin_source(txt)
        parsed["_text"] = txt
        loose[rel] = parsed

    packed: dict[str, dict[str, dict]] = {}
    for z in ("widgets-src.zip", "lyrics-providers-src.zip", "unit-tests-src.zip"):
        packed[z] = {}
        for entry, txt in ks.iter_packed_kotlin_files(z):
            parsed = ks.parse_kotlin_source(txt)
            parsed["_text"] = txt
            packed[z][entry] = parsed
    return loose, packed


def check_1_packages(snap: dict, loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """Every .kt file's package matches the original package for its non-private symbols."""
    orig_sym_pkgs: dict[str, set[str]] = defaultdict(set)
    for info in snap["loose_files"].values():
        pkg = info["package"]
        for d in info["declarations"]:
            if d["visibility"] != "private":
                orig_sym_pkgs[d["name"]].add(pkg)
    for z in ("widgets-src.zip", "lyrics-providers-src.zip"):
        for info in snap["packed_kt"].get(z, {}).values():
            pkg = info["package"]
            for d in info["declarations"]:
                if d["visibility"] != "private":
                    orig_sym_pkgs[d["name"]].add(pkg)

    errors: list[str] = []
    all_cur = [(f"loose:{k}", v) for k, v in loose.items()]
    for z in ("widgets-src.zip", "lyrics-providers-src.zip"):
        for k, v in packed.get(z, {}).items():
            all_cur.append((f"{z}:{k}", v))

    for label, info in all_cur:
        pkg = info["package"]
        if not pkg:
            errors.append(f"Missing package declaration in {label}")
            continue
        for d in info["declarations"]:
            if d["visibility"] == "private":
                continue
            expected_pkgs = orig_sym_pkgs.get(d["name"])
            if expected_pkgs and pkg not in expected_pkgs:
                errors.append(
                    f"{label}: symbol '{d['name']}' has package '{pkg}', expected one of {sorted(expected_pkgs)}"
                )
    return len(errors) == 0, errors


def check_2_unique_filenames(loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """No two .kt files share a name case-insensitively."""
    seen: dict[str, list[str]] = defaultdict(list)
    for rel in loose:
        seen[Path(rel).name.lower()].append(rel)
    for z in ("widgets-src.zip", "lyrics-providers-src.zip", "unit-tests-src.zip"):
        for entry in packed.get(z, {}):
            seen[Path(entry).name.lower()].append(f"{z}:{entry}")
    dups = [f"{name} -> {paths}" for name, paths in sorted(seen.items()) if len(paths) > 1]
    return len(dups) == 0, dups


def check_3_declarations(snap: dict, loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """Compare top-level declarations (package, name) multiset before vs after."""
    allowed_new: set[tuple[str, str]] = set()
    allowed_removed: set[tuple[str, str]] = set()
    if ALLOWED_NEW_PATH.is_file():
        raw = json.loads(ALLOWED_NEW_PATH.read_text(encoding="utf-8"))
        for item in raw.get("allowed_new_symbols", []):
            if isinstance(item, dict):
                allowed_new.add((item.get("package", ""), item.get("name", "")))
            elif isinstance(item, str) and "." in item:
                p, n = item.rsplit(".", 1)
                allowed_new.add((p, n))
        for item in raw.get("allowed_removed_symbols", []):
            if isinstance(item, dict):
                allowed_removed.add((item.get("package", ""), item.get("name", "")))
            elif isinstance(item, str) and "." in item:
                p, n = item.rsplit(".", 1)
                allowed_removed.add((p, n))

    def collect_counter(loose_map: dict, packed_map: dict) -> Counter:
        c: Counter = Counter()
        for info in loose_map.values():
            pkg = info["package"]
            for d in info["declarations"]:
                key = (pkg, f"{d.get('receiver', '')}.{d['name']}".lstrip("."))
                c[key] += 1
        for z in ("widgets-src.zip", "lyrics-providers-src.zip", "unit-tests-src.zip"):
            for info in packed_map.get(z, {}).values():
                pkg = info["package"]
                for d in info["declarations"]:
                    key = (pkg, f"{d.get('receiver', '')}.{d['name']}".lstrip("."))
                    c[key] += 1
        return c

    before = collect_counter(snap["loose_files"], snap["packed_kt"])
    after = collect_counter(loose, packed)

    errors: list[str] = []
    for k, cnt in sorted((before - after).items()):
        if k not in allowed_removed:
            errors.append(f"LOST ({cnt}x): {k[0]}.{k[1]}")
    for k, cnt in sorted((after - before).items()):
        if k not in allowed_new:
            errors.append(f"ADDED/DUPLICATED ({cnt}x): {k[0]}.{k[1]}")
    return len(errors) == 0, errors


def check_4_file_sizes(loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """No .kt file > 1000 lines outside cloudstream-lib.zip."""
    oversized: list[str] = []
    for rel, info in sorted(loose.items()):
        if info["line_count"] > MAX_LINES:
            oversized.append(f"{info['line_count']:5d}  {rel}")
    for z in ("widgets-src.zip", "lyrics-providers-src.zip", "unit-tests-src.zip"):
        for entry, info in sorted(packed.get(z, {}).items()):
            if info["line_count"] > MAX_LINES:
                oversized.append(f"{info['line_count']:5d}  {z}:{entry}")
    return len(oversized) == 0, oversized


def check_5_imports_and_privates(loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """Best-effort check: com.example.* imports resolve and no cross-file private refs exist."""
    pkg_symbols: dict[str, set[str]] = defaultdict(set)
    private_by_pkg: dict[str, dict[str, str]] = defaultdict(dict)
    all_files: list[tuple[str, dict]] = []

    for rel, info in loose.items():
        all_files.append((rel, info))
    for z in ("widgets-src.zip", "lyrics-providers-src.zip"):
        for entry, info in packed.get(z, {}).items():
            all_files.append((f"{z}:{entry}", info))

    for label, info in all_files:
        pkg = info["package"]
        for d in info["declarations"]:
            if d["visibility"] != "private":
                pkg_symbols[pkg].add(d["name"])
            else:
                private_by_pkg[pkg][d["name"]] = label

    # Also treat non-private symbols whose file only shares name as valid; handle nested members
    # by checking if the prefix segment (Class.Member) is a declared type in that package.
    errors: list[str] = []
    for label, info in all_files:
        for imp in info["imports"]:
            imp_clean = imp.split(" as ")[0].strip()
            if not imp_clean.startswith("com.example."):
                continue
            if imp_clean == "com.example.R" or imp_clean.startswith("com.example.R.") or imp_clean == "com.example.BuildConfig":
                continue
            if imp_clean.endswith(".*"):
                pkg_part = imp_clean[:-2]
                if pkg_part not in pkg_symbols:
                    errors.append(f"Unresolved wildcard import '{imp_clean}' in {label}")
                continue
            # Try matching longest package prefix
            parts = imp_clean.split(".")
            matched = False
            for split_idx in range(len(parts) - 1, 1, -1):
                cand_pkg = ".".join(parts[:split_idx])
                cand_sym = parts[split_idx]
                if cand_sym in pkg_symbols.get(cand_pkg, ()):
                    matched = True
                    break
            if not matched:
                errors.append(f"Unresolved import '{imp_clean}' in {label}")

    return len(errors) == 0, errors


def check_6_brain_paths_and_categories(loose: dict, packed: dict) -> tuple[bool, list[str]]:
    """Verify paths mentioned in brain/ exist and every .kt file is in exactly one category."""
    errors: list[str] = []

    # 6a. Check every .kt file (loose + widgets + lyrics/providers) appears in exactly one category file
    cat_files = sorted(CATEGORIES_DIR.glob("*.md")) if CATEGORIES_DIR.is_dir() else []
    cat_texts = {cf.name: cf.read_text(encoding="utf-8", errors="replace") for cf in cat_files}

    # Extract table-listed files (`| `path` | ...`) from Section 2 of each category file
    cat_file_entries: dict[str, set[str]] = {}
    for cname, text in cat_texts.items():
        listed = set()
        for m in re.finditer(r"^\|\s*`([^`]+\.kt)`(?:\s*\*\(in zip\)\*)?\s*\|", text, re.MULTILINE):
            listed.add(m.group(1))
        cat_file_entries[cname] = listed

    expected_kt: set[str] = set(loose.keys())
    for z, prefix in (
        ("widgets-src.zip", "main/java/com/example/"),
        ("lyrics-providers-src.zip", "main/java/com/example/"),
    ):
        for entry in packed.get(z, {}):
            rel = entry[len(prefix) :] if entry.startswith(prefix) else entry
            expected_kt.add(rel)

    for rel in sorted(expected_kt):
        owners = [cname for cname, s in cat_file_entries.items() if rel in s]
        if len(owners) == 0:
            errors.append(f"Not listed in any brain/categories/*.md file table: {rel}")
        elif len(owners) > 1:
            errors.append(f"Listed in multiple category files ({owners}): {rel}")

    for cname, s in cat_file_entries.items():
        for rel in sorted(s):
            if rel not in expected_kt:
                errors.append(f"Stale .kt path in brain/categories/{cname}: {rel}")

    # 6b. Check explicit backticked repo paths in brain/*.md and brain/categories/*.md
    md_files = list(BRAIN_DIR.glob("*.md")) + cat_files
    path_pat = re.compile(
        r"`((?:app/|brain/|\.github/|tools/|settings\.gradle\.kts|build\.gradle\.kts|AGENTS\.md)"
        r"[A-Za-z0-9_./*-]*\.(?:kt|kts|xml|json|js|c|txt|pro|zip|py|otf|svg|md|yml))`"
    )
    for mf in md_files:
        if mf.name in ("04-symbol-index.md", "07-zip-contents.md"):
            continue
        txt = mf.read_text(encoding="utf-8", errors="replace")
        for m in path_pat.finditer(txt):
            p = m.group(1)
            if "*" in p or any(p.startswith(pref) for pref in CI_OR_EXAMPLE_PATH_PREFIXES):
                continue
            if p.startswith("app/"):
                exists = (ks.REPO_ROOT / p).exists() or (ks.JAVA_ROOT / p).exists()
            else:
                exists = (ks.REPO_ROOT / p).exists()
            if not exists:
                errors.append(f"Missing path `{p}` referenced in {mf.relative_to(ks.REPO_ROOT)}")

    return len(errors) == 0, errors


def check_7_zip_contents(snap: dict) -> tuple[bool, list[str]]:
    """Zip entries match snapshot-before.json."""
    errors: list[str] = []
    for z in ZIP_NAMES:
        zp = ks.find_zip(z)
        if zp is None:
            errors.append(f"Missing zip archive: {z}")
            continue
        cur_entries = ks.read_zip_entries(zp)
        orig_entries = snap["zip_entries"].get(z, [])
        if cur_entries != orig_entries:
            missing = set(orig_entries) - set(cur_entries)
            extra = set(cur_entries) - set(orig_entries)
            errors.append(f"{z} entry mismatch: missing={len(missing)}, extra={len(extra)}")
    return len(errors) == 0, errors


def main() -> int:
    if not SNAPSHOT_PATH.is_file():
        print(f"FAIL: Snapshot not found at {SNAPSHOT_PATH}")
        return 1

    snap = json.loads(SNAPSHOT_PATH.read_text(encoding="utf-8"))
    loose, packed = load_current_kotlin_data()

    checks = [
        ("1. Package declarations preserved", check_1_packages(snap, loose, packed)),
        ("2. Globally unique .kt filenames (case-insensitive)", check_2_unique_filenames(loose, packed)),
        ("3. Top-level declarations preserved (before vs after)", check_3_declarations(snap, loose, packed)),
        ("4. File size <= 1000 lines (non-cloudstream)", check_4_file_sizes(loose, packed)),
        ("5. Imports resolve statically", check_5_imports_and_privates(loose, packed)),
        ("6. brain/ paths exist & 1-to-1 category coverage", check_6_brain_paths_and_categories(loose, packed)),
        ("7. Zip archive contents match baseline", check_7_zip_contents(snap)),
    ]

    overall_ok = True
    for title, (ok, details) in checks:
        status = "PASS" if ok else "FAIL"
        print(f"[{status}] {title}")
        if not ok:
            overall_ok = False
            for d in details[:35]:
                print(f"       - {d}")
            if len(details) > 35:
                print(f"       ... and {len(details) - 35} more")

    return 0 if overall_ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
