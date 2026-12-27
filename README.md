# CaptionsAPP

A native Android multi-clip aesthetic caption & video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`** (~28.5 MB slim ARM64 build).
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.9.5)

- **1-Hour+ (0.93 GB+) Long-Video Engine (v0.9.5):** Viewport-culled virtualized Canvas timeline ruler & waveforms (zero Compose node explosion on hour-long files, adaptive zoom down to `0.15 dp/sec` with auto-fit), instant metadata-only long-video import (skips deep end-of-file packet scanning and auto-switches to Full-Length mode), and smart static-overlay export caching for full hardware encoder speed.
- **Core NLE Editing Suite — Split, Speed, Crop, Rotate/Flip, Volume & Canvas Background (v0.9.5):**
  - **✂ Split at Playhead** right on the timeline bar and in the *Canvas & Clip Edit* panel.
  - **Clip Speed (`0.25× – 8.0×`)** with quick pills + slider across live preview and pitch-preserving Media3 `SpeedChangeEffect` + `SonicAudioProcessor` MP4 export.
  - **Crop, Rotate (`90°` + Free Tilt), Flip H/V & Clip Volume (`0%–200%`)** via per-clip Edit Studio dialog or *Canvas & Clip Edit* panel.
  - **Canvas Background (`Black`, `Blur Video`, `Solid Color`, `Gradient`)** with custom 2D HSV/Hex color pickers and a unified OpenGL ES 2.0 `ClipTransformGlEffect` (including real-time 17-tap Gaussian blurred video behind zoomed-out/cropped/rotated clips).
- **Preview Rotation Handles & Twist, 2D HSV Custom Color Picker, Portrait Tablet Vertical Layout & 35-Step Undo/Redo (v0.9.0).**
- **Interactive Draggable Multi-Box Watermarks + 8 GPU Blend Modes, Rainbow Hypno Spiral VFX, 24 Visual Text Templates, Offline Whisper `base.en` AI, Offline ML Kit Depth Masking & Slim ~28.5 MB ARM64 APK.**
