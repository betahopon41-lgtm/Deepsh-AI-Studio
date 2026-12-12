# Prompt Templates (2-Prompt + Voiceover Method)

---

## Template A: Master Prompt (Direct Parameterized Version)

Replace `{{SUBJECT}}`, `{{ACCENT_COLOR}}`, `{{DURATION}}`, and `{{FACTS}}` (or leave facts open for the model to pick 5–6 verified facts, then fact-check them).

```text
Create a viral-quality vertical 3D animation as ONE self-contained HTML file about this subject:
SUBJECT: {{SUBJECT}}
Style: the popular 3D explainer Shorts - a clean low-poly scene in soft white/grey with one strong accent colour ({{ACCENT_COLOR}}), soft shadows, a cinematic slowly orbiting camera, the subject assembling or working step by step with short white labels that point to its parts. Add a title at the top and a short caption for every step.
Facts to show: pick the 5 or 6 most important true facts about the subject (years, sizes, numbers, names) and show them in the labels and in a stats strip at the end.
{{FACTS}}

Technical contract (must follow exactly):
- Use three.js 0.160.0 via an importmap: "three": "https://cdnjs.cloudflare.com/ajax/libs/three.js/0.160.0/three.module.min.js". No other external files, images or fonts.
- Canvas 1080x1920 (portrait).
- Do NOT animate with requestAnimationFrame. Instead define window.DURATION = {{DURATION}} (seconds) and window.renderAt(t) that draws the exact frame for time t deterministically (same t = same frame). I will call renderAt for every frame myself.
- Text labels can be HTML overlays positioned by projecting 3D points.
Make it look as impressive, polished and satisfying as possible. Output only the complete HTML file.
```

---

## Template B: Tutorial's 2-Step Subject Adaptation Prompt

Use this when you want an LLM (Claude / ChatGPT / Gemini) to rewrite the creative brief for a new subject before pasting into Google AI Studio (Gemini 4 Hydrogen), then append the exact **Technical contract** block at the bottom:

```text
Rewrite the prompt below for a new subject: "{{SUBJECT}}" (specify exact model/era: e.g., modern 2026 version vs original historic version).
Break the assembly into 5–6 clear visual steps with accurate, verified facts (years, sizes, numbers, names).
Keep the same clean low-poly 3D explainer Shorts style (soft white/grey with one strong accent colour, soft shadows, slowly orbiting camera, pointing white labels, top title, step captions, and closing stats strip).

Base prompt to adapt:
Create a viral-quality vertical 3D animation as ONE self-contained HTML file about this subject:
SUBJECT: How the Eiffel Tower Was Built
Style: the popular 3D explainer Shorts - a clean low-poly scene in soft white/grey with one strong accent colour, soft shadows, a cinematic slowly orbiting camera, the subject assembling or working step by step with short white labels that point to its parts. Add a title at the top and a short caption for every step.
Facts to show: pick the 5 or 6 most important true facts about the subject (years, sizes, numbers, names) and show them in the labels and in a stats strip at the end.
```

*(Then append the exact `Technical contract (must follow exactly): ...` block from [master-prompt.txt](./master-prompt.txt).)*

---

## Template C: Prompt 2 — Visual Defect & Fact Fix Checklist

Preview the generated HTML across `0%`, `25%`, `50%`, `75%`, and `100%` of `DURATION`. Send a plain numbered list of every visible error as Message 2:

```text
Fix these specific issues in the single self-contained HTML file while keeping the exact same Technical contract (Three.js 0.160.0 importmap, 1080x1920 canvas, deterministic window.DURATION = {{DURATION}} and window.renderAt(t), no requestAnimationFrame):

1. [Geometry / Model Accuracy]: e.g., Make the silhouette match the [exact year/model], fix floating [part name] so it sits flush on [parent part].
2. [Labels & Leader Lines]: e.g., Separate overlapping labels at t=8s–12s and keep all label boxes inside the 1080x1920 safe area.
3. [Camera & Framing]: e.g., Pull the camera slightly back during the final step so the top title and bottom stats strip never overlap the 3D model.
4. [Facts & Captions]: e.g., Correct the launch year to [verified year] and update the stats strip number to [verified stat].

Output only the complete updated HTML file.
```

---

## Template D: Timed Voiceover Script Prompt

Paste after finalizing Prompt 1/Prompt 2 so narration matches the exact video duration and step sequence:

```text
Write a tight, engaging voiceover script for the exact {{DURATION}}-second 3D explainer animation above.

Requirements:
- Total length must fit comfortably inside {{DURATION}} seconds when spoken at a natural energetic Shorts pace (~2.3 to 2.6 words per second).
- Include timestamp cues [0:00 - 0:XX] aligned with each visual construction step and the final stats strip.
- Match every fact, year, size, and name shown on screen.
- Output:
  1. Timestamped breakdown (for syncing in video editor / ffmpeg)
  2. Clean plain-text narration paragraph (ready to paste directly into TTS such as Google AI Studio Audio / Gemini TTS or ElevenLabs).
```
