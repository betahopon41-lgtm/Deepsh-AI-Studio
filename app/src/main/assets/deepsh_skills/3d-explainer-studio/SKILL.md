---
name: 3d-explainer-studio
description: Build viral 1080x1920 3D construction & explainer animations as self-contained Three.js HTML files using scripts/build_prompt.py, validate_animation_html.py, and screen recording or MP4 export.
---

# 3D Explainer Animation Studio (2-Prompt Workflow)

Create vertical (`1080x1920`) low-poly / engineered 3D assembly & explainer Shorts as a single self-contained Three.js `0.160.0` HTML file with deterministic `window.DURATION` and `window.renderAt(t)` frame rendering.

## Workflow
1. **Generate Customized Master Prompt (or HTML Directly)**:
   - Run `python3 scripts/build_prompt.py --subject "<Exact Model/Topic>" --duration 20 --accent "<Color Hex>"` inside this skill folder, OR read `resources/master-prompt.txt` and `resources/prompt-templates.md`.
   - Always check factual accuracy (years, counts, labels) and obey `references/technical-contract.md` (deterministic `window.renderAt(t)`, `window.DURATION`, no accidental `requestAnimationFrame` loop inside headless capture).
2. **Validate Contract**:
   - Run `python3 scripts/validate_animation_html.py path/to/animation.html`.
   - Fix any contract errors before previewing or exporting.
3. **Preview & Visual Defect Fix Pass**:
   - Open the HTML alongside `resources/local-preview.html` inside the built-in browser (`web_open` / `open_miniapp` or inspect via headless screenshot keyframes `0%, 25%, 50%, 75%, 100%`).
   - List every visual defect (floating parts, clipping labels, orbit angle, contrast) as a numbered list and patch the HTML cleanly, then re-run `validate_animation_html.py`.
4. **Capture MP4 & Voiceover**:
   - Export via Short Exporter OR preview fullscreen inside the built-in browser while running native **`screen_record`** (`action = "start"`, play full `window.DURATION`, `action = "stop"`).
   - Optionally generate voiceover MP3 and mux via **`video_stitch`**!
