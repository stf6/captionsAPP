# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.7.5)

- **Offline Person Depth Mask & Behind-Subject Body VFX (v0.7.5):** Powered by bundled on-device ML Kit Selfie Segmentation (100% offline, zero extra model downloads). Place **Depth-Effect Text**, **Hypno Overlays**, and 5 procedural GPU Body Energy VFX — **Neon Lightning Heart**, **Luminous Silhouette**, **Radial Energy Pulse**, **Angel Glow Wings**, and **Floating Heart Sparks** — seamlessly behind the person in both live preview and single-pass OpenGL ES MP4 export, with edge-tightness, intensity, speed, and color controls plus a built-in **Neon Heart Depth** preset.
- **Interactive Drag & Resize Captions on Preview (v0.7.0):** Tap any caption directly on the live preview (or toggle `Video | Text` in the framing bar) to show a cyan bounding box with a **bottom-right resize handle** and **top-left center-reset handle**. Drag captions anywhere in `X/Y` with magnetic center snapping, pink alignment crosshairs, and haptic ticks — applying globally across every caption in preview, presets, and MP4 export.
- **Filmora-Style Visual Text Template Cards (v0.7.0):** Browse 12 styled visual template cards filtered by category (`All`, `Glow`, `3D`, `Retro`, `Love`, `Viral`) including **Cyber Neon Glow**, **Inflated 3D**, **Typing Title**, **TV Retro RGB**, **Luminescent Mist**, **Love Hearts**, **Bold Sticker Pop**, **Accent Box**, **3D Depth Hook**, **Dream Gradient**, and **Frosted Glass**.
- **Offline Whisper `base.en` Voice-to-Caption AI:** Powered by on-device **`whisper.cpp`** (`ggml-base.en.bin`, ~148 MB one-time download) — 100% offline, **zero profanity/NSFW censoring**, automatic punctuation & capitalization, and strong accuracy on soft/slang speech.
- **Normal Full-Video Mode + Auto-Trim Montage Mode:** Uncheck **Auto-Trim All** to switch to **Normal Mode** where entire videos load and play at full original length, or keep **Auto-Trim All** enabled for fast 1-second aesthetic montages.
- **Visual Gallery Video Picker with Folder & Scroll Memory:** Dark thumbnail grid powered by `MediaStore` + LRU caching, album folder tabs, duration & resolution badges, numbered multi-select (`1, 2, 3…`), and persistent last folder & scroll position.
- **Original (1st Clip) Aspect Ratio + Preview Video Outline & Center Snap:** Match your canvas and MP4 export to your 1st clip's exact ratio (plus 7 preset ratios), with a thin video outline and magnetic center snapping.
- **1-Tap Saved Style Presets, 60fps GPU Hypno Overlays, Center Focus Point & Binaural Audio Studio:** Auto-restores your last active look and imported custom fonts on launch, mixes procedural 432Hz/Theta/Crystal Bowls or custom audio, and exports hardware-accelerated H.264/AAC MP4s (`720p`, `1080p`, `4K`) straight to `Movies/CaptionsAPP`.
