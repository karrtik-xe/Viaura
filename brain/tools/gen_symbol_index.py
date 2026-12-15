#!/usr/bin/env python3
"""Auto-generates brain/04-symbol-index.md from Kotlin sources (loose + packed zips)."""

from __future__ import annotations

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kotlin_scanner as ks


OUT_FILE = ks.REPO_ROOT / "brain" / "04-symbol-index.md"


def collect_rows() -> list[tuple[str, str, str, str, str, int]]:
    """Return sorted rows of (symbol, kind, visibility, package, path, line_count)."""
    rows: list[tuple[str, str, str, str, str, int]] = []

    for rel, path in ks.iter_loose_kotlin_files():
        text = path.read_text(encoding="utf-8", errors="replace")
        parsed = ks.parse_kotlin_source(text)
        pkg = parsed["package"]
        lc = parsed["line_count"]
        for d in parsed["declarations"]:
            sym = f"{d['receiver']}.{d['name']}" if d.get("receiver") else d["name"]
            rows.append((sym, d["kind"], d["visibility"], pkg, rel, lc))

    for zip_name, prefix in (
        ("widgets-src.zip", "main/java/com/example/"),
        ("lyrics-providers-src.zip", "main/java/com/example/"),
    ):
        for entry, text in ks.iter_packed_kotlin_files(zip_name):
            parsed = ks.parse_kotlin_source(text)
            pkg = parsed["package"]
            lc = parsed["line_count"]
            rel = entry[len(prefix) :] if entry.startswith(prefix) else entry
            rel_display = f"{rel} *(in {zip_name})*"
            for d in parsed["declarations"]:
                sym = f"{d['receiver']}.{d['name']}" if d.get("receiver") else d["name"]
                rows.append((sym, d["kind"], d["visibility"], pkg, rel_display, lc))

    rows.sort(key=lambda r: (r[0].lower(), r[4].lower(), r[1]))
    return rows


def main() -> int:
    rows = collect_rows()
    lines = [
        "# 04 — Symbol Index (Auto-Generated)",
        "",
        "> **AUTO-GENERATED** by `brain/tools/gen_symbol_index.py`. Never hand-edit this file.",
        "> Paths are relative to `app/src/main/java/com/example/` (packed zip entries are marked).",
        "",
        f"Total top-level declarations indexed: **{len(rows)}**",
        "",
        "| Symbol | Kind | Visibility | Package | File | Lines |",
        "|---|---|---|---|---|---:|",
    ]
    for sym, kind, vis, pkg, path, lc in rows:
        lines.append(f"| `{sym}` | {kind} | {vis} | `{pkg}` | `{path}` | {lc} |")
    lines.append("")
    OUT_FILE.write_text("\n".join(lines), encoding="utf-8")
    print(f"Generated {OUT_FILE.relative_to(ks.REPO_ROOT)} with {len(rows)} symbols.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
