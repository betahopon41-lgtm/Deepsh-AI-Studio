---
name: video-link-clone-studio
description: Analyze any public YouTube, Shorts, Instagram, Pinterest, or direct MP4 link via video_link_info and keyframes to produce structured 4-section clone/remake AI video prompts or reproduce shown tutorials step-by-step.
---

# Video Link Analyzer, Clone Prompt Builder & Tutorial Reproducer

Use this skill whenever the user pastes a public video link (YouTube, YouTube Shorts, Instagram Reel, Pinterest Video Pin, Facebook, or direct MP4 URL) OR attaches a video/image/PDF and asks to:
1. Understand & summarize what is in the video,
2. Create detailed **clone / remake AI video prompts** (for Google Flow / Seedance 2.0 / Kling / Veo / Wan / Sora), or
3. Watch a tutorial/workflow video and **perform the same task step-by-step** inside phone apps or browser.

> **Access Policy**: Operate strictly on publicly accessible content (public metadata, public captions, accessible streams, thumbnails, or user-provided/recorded clips). If a link requires login, private account access, or shows a CAPTCHA/anti-bot screen, hand control to the user once rather than bypassing protections.

## Step 1: Extract Transcript, Metadata & Visual Keyframes
1. Call **`video_link_info`** with the URL (`sample_frames = 8`, `download_clip = true`).
   - This fetches title, author, description, public timed transcript (`[mm:ss] ...`), video dimensions/duration, direct MP4 (saved as `ref_video.mp4` in workspace when available), AND visual keyframes.
2. If `ref_video.mp4` was downloaded and you need closer inspection of a specific timestamp, call `video_frames` on specific timestamps or `audio_transcribe` on the audio track!
3. If the platform did not expose a direct public MP4/transcript (only thumbnail), open the public URL in `web_open` to read page captions/comments/carousel notes or ask the user to share/screen-record the clip.
4. For attached PDFs or screenshots/images, read text + inspect pages directly before writing prompts or acting.

## Step 2A: Generating Clone / Remake Prompts (Mandatory 4-Section Format)
Read `references/effects-breakdown-reference.txt` first so every technical cue matches production quality. Always output **all 4 sections in exact order**:

1. **Section 1: SHOT-BY-SHOT EFFECTS TIMELINE**
   - `SHOT [N] ([start–end]) — [Shot Name]`
   - `EFFECT:` stacked exact names (e.g., `speed ramp (deceleration) + digital zoom (scale-in)`)
   - Concrete camera lens (`24mm wide` / `85mm macro`), angle, lighting (`rim light`, `warm tungsten`, `natural golden hour`), subject action, speed percentage (`20–25% slow-mo`), and exit/enter transition (`whip pan`, `bloom flash`, `match cut`).
   - Flag the hero moment as `SIGNATURE VISUAL EFFECT`.
2. **Section 2: MASTER EFFECTS INVENTORY** (numbered list with usage counts + shot numbers + role).
3. **Section 3: EFFECTS DENSITY MAP** (`[range] = HIGH/MEDIUM/LOW DENSITY (effects list — N effects)`).
4. **Section 4: ENERGY ARC** (`Act 1 Hook`, `Act 2 Development & Signature Beat`, `Act 3 Resolution`).

Also provide ready-to-paste **per-shot Google Flow / Veo / Seedance prompts** (clean English, keeping original visual rhythm while swapping topic/subject as requested by user).

## Step 2B: Reproducing a Video Tutorial Inside Apps
When the user says "watch this video and do the same workflow":
1. Merge the timed transcript + observed visual keyframes into an exact ordered step checklist (`1..K`: exact app/website, exact menus, settings, text typed, export format).
2. Execute the steps autonomously across Deepsh AI Studio's built-in browser or phone apps (`open_app`, `tap`, `type_text`, `web_*`), adapting calmly if UI layout differs slightly on the device, and confirm every major milestone via screenshots/tool verification.
