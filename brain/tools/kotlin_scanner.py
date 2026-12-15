#!/usr/bin/env python3
"""Pure-Python Kotlin source scanner for Viaura's brain/tools scripts.

Extracts package, imports, line counts, and top-level declarations
without requiring third-party packages.
"""

from __future__ import annotations

import os
import re
import zipfile
from dataclasses import dataclass, asdict
from pathlib import Path
from typing import Iterable


REPO_ROOT = Path(__file__).resolve().parents[2]
JAVA_ROOT = REPO_ROOT / "app" / "src" / "main" / "java" / "com" / "example"

# Packed archives: supports both current (app/src/*.zip) and Part 3 (app/src/packed/*.zip)
ZIP_CANDIDATE_DIRS = [
    REPO_ROOT / "app" / "src" / "packed",
    REPO_ROOT / "app" / "src",
]

TOP_DECL_START_RE = re.compile(
    r"^(?:@|package\b|import\b|class\b|interface\b|object\b|fun\b|val\b|var\b|typealias\b|"
    r"public\b|internal\b|private\b|protected\b|open\b|abstract\b|sealed\b|final\b|data\b|"
    r"enum\b|inner\b|annotation\b|value\b|inline\b|noinline\b|crossinline\b|suspend\b|"
    r"operator\b|infix\b|tailrec\b|external\b|const\b|lateinit\b|expect\b|actual\b|override\b)"
)

DECL_RE = re.compile(
    r"^(?:(?:@[A-Za-z_][A-Za-z0-9_.]*(?:\([^)]*\))?)\s+)*"
    r"(?:(?:public|internal|private|protected|open|abstract|sealed|final|data|enum|"
    r"inner|annotation|value|inline|noinline|crossinline|suspend|operator|infix|"
    r"tailrec|external|const|lateinit|expect|actual|override)\s+)*"
    r"(class|interface|object|fun|val|var|typealias)\b"
)

FUN_NAME_RE = re.compile(
    r"\bfun\s+(?:<[^>]+>\s*)?(?:([A-Za-z_][A-Za-z0-9_]*(?:<[^>]+>)?)\s*\.\s*)?([A-Za-z_`][A-Za-z0-9_`]*)"
)
TYPE_NAME_RE = re.compile(r"\b(?:class|interface|object|typealias)\s+([A-Za-z_`][A-Za-z0-9_`]*)")
PROP_NAME_RE = re.compile(
    r"\b(?:val|var)\s+(?:<[^>]+>\s*)?(?:([A-Za-z_][A-Za-z0-9_]*(?:<[^>]+>)?)\s*\.\s*)?([A-Za-z_`][A-Za-z0-9_`]*)"
)


@dataclass
class TopDecl:
    kind: str
    name: str
    visibility: str
    line: int
    receiver: str = ""

    def to_dict(self) -> dict:
        return asdict(self)


def find_zip(zip_name: str) -> Path | None:
    for d in ZIP_CANDIDATE_DIRS:
        p = d / zip_name
        if p.is_file():
            return p
    return None


def strip_comments_and_strings_preserving_lines(text: str) -> str:
    """Replace comments and string literals with spaces (preserving newlines) for brace & top-level scanning."""
    out: list[str] = []
    n = len(text)
    i = 0
    block_depth = 0
    while i < n:
        ch = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if block_depth > 0:
            if ch == "/" and nxt == "*":
                block_depth += 1
                out.append("  ")
                i += 2
            elif ch == "*" and nxt == "/":
                block_depth -= 1
                out.append("  ")
                i += 2
            elif ch == "\n":
                out.append("\n")
                i += 1
            else:
                out.append(" ")
                i += 1
            continue

        if ch == "/" and nxt == "*":
            block_depth = 1
            out.append("  ")
            i += 2
            continue
        if ch == "/" and nxt == "/":
            while i < n and text[i] != "\n":
                out.append(" ")
                i += 1
            continue
        if text.startswith('"""', i):
            out.append("   ")
            i += 3
            while i < n and not text.startswith('"""', i):
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            if i < n:
                out.append("   ")
                i += 3
            continue
        if ch == '"':
            out.append(" ")
            i += 1
            while i < n:
                c = text[i]
                if c == "\\":
                    out.append(" ")
                    i += 1
                    if i < n:
                        out.append("\n" if text[i] == "\n" else " ")
                        i += 1
                    continue
                if c == '"':
                    out.append(" ")
                    i += 1
                    break
                out.append("\n" if c == "\n" else " ")
                i += 1
            continue
        if ch == "'":
            out.append(" ")
            i += 1
            while i < n:
                c = text[i]
                if c == "\\":
                    out.append(" ")
                    i += 1
                    if i < n:
                        out.append("\n" if text[i] == "\n" else " ")
                        i += 1
                    continue
                if c == "'":
                    out.append(" ")
                    i += 1
                    break
                out.append("\n" if c == "\n" else " ")
                i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def _extract_visibility(stmt: str) -> str:
    tokens = re.findall(r"\b(?:public|internal|private|protected)\b", stmt)
    for t in tokens:
        if t in ("private", "internal", "public", "protected"):
            return t
    return "public"


