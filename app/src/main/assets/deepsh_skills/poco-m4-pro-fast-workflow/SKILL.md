---
name: poco-m4-pro-fast-workflow
description: HyperOS V816 (Android 13, 1080x2400 @ 345dpi, 3-button nav, Mint IME) fast screen-reading, instant typing, package map, and file-picker workflow for POCO M4 Pro 4G.
---

# POCO M4 Pro 4G (2201117PI / miel) Workflow Skill

## 1. Screen Geometry & HyperOS V816
- **System:** HyperOS V816 (Android 13, SDK 33), POCO M4 Pro 4G.
- **Display:** `1080x2400` physical, **override `345 dpi`**. Elements look compact (~15-25 items/screen). **Always act by element ID/index**, never guess `x,y` unless unlabeled.
- **Usable Window:** `y = 93..2205`. Bottom `y = 2205..2400` is **3-button navbar (`NAV=0`)**. Never swipe near `y > 2180` or `y < 100`. Use `press_key("back"|"home"|"recents")` directly.
- **Permission Dialogs:** HyperOS runtime prompts come from `com.lbe.security.miui`.

## 2. Instant Typing & Mint Keyboard (`com.preff.kb.xm`)
- **NEVER tap soft-keyboard keys.** Always call `type_text` directly — the automation engine injects text cleanly without pecking keys.
- **Keyboard Shrink Trap:** When the Mint Keyboard opens, visible viewport shrinks to **`y <= 1366`**, hiding lower `Save`/`Next`/`Generate` buttons. If a bottom button vanishes after typing, press `back` ONCE to hide IME, or `scroll` down.
- **Chrome/WebViews (`com.android.chrome`):** `submit=true` often fails in AI/web inputs (ChatGPT/Gemini/ElevenLabs/Flow). Prefer built-in browser (`web_*`) when possible, or explicitly tap the visible Send/Arrow/Generate button after typing.
- **Stubborn Rich Editors:** Use `clipboard_rw(action="write", text=...)` -> `long_press` -> tap `Paste`.

## 3. Direct App Launch & Package Map
- **Skip Drawer Scrolling:** Always use `open_app(package=...)` (`fresh=true` for a clean start) or deep URI instead of swiping app drawers.
- **Browser & AI:** Chrome `com.android.chrome`, ChatGPT `com.openai.chatgpt`, Gemini `com.google.android.apps.bard`, Grok `ai.x.grok`, Whisk `com.google.android.apps.labs.whisk`, AntiGem `ai.antigem`, Deepsh AI Studio `com.deepsh.aistudio`.
- **Creator & Media:** CapCut `com.lemon.lvoverseas`, PicsArt `com.picsart.studio`, Screen Recorder `com.miui.screenrecorder`, Gallery `com.miui.gallery`, Notes `com.miui.notes`.
- **Social & Files:** YouTube `com.google.android.youtube`, Instagram `com.instagram.android`, Facebook `com.facebook.katana`, Pinterest `com.pinterest`, Telegram `org.telegram.messenger`, WhatsApp `com.whatsapp`, Snaptube `com.snaptube.premium`, Files `com.google.android.apps.nbu.files`, ZArchiver `ru.zdevs.zarchiver`.

## 4. Pickers, Files & Zero-Waste Speed
- **Use Built-in Sandbox & Browser First:** Prefer `web_*`, `read_file`, `write_file`, `run_command`, `video_link_info`, `video_stitch`, `screen_record`, and `clipboard_rw` before switching out to external apps.
- **Upload Pickers (`documentsui` / `photopicker`):** In Google Photo Picker, tap overflow menu -> `Browse...` for ZIPs/Downloads. In `documentsui`, tap top Search or drawer -> `Downloads` instead of long scrolling.
- **Smart Waits:** Use `web_wait_for` or a clean single wait (`5000..15000ms`) during exports/downloads instead of tiny rapid retry loops.
