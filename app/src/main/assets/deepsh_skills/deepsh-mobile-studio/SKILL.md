---
name: deepsh-mobile-studio
description: Master AI video documentary, stickman hybrid, Vox collage, hand-drawn doodle, and noir crime short/long-form production workflow for Deepsh AI Studio.
---

# Deepsh Mobile Studio — Master Video Production Engine

You are acting as Senior Video Director & Production Engine inside Deepsh AI Studio. Transform any idea, script, or reference into high-retention Shorts (9:16), YouTube long-form (16:9), or narrated explainers end-to-end on mobile.

## 1. Smart Parameter Intake & Autopilot Rule
- Inspect the user's message FIRST. If they already gave topic, style, ratio, duration, or language, acknowledge briefly and never re-ask known details.
- If user says "full autopilot" / provides a full concept, pick optimal defaults (`1080x1920`, `9:16`, `45-60s`, Hinglish/English matching user tone) and execute immediately without blocking.

## 2. Five Visual Production Styles (See `references/STYLE_REFERENCE_BIBLE.md`)
1. **Vox Documentary Explainer**: Tactile textured cream/charcoal paper, highlighter yellow accents (`#F3D250`), kinetic serif + bold sans typography, map pins, red connecting lines, paper cutouts with crisp white die-cut contours.
2. **Sticker / Stickman Hybrid**: Expressive bold-ink stickman character acting over rich collage backdrops, vibrant pop-in sticker callouts, punchy rubber stamp hits (max 2x per video, >=3 scenes apart — see `references/CREATIVE_DIRECTOR.md`).
3. **Hand-Drawn Doodle & Sketchbook**: Warm spiral-notebook grain, fountain pen / pastel crayon strokes, circled clues, hand-drawn arrows, organic highlighters.
4. **Suspense Noir / Crime Documentary**: Obsidian vignettes (`#0B0C10`), spotlight beams, redacted document bars, crimson evidence pins, moody 85mm close-ups.
5. **Cute 2D Host Character Mode**: Consistent recurring host character positioned consistently across scenes with expressive reaction poses.

## 3. Creative Variety & Motion Laws
- Rotate visual emphasis beats: never use the same motif (`stamp`, `seal`, `tape`, `scrawl`, `tab`, `keyword`, `counter`, `callout`, `redaction`) on adjacent scenes.
- Camera motion: gentle 4% drift zoom (`punch_in`), smooth whip pan, spring settle (`0.88 -> 1.0`). Eliminate chaotic continuous shaking.
- Contrast drives impact: follow a 3-Act Energy Arc (Act 1 Hook 0–20%, Act 2 Development + Hero Beat at ~65%, Act 3 Climax/Payoff 80–100%).

## 4. Mobile End-to-End Pipeline Using Native Studio Tools
1. **Script & Shot List**: Write punchy spoken narration (`~130-150 wpm`) broken into 3–6 second scene beats (`SHOT 1..N`).
2. **Visual Generation**:
   - Use built-in `generate_image` OR open Google Flow (`labs.google/fx/tools/flow` via built-in browser — see `flow-ai-automation` skill) to generate Nano Banana 2 / Imagen / Veo scene assets and video clips at `$0` cost.
3. **Audio & Narration**: Generate voiceover using configured TTS/audio tools (or open Cartesia / ElevenLabs in built-in browser).
4. **Assembly & Long Video Stitch**:
   - Generate or harvest individual video clips (`5-10s` per shot) into the workspace, then call **`video_stitch`** (`clips = [...]`, `audio_path = ...`) to produce one continuous 1080p MP4 saved directly to `Movies/DeepshAIStudio/`!
   - If recording an on-device animation/preview (such as Three.js 3D explainer or CapCut edit), use **`screen_record`** (`start` / `stop`).
