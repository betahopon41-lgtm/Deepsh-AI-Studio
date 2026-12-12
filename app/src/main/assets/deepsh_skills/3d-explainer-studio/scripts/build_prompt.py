#!/usr/bin/env python3
"""Build a ready-to-use Prompt 1 for the 3D Explainer Animation workflow."""

from __future__ import annotations

import argparse
from pathlib import Path


def build_prompt(
    subject: str,
    duration: int = 20,
    accent: str | None = None,
    facts: list[str] | None = None,
) -> str:
    accent_clause = (
        f" with one strong accent colour ({accent})"
        if accent
        else " with one strong accent colour"
    )
    facts_line = (
        "Facts to show: pick the 5 or 6 most important true facts about the subject "
        "(years, sizes, numbers, names) and show them in the labels and in a stats strip at the end."
    )
    if facts:
        bullets = "\n".join(f"  - {item}" for item in facts)
        facts_line += f"\nVerified facts to include:\n{bullets}"

    return (
        "Create a viral-quality vertical 3D animation as ONE self-contained HTML file "
        "about this subject:\n"
        f"SUBJECT: {subject}\n"
        "Style: the popular 3D explainer Shorts - a clean low-poly scene in soft "
        f"white/grey{accent_clause}, soft shadows, a cinematic slowly orbiting camera, "
        "the subject assembling or working step by step with short white labels that "
        "point to its parts. Add a title at the top and a short caption for every step.\n"
        f"{facts_line}\n\n\n"
        "Technical contract (must follow exactly):\n"
        '- Use three.js 0.160.0 via an importmap: "three": '
        '"https://cdnjs.cloudflare.com/ajax/libs/three.js/0.160.0/three.module.min.js". '
        "No other external files, images or fonts.\n"
        "- Canvas 1080x1920 (portrait).\n"
        "- Do NOT animate with requestAnimationFrame. Instead define "
        f"window.DURATION = {duration} (seconds) and window.renderAt(t) that draws the "
        "exact frame for time t deterministically (same t = same frame). I will call "
        "renderAt for every frame myself.\n"
        "- Text labels can be HTML overlays positioned by projecting 3D points.\n"
        "Make it look as impressive, polished and satisfying as possible. Output only "
        "the complete HTML file.\n"
    )


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Generate Prompt 1 with the exact Technical Contract."
    )
    parser.add_argument(
        "--subject",
        required=True,
        help="Subject and era/model (e.g., 'How the 2026 Land Rover Defender Was Built').",
    )
    parser.add_argument(
        "--duration",
        type=int,
        default=20,
        help="Animation duration in seconds for window.DURATION (default: 20).",
    )
    parser.add_argument(
        "--accent",
        default=None,
        help="Optional accent colour (e.g., 'Crimson Red (#C81E1E)').",
    )
    parser.add_argument(
        "--fact",
        action="append",
        dest="facts",
        default=[],
        help="Optional verified fact to include (can be passed multiple times).",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=None,
        help="Optional file path to write the generated prompt.",
    )
    args = parser.parse_args()

    if args.duration <= 0:
        parser.error("--duration must be a positive integer.")

    prompt = build_prompt(
        subject=args.subject,
        duration=args.duration,
        accent=args.accent,
        facts=args.facts,
    )

    if args.out:
        args.out.write_text(prompt, encoding="utf-8")
        print(f"Wrote prompt to {args.out}")
    else:
        print(prompt, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
