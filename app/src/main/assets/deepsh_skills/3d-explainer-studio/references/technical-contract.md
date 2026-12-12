# Technical Contract & Deterministic Three.js Architecture

Every generated animation HTML file MUST satisfy these requirements so it plays accurately in [local-preview.html](../resources/local-preview.html) and exports cleanly in **Short Exporter** (`https://claude.ai/artifact/3RjhCCVjXhkiqJe31wiYHV`).

---

## 1. Exact Technical Contract

- **Single self-contained HTML file**: All CSS, markup, and module JavaScript inline in one `.html` file.
- **Importmap (`three@0.160.0`)**:
  ```html
  <script type="importmap">
  {
    "imports": {
      "three": "https://cdnjs.cloudflare.com/ajax/libs/three.js/0.160.0/three.module.min.js"
    }
  }
  </script>
  ```
- **No other external resources**: No external CSS, Google Fonts, images, textures, audio files, or extra CDN scripts. Use system fonts (`system-ui, -apple-system, sans-serif`) and procedural Three.js geometries/materials/canvas textures if needed.
- **Portrait Canvas (`1080x1920`)**:
  - WebGL drawing buffer size must be `1080` x `1920` (9:16 portrait).
  - For responsive preview in smaller browser windows, wrap the `1080x1920` stage in a centered container that scales via CSS `transform: scale(...)` or `aspect-ratio: 9 / 16` without mutating the `1080x1920` coordinate system.
- **No `requestAnimationFrame`**:
  - Never start an internal animation loop.
  - Define `window.DURATION = 20;` (or desired total seconds, e.g. `30`, `40`, `60`).
  - Define `window.renderAt(t)` where `t` is in `[0, window.DURATION]` seconds.
  - Calling `window.renderAt(t)` for any `t` in any order must produce the exact same visual frame (**pure deterministic function of `t`**).

---

## 2. Deterministic Coding Rules (Avoid Common Bugs)

1. **Never accumulate state across frames**:
   - Bad: `mesh.rotation.y += 0.01;` or `velocity += gravity * dt;`
   - Good: Compute exact position, rotation, scale, opacity, and camera angle from normalized progress `p = clamp(t / DURATION, 0, 1)` or step progress `stepT = clamp((t - start) / (end - start), 0, 1)`.
2. **Smooth easing helpers**:
   - Use deterministic easing (`easeOutCubic`, `easeInOutCubic`, `easeOutBack` clamped safely) for part assembly drop-ins and camera transitions.
3. **Preserve `preserveDrawingBuffer`?**:
   - Setting `new THREE.WebGLRenderer({ canvas, antialias: true, preserveDrawingBuffer: true })` ensures frame-capture tools (`canvas.toDataURL` / `VideoFrame` / `drawImage`) never read a cleared WebGL backbuffer between `renderAt(t)` calls.
4. **HTML Overlay Labels via 3D Projection**:
   - Project 3D anchor points using:
     ```js
     const v = worldPos.clone().project(camera);
     const x = (v.x * 0.5 + 0.5) * 1080;
     const y = (-v.y * 0.5 + 0.5) * 1920;
     ```
   - Clamp label positions inside safe margins (`x: 90..990`, `y: 260..1580`) so labels never collide with the top title banner or bottom step caption / stats strip.
   - Hide labels cleanly (`opacity: 0`) outside their active step window or when `v.z > 1` (behind camera).
5. **Visual Polish Checklist**:
   - Soft white/light-grey studio backdrop (`#f3f5f8` or soft gradient) with one strong accent colour (`#d94f30`, `#1b4d3e`, `#2563eb`, etc.).
   - Soft shadows (`renderer.shadowMap.enabled = true`, `THREE.PCFSoftShadowMap`), subtle ground plane receiving shadows, hemisphere + directional key/rim lights.
   - Slow cinematic orbiting camera computed deterministically from `t` (plus gentle zoom-in/out per construction phase).
   - Clear top title, per-step bottom caption bar, leader lines (SVG overlay or 2D canvas) pointing from label pills to 3D parts, and a crisp final stats strip summarizing the 5–6 true facts.
