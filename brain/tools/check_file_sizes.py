#!/usr/bin/env python3
"""Fails if any Kotlin file (outside cloudstream-lib.zip) exceeds 1000 lines."""

from __future__ import annotations

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import kotlin_scanner as ks

MAX_LINES = 1000


def find_oversized_files() -> list[tuple[int, str]]:
    oversized: list[tuple[int, str]] = []
    for rel, path in ks.iter_loose_kotlin_files():
        lc = len(path.read_text(encoding="utf-8", errors="replace").splitlines())
        if lc > MAX_LINES:
            oversized.append((lc, f"app/src/main/java/com/example/{rel}"))
    for zip_name in ("widgets-src.zip", "lyrics-providers-src.zip", "unit-tests-src.zip"):
        for entry, text in ks.iter_packed_kotlin_files(zip_name):
            lc = len(text.splitlines())
            if lc > MAX_LINES:
                oversized.append((lc, f"{zip_name}:{entry}"))
    oversized.sort(reverse=True)
    return oversized


def main() -> int:
    oversized = find_oversized_files()
    if not oversized:
        print(f"PASS: All Kotlin files are <= {MAX_LINES} lines.")
        return 0
    print(f"FAIL: {len(oversized)} Kotlin file(s) exceed {MAX_LINES} lines:")
    for lc, path in oversized:
        print(f"  {lc:5d}  {path}")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
