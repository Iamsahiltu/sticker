# Sticker Studio Pro v2.0 (Java Edition)

[![Release](https://img.shields.io/github/v/release/Iamsahiltu/sticker?label=Download&color=2680EB)](https://github.com/Iamsahiltu/sticker/releases/latest)
[![Build](https://github.com/Iamsahiltu/sticker/actions/workflows/release.yml/badge.svg)](https://github.com/Iamsahiltu/sticker/actions/workflows/release.yml)

Professional die-cut contour & print-and-cut plotter sheet generator built in pure Java (zero external dependencies).

> **Download**: Grab the latest ready-to-run **`StickerStudioPro-Windows-x64.zip`** (standalone `.exe`) or **`StickerStudioPro.jar`** + `.sha256` from the **[GitHub Releases page](https://github.com/Iamsahiltu/sticker/releases/latest)**.

## Key Features
- **Pro Graphite Studio UI**: Neutral dark workspace with live **millimeter rulers**, dashed **print-safe margin guide**, **Vinyl Finish Preview** (`Normal`, `Matte`, `Glossy`, `Holographic`), and a custom **Dark Image Picker** (async virtual-thread thumbnails, Quick Access sidebar, live search, format filters).
- **Precision Layout & Canvas Editing**:
  - Inline **Canvas Width / Height (mm)**, **`Swap W / H`** (Portrait / Landscape), and **Print DPI** (`150 / 300 / 600 DPI`).
  - **Automatic & Manual (Drag)** packing across multiple pages with **Smart Snap-to-Guide Lines**.
  - **Interactive Drag-to-Resize Corner Handles** directly on the canvas.
  - Per-sticker **Rotate (`R`)**, **Flip H (`F`)**, **Flip V (`V`)**, **Duplicate (`Ctrl+D`)**, **Delete (`Del`)**, **Batch Resize All**, **Undo / Redo (`Ctrl+Z` / `Ctrl+Y`)**, and **Restore Original**.
- **Creative Studios**:
  - **Background Remover Studio**: Live Before/After preview, color tolerance, edge feathering, alpha cleanup, soft drop shadow, and custom sticker border colors.
  - **Enhancer & Effects Studio**: Presets (`Auto HD`, `Vivid Pop`, `Crisp Lineart`, `Sticker Glow`, `B&W Classic`, `Vintage Warm`), upscale (`1.0× / 1.5× / 2.0×`), brightness, contrast, saturation, RGB sharpening, and warmth.
  - **Text / Label Sticker Tool**: Multi-line text, **all installed system fonts** with arrow-key/scroll live preview, **24-color palette + `#HEX` code picker**, and die-cut outlines.
  - **Shape Crop Studio**: Circle, Rounded Square, Star (5-pt), Heart, and Hexagon crops with custom `#HEX` borders.
  - **More Tools**: **Code 39 Barcode** stickers, **Curved / Circle Text Badges**, **Batch Name / CSV Labels**, **Sheet Cost & Profit Calculator**, and printable **Job Ticket Slip**.
- **Save, Auto-Save & Exports**:
  - Custom **Save File Name** prompt with extension selector: **PDF** (Print & Cut, Cutlines-Only, Artwork-Only), **SVG** (standard & dual-layer **KissCut / DieCut**), **DXF**, **PNG**, **JPG**, **BMP**, **Watermarked Client Proof PNG**, **All Pages (PNG)**, and **ZIP** bundle.
  - **Direct Print (`Ctrl+P`)**, **Auto-Save (`Ctrl+Shift+A`)**, **Save Before Closing** dialog, and encrypted **`.ssp` Editable Project Files**.
- **Security & Unique Licensing**:
  - **AES-256-GCM** encryption with **PBKDF2-HMAC-SHA256** (100k iterations + random salt) for local licenses, preferences, and `.ssp` project files.
  - **SecurityGuard**: Blocks disguised executables/scripts by binary magic bytes, enforces max file size & decompression-bomb pixel limits, sanitizes paths, and verifies **SHA-256** JAR checksums.
  - **Unique Machine-Bound License Keys**: `SSP-<CUST+SERIAL>-<MACHINEID>-<SIG1>-<SIG2>-<SIG3>` (plus `Ed25519` asymmetric signature helpers in `StudioExtras`).

## Running, Installing & Building
- **Run Desktop App**: Double-click `Launch Java Desktop App.bat`
- **Install Locally + Desktop Shortcut**: Double-click `Install Sticker Studio Pro.bat`
- **Build Standalone Release (`.jar`, `.sha256`, `.exe`)**: Run `build_release.bat`
- **Sign Windows `.exe` (Smart App Control)**: Run `sign_release.bat path\to\cert.pfx [password]`
- **Generate Unique Customer License Key (Seller Only)**: Run `Generate License Key.bat`

## Keyboard Shortcuts
| Shortcut | Action |
| :--- | :--- |
| `Ctrl + O` | Open Photos |
| `Ctrl + S` / `Ctrl + Shift + S` | Quick Save Snapshot / Choose Format (`Save As…`) |
| `Ctrl + Shift + A` | Toggle Auto-Save |
| `Ctrl + P` | Print Sheet Directly |
| `Ctrl + E` | Export All (ZIP) |
| `Ctrl + Z` / `Ctrl + Y` | Undo / Redo |
| `Ctrl + D` / `Delete` | Duplicate / Remove Selected Sticker |
| `R` / `F` / `V` | Rotate 90° / Flip Horizontally / Flip Vertically |
| `Ctrl + 0` | Zoom Fit |
