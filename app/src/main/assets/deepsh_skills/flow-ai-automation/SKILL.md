---
name: flow-ai-automation
description: Automate Google Flow (labs.google/fx/tools/flow) inside the built-in browser to generate scene images (Nano Banana / Imagen) and AI video clips (Veo), download results, and stitch them into long videos via video_stitch.
---

# Google Flow AI Browser Automation Playbook

Use Deepsh AI Studio's built-in browser (`web_open`, `web_click`, `web_type`, `web_wait_for`, `web_downloads`) to automate `https://labs.google/fx/tools/flow` end-to-end without leaving the app.

## 1. Entry & Session Check
1. Call `web_open` on `https://labs.google/fx/tools/flow`.
2. Inspect the page:
   - If you see Google Sign-In, 2FA, or a "Verify you are human" check, call `hand_to_user` once so the user logs into their Google account normally inside the built-in browser, then resume after they return control.
   - If the Flow project dashboard or prompt composer is visible, proceed directly.

## 2. Mode Selection (Image vs Video / Frame-to-Video)
- Create or open a project in Flow.
- Configure the generator pill before submitting:
  - **Images**: Choose Nano Banana / Imagen + aspect ratio (`9:16` Shorts/Reels or `16:9` YouTube landscape).
  - **Video Clips**: Choose **Text to Video** or **Frames to Video** (Veo / Flow Video), matching `9:16` or `16:9`, and set output count (prefer `1` or `2` per prompt for fast turnaround).
- **Character & Visual Continuity**:
  - First generate or upload the master Character Reference sheet (`3-4` angles on clean backdrop) or use the **last exported keyframe** of Scene N as the **start frame** for Scene N+1 (`Frames to Video`) so characters and outfits stay locked across long multi-minute videos!

## 3. Safe Pacing Law (Prevent Rate-Limit Errors)
- **Never spam simultaneous rapid submissions.** Submit **one prompt at a time**, wait `1.5s–3s` between actions, and use `web_wait_for` (timeout 60–120s) until the generated asset card displays a preview / Download button rather than busy-polling screenshots every second.
- If Flow shows a rate-limit or busy notice, pause cleanly for `15–30s`, then retry calmly. Never attempt to bypass anti-bot challenges; hand to user if prompted.

## 4. Harvesting & Long-Form Movie Assembly (`video_stitch`)
1. Download each finished clip (MP4) or high-res image into browser downloads, check paths via `web_downloads` or `list_files`, and copy into workspace (`clips/shot_01.mp4`, `clips/shot_02.mp4`, ...).
2. For a **long animation or story video (30s–5m+)**:
   - Chain `6–20+` sequential 5–8s clips following your `SHOTS` plan.
   - Generate voiceover audio (`.mp3` / `.m4a` / `.wav`) if needed.
   - Call **`video_stitch`** with the ordered `clips` array + optional `audio_path` + `output_name`. It muxes everything into one continuous 1080p MP4 in `Movies/DeepshAIStudio/` ready for YouTube, Instagram Reels, or CapCut!