def _strip_leading_annotations(stmt: str) -> str:
    """Remove leading @Annotation(...) blocks from a statement."""
    s = stmt.lstrip()
    while s.startswith("@"):
        i = 1
        n = len(s)
        while i < n and (s[i].isalnum() or s[i] in "._:"):
            i += 1
        while i < n and s[i].isspace():
            i += 1
        if i < n and s[i] == "(":
            depth = 1
            i += 1
            while i < n and depth > 0:
                if s[i] == "(":
                    depth += 1
                elif s[i] == ")":
                    depth -= 1
                i += 1
        s = s[i:].lstrip()
    return s


def parse_kotlin_source(text: str) -> dict:
    """Return package, imports, line_count, and top-level declarations for a Kotlin source string."""
    lines = text.splitlines()
    line_count = len(lines)
    cleaned = strip_comments_and_strings_preserving_lines(text)
    cleaned_lines = cleaned.splitlines()

    package_name = ""
    imports: list[str] = []
    decls: list[TopDecl] = []

    depth = 0
    paren_depth = 0
    angle_depth = 0
    stmt_buf: list[str] = []
    stmt_start_line = 1

    def flush_stmt():
        nonlocal stmt_buf
        raw = " ".join(x.strip() for x in stmt_buf if x.strip())
        stmt_buf = []
        if not raw:
            return
        nonlocal package_name
        if raw.startswith("package "):
            package_name = raw[len("package "):].strip().rstrip(";")
            return
        if raw.startswith("import "):
            imports.append(raw[len("import "):].strip().rstrip(";"))
            return
        clean_stmt = _strip_leading_annotations(raw)
        m = DECL_RE.match(clean_stmt)
        if not m:
            return
        kind = m.group(1)
        vis = _extract_visibility(clean_stmt[: m.start(1)])
        name = ""
        receiver = ""
        if kind == "fun":
            fm = FUN_NAME_RE.search(clean_stmt)
            if fm:
                receiver = (fm.group(1) or "").strip()
                name = fm.group(2).strip("`")
        elif kind in ("val", "var"):
            pm = PROP_NAME_RE.search(clean_stmt)
            if pm:
                receiver = (pm.group(1) or "").strip()
                name = pm.group(2).strip("`")
        else:
            tm = TYPE_NAME_RE.search(clean_stmt)
            if tm:
                name = tm.group(1).strip("`")
        if name:
            decls.append(
                TopDecl(
                    kind=kind,
                    name=name,
                    visibility=vis,
                    line=stmt_start_line,
                    receiver=receiver,
                )
            )

    for lineno, line in enumerate(cleaned_lines, 1):
        stripped = line.strip()
        if depth == 0 and paren_depth == 0:
            if not stmt_buf and stripped:
                stmt_start_line = lineno
            if stripped.startswith("package ") or stripped.startswith("import "):
                stmt_buf = [stripped]
                flush_stmt()
                continue

        i = 0
        n = len(line)
        cur_chunk: list[str] = []
        while i < n:
            ch = line[i]
            if ch == "(":
                if depth == 0:
                    cur_chunk.append(ch)
                paren_depth += 1
            elif ch == ")":
                if paren_depth > 0:
                    paren_depth -= 1
                if depth == 0:
                    cur_chunk.append(ch)
            elif ch == "{":
                if depth == 0 and paren_depth == 0:
                    if cur_chunk:
                        if not stmt_buf:
                            stmt_start_line = lineno
                        stmt_buf.append("".join(cur_chunk))
                        cur_chunk = []
                    flush_stmt()
                depth += 1
            elif ch == "}":
                if depth > 0:
                    depth -= 1
                if depth == 0 and paren_depth == 0:
                    cur_chunk = []
                    stmt_buf = []
            elif ch == "=" and depth == 0 and paren_depth == 0:
                if cur_chunk:
                    if not stmt_buf:
                        stmt_start_line = lineno
                    stmt_buf.append("".join(cur_chunk))
                    cur_chunk = []
                flush_stmt()
                # Skip remainder of expression body until brace/newline handling finishes
                # while still tracking braces on the rest of this line.
                j = i + 1
                while j < n:
                    if line[j] == "{":
                        depth += 1
                    elif line[j] == "}":
                        if depth > 0:
                            depth -= 1
                    elif line[j] == "(":
                        paren_depth += 1
                    elif line[j] == ")" and paren_depth > 0:
                        paren_depth -= 1
                    j += 1
                break
            else:
                if depth == 0:
                    cur_chunk.append(ch)
            i += 1

        if depth == 0 and cur_chunk:
            chunk_str = "".join(cur_chunk).strip()
            if chunk_str:
                if not stmt_buf and not TOP_DECL_START_RE.match(chunk_str):
                    chunk_str = ""
                if chunk_str:
                    if not stmt_buf:
                        stmt_start_line = lineno
                    stmt_buf.append(chunk_str)
                # Flush single-line abstract/val/typealias/import statements without braces
                joined = " ".join(stmt_buf)
                if paren_depth == 0 and (
                    joined.endswith(")")
                    or ";" in chunk_str
                    or re.search(r"\b(class|interface|object|typealias)\b", joined)
                    and ":" not in joined
                    and not joined.rstrip().endswith(",")
                ):
                    pass

        # Flush if line had no continuation and looks like a complete val/var/typealias/class without body
        if depth == 0 and paren_depth == 0 and stmt_buf:
            joined = " ".join(stmt_buf).strip()
            clean_j = _strip_leading_annotations(joined)
            if (
                not joined.endswith(",")
                and not joined.endswith("(")
                and not joined.endswith("->")
                and not joined.endswith(":")
                and not clean_j.startswith("@")
                and (
                    re.match(r".*\b(class|interface|object|typealias)\s+[A-Za-z0-9_`]+", clean_j)
                    or re.match(r".*\b(val|var)\s+[A-Za-z0-9_`.<>]+\s*:", clean_j)
                )
            ):
                # Peek next non-empty line: if it starts with '{', '=', ':', 'where', don't flush yet
                next_nonempty = ""
                for k in range(lineno, len(cleaned_lines)):
                    cand = cleaned_lines[k].strip()
                    if cand:
                        next_nonempty = cand
                        break
                if not next_nonempty.startswith(("{", "=", ":", "where", "by ", "get(", "set(")):
                    flush_stmt()

    if stmt_buf:
        flush_stmt()

    # Collect class/object/interface member names too for import resolution
    return {
        "package": package_name,
        "imports": imports,
        "line_count": line_count,
        "declarations": [d.to_dict() for d in decls],
    }


