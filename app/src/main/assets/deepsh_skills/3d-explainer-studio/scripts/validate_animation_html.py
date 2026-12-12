#!/usr/bin/env python3
"""Validate generated 3D animation HTML against the Technical Contract."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

REQUIRED_THREE_URL = (
    "https://cdnjs.cloudflare.com/ajax/libs/three.js/0.160.0/three.module.min.js"
)
EXTERNAL_URL_RE = re.compile(r"""https?://[^\s"'`<>)]+""", re.IGNORECASE)
DISALLOWED_EXT_TAGS_RE = re.compile(
    r"""<(?:img|link)\b[^>]+(?:src|href)\s*=\s*["']https?://""",
    re.IGNORECASE,
)


def strip_comments_for_raf(html: str) -> str:
    """Remove HTML and JS comments so comments mentioning requestAnimationFrame do not false-positive."""
    no_html = re.sub(r"<!--.*?-->", "", html, flags=re.DOTALL)
    no_block = re.sub(r"/\*.*?\*/", "", no_html, flags=re.DOTALL)
    return re.sub(r"(^|[\s;])//[^\n]*", r"\1", no_block, flags=re.MULTILINE)


def validate_html(html: str) -> tuple[list[str], list[str]]:
    errors: list[str] = []
    warnings: list[str] = []

    if "<html" not in html.lower() or "</html>" not in html.lower():
        errors.append("File does not look like a complete HTML document.")

    # 1. Importmap with exact Three.js 0.160.0 module URL
    if 'type="importmap"' not in html and "type='importmap'" not in html:
        errors.append('Missing <script type="importmap"> block.')
    if REQUIRED_THREE_URL not in html:
        errors.append(f"Missing required Three.js 0.160.0 URL: {REQUIRED_THREE_URL}")

    # 2. No unauthorized external URLs (fonts, images, other CDNs)
    urls = set(EXTERNAL_URL_RE.findall(html))
    extra_urls = sorted(u for u in urls if u != REQUIRED_THREE_URL)
    if extra_urls:
        errors.append(
            "Found disallowed external URL(s) (contract forbids external files/images/fonts): "
            + ", ".join(extra_urls[:5])
        )
    if DISALLOWED_EXT_TAGS_RE.search(html):
        errors.append("Found external <img> or <link> tag referencing http(s)://.")

    # 3. Canvas 1080x1920 portrait
    if "1080" not in html or "1920" not in html:
        errors.append("Missing 1080x1920 portrait canvas dimensions.")

    # 4. Deterministic window.DURATION and window.renderAt(t)
    if not re.search(r"\bwindow\.DURATION\s*=", html):
        errors.append("Missing `window.DURATION = ...` definition.")
    if not re.search(r"\bwindow\.renderAt\s*=", html) and not re.search(
        r"\bfunction\s+renderAt\b", html
    ):
        errors.append("Missing `window.renderAt` definition.")

    # 5. No requestAnimationFrame
    cleaned = strip_comments_for_raf(html)
    if re.search(r"\brequestAnimationFrame\b", cleaned):
        errors.append(
            "Found `requestAnimationFrame` in code; animation must be driven purely by window.renderAt(t)."
        )

    # Helpful non-fatal warnings
    if "preserveDrawingBuffer" not in html:
        warnings.append(
            "Tip: `preserveDrawingBuffer: true` on WebGLRenderer improves frame-capture reliability."
        )
    if "project(" not in html:
        warnings.append(
            "Tip: No `.project(camera)` call detected; verify 3D labels stay aligned with 3D parts."
        )

    return errors, warnings


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Validate an animation HTML file against the 3D Explainer Technical Contract."
    )
    parser.add_argument("html_file", type=Path, help="Path to generated HTML file.")
    args = parser.parse_args()

    if not args.html_file.is_file():
        print(f"ERROR: File not found: {args.html_file}", file=sys.stderr)
        return 2

    html = args.html_file.read_text(encoding="utf-8", errors="replace")
    errors, warnings = validate_html(html)

    if warnings:
        for w in warnings:
            print(f"WARN: {w}")

    if errors:
        for e in errors:
            print(f"FAIL: {e}")
        return 1

    print(f"PASS: {args.html_file} satisfies the Technical Contract.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
