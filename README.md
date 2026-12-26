# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3** (`ExoPlayer` + `Transformer` + OpenGL ES `GlEffect`), **Offline Whisper AI (`whisper.cpp`)**, and **Bundled Offline Person Depth AI (ML Kit Selfie Segmentation)**.

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the **Releases** page of `stf6/captionsAPP` on GitHub.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Features (v0.8.0)

- **Filmora-Style Studio UI & Multi-Track Horizontal Filmstrip Timeline (v0.8.0):**
  - Clean mobile studio layout with a large interactive preview on top, centered Play/Pause transport bar, and a **Center-Playhead Horizontal Multi-Track Filmstrip Timeline** below featuring a time ruler with zoom controls, tiled video thumbnails with a crisp white **`+`** add-clips button, live caption pill track, procedural audio/voice waveform track, and a left mute rail.
  - Dragging the horizontal filmstrip scrubs live preview smoothly without re-buffering inside a clip.
  - Scrollable **Filmora Bottom Icon Toolbar** (`Clips`, `Text`, `Templates`, `Depth FX`, `Hypno`, `Voice AI`, `Audio`, `Presets`, `Cut FX`, `Format`) with active-effect indicator dots and slide-in tool drawers (including Filmora-style `Script | Template | Font & Style` sub-tabs inside Text). Wide tablets keep the 3-pane studio plus the horizontal filmstrip timeline underneath the preview.
- **Offline Person Depth Mask & Behind-Subject Body VFX (v0.7.5):** Powered by bundled on-device ML Kit Selfie Segmentation (100% offline, zero extra downloads). Place **Depth-Effect Text**, **Hypno Overlays**, and 5 procedural GPU Body Energy VFX (**Neon Lightning Heart**, **Luminous Silhouette**, **Radial Energy Pulse**, **Angel Glow Wings**, **Floating Heart Sparks**) behind the person in both live preview and single-pass OpenGL ES MP4 export.
- **Interactive Drag & Resize Captions on Preview (v0.7.0):** Tap any caption directly on preview to drag anywhere in `X/Y` with magnetic center snap + corner resize handle, applying globally across every caption in preview, presets, and MP4 export.
- **12 Filmora-Style Visual Text Template Cards (v0.7.0):** Category-filtered visual gallery (*Cyber Neon Glow*, *Inflated 3D*, *Typing Title*, *TV Retro RGB*, *Luminescent Mist*, *Love Hearts*, *Bold Sticker Pop*, *Accent Box*, *3D Depth Hook*, *Dream Gradient*, *Frosted Glass*).
- **Offline Whisper `base.en` Voice-to-Caption AI:** 100% offline, **zero profanity/NSFW censoring**, automatic punctuation & capitalization, and Script Lock alignment.
- **Normal Full-Video Mode + Auto-Trim Montage Mode, Visual Gallery Picker with Folder & Scroll Memory, Original (1st Clip) Aspect Ratio, 1-Tap Presets, 60fps GPU Hypno Overlays, Center Focus Point, Binaural Audio Studio & Hardware MP4 Export (`720p`, `1080p`, `4K`).**
