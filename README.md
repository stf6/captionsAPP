# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), and **Offline Whisper AI (`whisper.cpp`)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the [**Releases**](https://github.com/stf6/captionsAPP/releases) page.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.6.1)

- **Offline Whisper `base.en` Voice-to-Caption AI (v0.6.1):** Powered by on-device **`whisper.cpp`** (`ggml-base.en.bin`, ~148 MB one-time download) — 100% offline, **zero profanity/NSFW censoring**, automatic punctuation & capitalization, and strong accuracy on soft/slang speech. Pick a separate audio clip, any video file, or any already-imported timeline clip to generate **Voice-Synced** captions with active-word accent highlight, **Script Lock**, and synced multi-track audio mixing.
- **Normal Full-Video Mode + Auto-Trim Montage Mode (v0.6.1):** Uncheck **Auto-Trim All** to switch to **Normal Mode** where entire videos load and play at full original length (skipping unnecessary background re-encoding on long clips), or keep **Auto-Trim All** enabled for fast 1-second aesthetic montages.
- **Visual Gallery Video Picker with Folder & Scroll Memory (v0.6.1):** CapCut-style dark thumbnail grid powered by `MediaStore` + LRU thumbnail caching, album folder tabs, duration & resolution badges, numbered multi-select (`1, 2, 3…`), persistent last folder & scroll position, and a `System Files` fallback.
- **Original (1st Clip) Aspect Ratio + Preview Outline & Magnetic Center Snap (v0.6.1):** Match your canvas and MP4 export to your 1st clip's exact aspect ratio (plus 7 preset ratios), see a crisp thin outline around the active video's exact transformed bounds in preview, and snap cleanly to center X/Y with pink alignment guides and haptic feedback while positioning.
- **CapCut & Filmora-Style Animated Text Designs:** 7 text design styles (*Clean Classic*, *Bold Sticker*, *Neon Glow*, *Frosted Pill*, *Accent Box*, *Gradient Fill* with 5 palettes, *3D Pop*), 7 60fps text animations (*Static*, *Spring Bounce*, *Slide Up*, *Blur Reveal*, *Word Reveal*, *Karaoke Pop*, *Soft Wave*), 1-tap quick text looks, live instant replay on selection, and full WYSIWYG parity on MP4 export.
- **1-Tap Saved Style Presets & Auto-Restore:** Ships with 5 built-in presets plus save/apply/delete for custom presets, automatically restoring your last active look and imported custom fonts on launch.
- **60fps GPU Hypno Overlays & Center Focus Point:** Real-time GPU shaders (`Hypno Spiral`, `Pulse Rings`, `Vortex Tunnel`, `Sacred Mandala`, `Dreamy Aura`) with 5 blend modes plus an anchored iOS-style center focus emoji/dot/ring.
- **Meditative & Binaural Audio Studio:** Procedural 48kHz stereo synthesizer (`432Hz Pad`, `Theta 6Hz Binaural`, `Alpha 10Hz Focus`, `Crystal Bowls`, `Pink Rain & Drone`) plus custom `.mp3`/`.wav`/`.m4a` import, live auditioning, smooth fade in/out, and native multi-track export mixing.
- **Hardware MP4 Export:** Fast Media3 `Transformer` H.264/AAC export (`720p`, `1080p`, `4K`) saved directly to `Movies/CaptionsAPP`.
