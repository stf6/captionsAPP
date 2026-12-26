# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`** (~28.5 MB slim ARM64 build).
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.8.7)

- **Persistent Multi-Box Watermarks Studio (v0.8.7):** Add multiple persistent watermark text boxes that stay visible for the entire video length — automatically synced to your selected caption font — each with its own **WordArt style** (all 19 styles including Neon, Gold/Liquid Chrome, Rainbow Prism, Fire, Hollow Neon, 3D), **Animation** (*Static*, *Gentle Float*, *Breathe Pulse*, *Slow Drift*, *Edge Bounce*, *Shimmer Glow*, *Soft Sway*), **GPU Blend Mode** (*Normal*, *Screen*, *Overlay*, *Add / Glow*, *Soft Light*, *Lighten*, *Multiply*, *Difference* rendered natively in both preview and OpenGL ES MP4 export), tint color, opacity, X/Y position, size, and rotation.
- **Rainbow Hypno Spiral VFX & 24 High-Craft Text Templates (v0.8.6):** Shimmering Rainbow Hypno Spiral behind-subject & full-screen GPU shader + 24 visual template cards across 8 categories (`All`, `Neon`, `Glow`, `Metallic`, `3D`, `Retro`, `Love`, `Viral`) and 19 procedural text FX.
- **Left-Aligned Full-Width NLE Timeline, Live Top-Bar App Accent Color Switcher, Side-Squeezable Preview Text Box & Dynamic Line Wrap, `X / clip` + `By line break (↵)` Splitting, and `aa / Aa / AA / As typed` Casing (v0.8.5).**
- **Slim ARM64 APK (~28.5 MB), Collapsible Right Inspector Buttons, Offline Whisper `base.en` Voice-to-Caption AI, Normal & Auto-Trim Modes, Visual Gallery Picker with Folder/Scroll Memory, Original (1st Clip) Aspect Ratio, 1-Tap Presets, Binaural Audio Studio & Hardware 720p/1080p/4K MP4 Export.**
