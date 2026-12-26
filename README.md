# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), and **Vosk Offline AI**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the [**Releases**](https://github.com/stf6/captionsAPP/releases) page.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (Phase 1 + Phase 2 + Phase 3)

- **Adaptive Tablet & Phone Studio UI:** Full 3-pane workspace on tablets/landscape (`Clips` | `Live Preview` | `Captions, FX & Audio`) and compact tabbed layout on phones.
- **Offline English Voice-to-Caption AI (Phase 3B):** Powered by on-device **Vosk (`0.3.75`)** with a one-time ~40 MB English model download. Pick a **separate audio clip** (`.mp3`/`.wav`/`.m4a`), pick **any video file** to extract its audio track, or tap any **already-imported video clip** to transcribe with exact word-level timestamps. Supports **Clip-Synced** vs **Voice-Synced** caption timing, optional **active spoken-word accent highlight**, **Script Lock** (aligning your clean edited script with `*pink*` / `_italic_` to exact voice timing), and native multi-track voiceover mixing in both preview and MP4 export.
- **1-Tap Saved Style Presets & Auto-Restore (Phase 3A):** Ships with 4 built-in presets (*Pink Serif Hypno*, *Minimal White Reels*, *Center Focus Dream*, *Deep Theta Velvet*) plus save/apply/delete for custom presets. Automatically restores your last active look and imported custom fonts when reopening the app.
- **Instant Multi-Clip Import + Dynamic Trim-Slice Engine:** Fast direct import for 60+ clips with a toggleable background optimizer that encodes only each clip's active trim slice (~200ms/clip) to clean 30fps H.264 while auto-skipping baked-in static thumbnail intros.
- **Per-Clip Length, Trim Windows & Manual Reorder:** Global Auto-Trim plus always-visible individual clip length overrides, draggable pink trim-window sliders, drag-handle (`≡`) reordering, and quick `#` jump-to-position dialog.
- **Interactive Pinch-to-Zoom & Drag-to-Pan Preview:** Pinch and drag any clip directly inside the preview frame to reframe mismatched aspect ratios (with `Fit` and `Reset` shortcuts), rendered identically on export via OpenGL `MatrixTransformation`.
- **Smart Clip Duplication Toolkit:** `+1` duplicate, `+5` staggered slices, `Dup All (×2)`, `Fill to Captions`, `Spread Trims`, and smart `Shuffle`.
- **Auto-Split Captions & Per-Word Styling:** Split by `1–4` words or `1 line` per clip with `*pink*` and `_italic_` inline shortcuts, one-tap word color styling, offline serif fonts, and persistent custom `.ttf` / `.otf` font import.
- **Center Focus Point (iOS Style Emoji):** Anchor a crisp 160×160 Apple-style emoji, glowing dot, or concentric ring dead center while captions automatically flow below it.
- **60fps GPU Hypno Overlays:** Real-time GPU shaders (`Hypno Spiral`, `Pulse Rings`, `Vortex Tunnel`, `Sacred Mandala`, `Dreamy Aura`) with 5 blend modes, opacity, speed, density, tint color, and reverse spin — rendered via AGSL `RuntimeShader` in preview and OpenGL ES 2.0 `HypnoGlEffect` in export.
- **Meditative & Binaural Audio Studio:** Procedural 48kHz stereo synthesizer (`432Hz Pad`, `Theta 6Hz Binaural`, `Alpha 10Hz Focus`, `Crystal Bowls`, `Pink Rain & Drone`) plus custom `.mp3`/`.wav`/`.m4a` import, live auditioning, smooth fade in/out, and native multi-track mixing during MP4 export.
- **Hardware MP4 Export:** Fast Media3 `Transformer` H.264/AAC export (`720p`, `1080p`, `4K`) across 7 aspect ratios saved directly to `Movies/CaptionsAPP`.
