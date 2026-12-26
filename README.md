# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`** (~28.5 MB slim ARM64 build).
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.9.0)

- **Preview Rotation Handles & Two-Finger Twist (v0.9.0):** Top-right circular rotation handles (`↻`) and two-finger twist gestures on both **Caption** (cyan box) and **Watermark** (gold box) layers, with rotated bounding boxes, magnetic angle snapping (`0°`, `±45°`, `±90°`, `180°`), haptic ticks, live degree readout, and full `-180°..+180°` export & preset persistence.
- **Interactive Custom HSV Color Picker + Undo/Redo (v0.9.0):** Replaced the multiple top-bar accent dots with a single rainbow-ringed accent color button opening a full **2D Saturation/Brightness + Hue + Hex (`#RRGGBB`) custom color picker** (also available for Watermark tints), alongside quick **Undo (`↶`) / Redo (`↷`)** history buttons in the top bar.
- **Redesigned Vertical / Portrait Tablet Studio Layout (v0.9.0):** Automatically switches in portrait orientation to a clean NLE stack — **Full-Width Large Live Preview** on top, **Full-Width Horizontal Filmstrip Timeline** in the middle, and **Video Clips + Full Collapsible Inspector Panel** side-by-side underneath the timeline (keeping the 3-pane workspace on landscape tablets and Filmora drawers on compact phones).
- **Interactive Draggable Multi-Box Watermarks + True GPU Blend Modes (v0.8.7–v0.8.8):** Persistent full-video watermark text boxes auto-synced to your caption font with direct preview drag/resize/rotate, live Opacity bar, 19 WordArt styles, 7 continuous animations, and 8 GPU blend modes in preview & export.
- **Rainbow Hypno Spiral VFX, 24 Visual Text Templates, Left-Aligned NLE Timeline, Side-Squeezable Preview Text Box, Offline Whisper `base.en` AI, Offline ML Kit Depth Masking & Slim ~28.5 MB ARM64 APK.**
