# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`** (~28.4 MB slim ARM64 build).
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.8.5)

- **Left-Aligned Full-Width NLE Timeline (v0.8.5):** Starts cleanly right next to the left rail (`00:00`) with zero wasted left margin, a movable white playhead, direct ruler tap/drag scrubbing, tiled filmstrip thumbnails, live caption pills, and audio waveform tracks.
- **Live App Accent Color Switcher (v0.8.5):** 5 instant accent dots (**Pink**, **Cyan**, **Violet**, **Mint**, **Gold**) plus a **`+`** 12-color picker right in the top bar that re-themes the entire studio immediately and persists across restarts.
- **Adjustable Preview Text Box Sides & Dynamic Line Wrap (v0.8.5):** Drag the left or right vertical pill handles on the interactive preview text box to squeeze or widen captions — automatically wrapping/unwrapping lines in real time across both live preview and MP4 export.
- **Flexible Caption Splitting & Casing (v0.8.5):** Compact **`X / clip`** (`1–12` words) stepper plus **`By line break (↵)`** (press Enter in the script box to advance to the next caption), and **`aa`**, **`Aa`**, **`AA`**, and **`As typed`** casing options.
- **True Multi-Pass Gaussian Neon & Luminescent Text Bloom + 4 Electric Background Hypno VFX (v0.8.1):** Real `BlurMaskFilter` neon/luminescent glow and 9 behind-subject GPU Body/Hypno VFX shaders (**Neon Lightning Heart**, **Luminous Silhouette**, **Radial Energy Pulse**, **Angel Glow Wings**, **Floating Heart Sparks**, **Electric Hypno Spiral**, **Hypno Heart Tunnel**, **Electric Hypno Rings**, **Plasma Vortex Portal**).
- **Slim ARM64 APK (~28.4 MB), Collapsible Right Inspector Buttons, Offline Whisper `base.en` Voice-to-Caption AI, Normal & Auto-Trim Modes, Visual Gallery Picker with Folder/Scroll Memory, Original (1st Clip) Aspect Ratio, 1-Tap Presets, Binaural Audio Studio & Hardware 720p/1080p/4K MP4 Export.**
