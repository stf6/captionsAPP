# CaptionsAPP

A native Android multi-clip aesthetic caption & suggestion video editor built with **Kotlin**, **Jetpack Compose**, and **AndroidX Media3** (`ExoPlayer` + `Transformer`).

## Download & Install APK

No PC or Android Studio required — every update is automatically compiled in the cloud via GitHub Actions:

1. Open the [**Releases**](https://github.com/stf6/captionsAPP/releases) page.
2. Download **`CaptionsAPP-latest.apk`**.
3. Tap the downloaded APK on your Android device to install (enable *Install unknown apps* for your browser/files app if prompted).

## Phase 1 Features

- **Adaptive Tablet & Phone Studio UI:** Full 3-pane workspace on tablets/landscape (`Clips` | `Live Preview` | `Captions & FX`) and compact tabbed layout on phones.
- **Native Multi-Clip Engine (60+ Clips):** Direct Android storage import with gapless hardware `ExoPlayer` playback — no browser decoder limits or Photo Picker bugs.
- **Global Auto-Trim + Draggable Trim Window Sliders:** Set a uniform clip length (`0.2s–5.0s`) or per-clip length, then drag each clip's pink trim window to choose the exact moment you want.
- **Smart Clip Duplication Toolkit:** `+1` duplicate, `+5` staggered slices, `Dup All (×2)`, `Fill to Captions`, `Spread Trims`, and smart `Shuffle` (avoids back-to-back repeats) without re-importing files.
- **Auto-Split Captions & Per-Word Styling:** Paste your full script and split by `1–4` words or `1 line` per clip. Supports inline `*pink*` and `_italic_` shortcuts plus one-tap per-word color toggling and brush painting.
- **Center Focus Point (iOS Style Emoji):** Toggle on to anchor a crisp 160×160 Apple-style emoji (or glowing dot / concentric ring) dead center while captions automatically flow cleanly below it.
- **Editorial Serif Fonts + Custom Font Import:** Bundled offline serif fonts (`Libre Baskerville`, `Playfair Display`, `DM Serif Display`, `Cormorant Garamond`) plus `.ttf` / `.otf` custom font import.
- **Smooth Clip Transitions:** `Hard Cut`, `Soft Black Dip`, `White Glow Flash`, and `Pink Glow Flash` with adjustable speed.
- **Hardware MP4 Export:** Uses Media3 `Transformer` for fast H.264/AAC export (`720p`, `1080p`, `4K`) across 7 aspect ratios (`9:16`, `4:5`, `3:4`, `1:1`, `4:3`, `16:9`, `21:9`), saved directly to `Movies/CaptionsAPP` with accurate Gallery duration metadata.

## Upcoming Phases

- **Phase 2:** 60fps OpenGL ES Hypno Shaders (Spiral, Rings, Vortex, Mandala, Dreamy Aura), aesthetic color filters, and Meditative Ambient / Binaural Beat audio mixer.
- **Phase 3:** On-device offline English Voice-to-Caption AI (word-level timestamps), script alignment, and saved 1-tap Style Presets.