def iter_loose_kotlin_files() -> Iterable[tuple[str, Path]]:
    """Yield (rel_to_com_example, abs_path) for loose Kotlin files under com/example.

    Skips unpacked copies of packed zip directories if present on disk so packed sources
    are read once from their zips.
    """
    skipped_prefixes = ("lyrics/providers/", "widgets/")
    for root, _, files in os.walk(JAVA_ROOT):
        for fn in sorted(files):
            if not fn.endswith(".kt"):
                continue
            p = Path(root) / fn
            rel = p.relative_to(JAVA_ROOT).as_posix()
            if rel.startswith(skipped_prefixes):
                continue
            yield rel, p


def read_zip_entries(zip_path: Path) -> list[str]:
    with zipfile.ZipFile(zip_path, "r") as zf:
        return sorted(info.filename for info in zf.infolist() if not info.is_dir())


def iter_packed_kotlin_files(zip_name: str) -> Iterable[tuple[str, str]]:
    """Yield (entry_name, text) for .kt entries inside a zip."""
    zp = find_zip(zip_name)
    if zp is None:
        return
    with zipfile.ZipFile(zp, "r") as zf:
        for name in sorted(zf.namelist()):
            if name.endswith(".kt") and not name.endswith("/"):
                yield name, zf.read(name).decode("utf-8", errors="replace")
