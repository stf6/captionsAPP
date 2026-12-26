# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), and **Vosk Offline AI**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the [**Releases**](https://github.com/stf6/captionsAPP/releases) page.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.6.0)

- **Built-In Visual Gallery Video Picker (v0.6.0):** Replaces Android's file browser with an in-app CapCut-style dark thumbnail grid powered by `MediaStore` + LRU thumbnail caching, album folder tabs (`All`, `Camera`, `Downloads`, etc.), duration & resolution badges, numbered multi-select (`1, 2, 3…`), and a `System Files` fallback. Also powers single-video selection for Voice-to-Caption AI.
- **CapCut & Filmora-Style Animated Text Designs (v0.6.0):** 7 text design styles (*Clean Classic*, *Bold Sticker*, *Neon Glow*, *Frosted Pill*, *Accent Box*, *Gradient Fill* with 5 palettes, *3D Pop*), 7 60fps text animations (*Static*, *Spring Bounce*, *Slide Up*, *Blur Reveal*, *Word Reveal*, *Karaoke Pop*, *Soft Wave*), 1-tap quick text looks, live instant replay on selection, and full WYSIWYG parity on MP4 export.
- **Offline English Voice-to-Caption AI:** Powered by on-device **Vosk (`0.3.75`)** with a one-time ~40 MB English model download. Pick a separate audio clip, any video file, or any already-imported timeline clip to transcribe with exact word-level timestamps, **Voice-Synced** caption timing, active spoken-word highlight, **Script Lock**, and synced multi-track voice mixing.
- **1-Tap Saved Style Presets & Auto-Restore:** Ships with 5 built-in presets (*Pink Serif Hypno*, *Viral Sticker Pop*, *Minimal White Reels*, *Center Focus Dream*, *Deep Theta Velvet*) plus save/apply/delete for custom presets. Automatically restores your last active look and imported custom fonts on launch.
- **Dynamic Trim-Slice Engine & Clip Toolkit:** Fast direct import for 60+ clips with a toggleable background optimizer that encodes only each clip's active trim slice (~200ms/clip) to clean 30fps H.264 while auto-skipping static thumbnail intros, plus per-clip length overrides, drag-handle (`≡`) reordering, pinch-to-zoom/pan framing, and smart duplication.
- **Center Focus Point (iOS Style Emoji):** Anchor a crisp 160×160 Apple-style emoji, glowing dot, or concentric ring dead center while captions automatically flow below it.
- **60fps GPU Hypno Overlays:** Real-time GPU shaders (`Hypno Spiral`, `Pulse Rings`, `Vortex Tunnel`, `Sacred Mandala`, `Dreamy Aura`) with 5 blend modes, opacity, speed, density, tint color, and reverse spin — AGSL `RuntimeShader` in preview and OpenGL ES 2.0 `HypnoGlEffect` in export.
- **Meditative & Binaural Audio Studio:** Procedural 48kHz stereo synthesizer (`432Hz Pad`, `Theta 6Hz Binaural`, `Alpha 10Hz Focus`, `Crystal Bowls`, `Pink Rain & Drone`) plus custom `.mp3`/`.wav`/`.m4a` import, live auditioning, smooth fade in/out, and native multi-track export mixing.
- **Hardware MP4 Export:** Fast Media3 `Transformer` H.264/AAC export (`720p`, `1080p`, `4K`) across 7 aspect ratios saved directly to `Movies/CaptionsAPP`.
