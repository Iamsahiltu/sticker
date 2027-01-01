# Sticker Studio Pro v2.8.0 (Java Edition)

[![Release](https://img.shields.io/github/v/release/Iamsahiltu/sticker?label=Download&color=2680EB)](https://github.com/Iamsahiltu/sticker/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Iamsahiltu/sticker/total?label=Total%20Downloads&color=0D9466)](https://github.com/Iamsahiltu/sticker/releases)
[![Build](https://github.com/Iamsahiltu/sticker/actions/workflows/release.yml/badge.svg)](https://github.com/Iamsahiltu/sticker/actions/workflows/release.yml)

Professional die-cut contour & print-and-cut plotter sheet generator built in pure Java (zero external dependencies).

> **Download**: Grab the latest ready-to-run **`StickerStudioPro-Windows-x64.zip`** (standalone `.exe`) or **`StickerStudioPro.jar`** + `.sha256` from the **[GitHub Releases page](https://github.com/Iamsahiltu/sticker/releases/latest)**.

## Key Features
- **Pro Graphite Studio UI**:
  - Neutral dark workspace with live **millimeter rulers**, dashed **print-safe margin guide** (stickers always maintain a ≥ 2 mm clearance inside the dashed border), **Vinyl Finish Preview** (`Normal`, `Matte`, `Glossy`, `Holographic`), and a **Live In-App Auto-Updater** (`AutoUpdater`) with SHA-256 verification.
  - **Detailed Dark Image Picker**: Virtual-thread async thumbnails, OneDrive-aware Quick Access (`Desktop`, `Pictures`, `Downloads`, `Documents`), dead system-junction filtering, format filters, sorting (`Name A–Z`, `Newest First`, `Size ↓`, `Type`), folder item counts, and a **300 DPI Print-Size Metadata Card**.
  - **Import from URL, Pinterest & Clipboard (`Ctrl+V`)**: Paste direct image URLs, public Pinterest pin links (`pinterest.com/pin/...`, `pin.it/...`), or copy any photo in Google Photos / Chrome and press `Ctrl+V`.
- **Precision Layout, Presets & Preflight**:
  - Built-in & custom **Sheet Presets** (`12x18 Glossy Die-Cut`, `12x18 Matte Kiss-Cut`, `A4 Vinyl Sticker Sheet`, `A4 Holographic Badges`, `A3 Production Press`, `US Letter Craft Sheet`) + **Save Current as Preset…**.
  - Inline **Canvas Width / Height (mm)**, **`Swap W / H`** (Portrait / Landscape), and **Print DPI** (`150 / 300 / 600 DPI`).
  - **Automatic & Manual (Drag)** packing across multiple pages with **Smart Snap-to-Guide Lines** and **Interactive Corner Resize Handles**.
  - **Auto-Preflight Check** (`PreflightChecker`) runs before DXF/SVG/PDF export (and via **More → Preflight Check**) to catch low DPI, out-of-bounds cutlines, margin intrusions, and overlaps.
  - Per-sticker **Rotate (`R`)**, **Flip H (`F`)**, **Flip V (`V`)**, **Duplicate (`Ctrl+D`)**, **Delete (`Del`)**, **Batch Resize All**, **Undo / Redo (`Ctrl+Z` / `Ctrl+Y`)**, and **Restore Original**.
- **Creative Studios (All Re-Editable Anytime)**:
  - **Custom Shape Studio**: 13 shapes (`Circle`, `Oval`, `Square`, `Rectangle`, `Rounded Rectangle`, `Triangle`, `Diamond`, `Pentagon`, `Hexagon`, `Octagon`, `Star`, `Heart`, `Custom Polygon`) for blank solid shapes, **Border Only (Outline)** stickers, or photo crops—plus optional multi-line **Text Inside Shape** (font, color, outline, size, vertical position), live drag-to-pan, scroll-to-zoom, aspect ratio, corner radius, sides/points, rotation, and 40-step **Undo (`Ctrl+Z`)**.
  - **Custom Logo / Circle Badge Studio**: Curved top & bottom arc text centered cleanly inside the ring band, any system font, `#HEX` colors, and center logo/image with automatic transparent padding trim and `40–220%` scale.
  - **QR Code Studio (Image + Text + Sharing)**: Scannable QR stickers for `Image Link (Opens Photo)`, URL, `tel:`, SMS, WhatsApp, Email, and Wi-Fi with center image + caption text, plus one-click **Host on Wi-Fi** (local viewer server) and **Upload Online**.
  - **Code 39 Barcode Studio**: ISO/IEC 16388 compliant barcodes (all 44 characters, `12×` quiet zones, sharp non-AA bars, live scannable preview).
  - **Background Remover & Enhancer FX Studios**: Border-median sampling with chroma-weighted skin-highlight protection (keeps warm highlights & interior whites intact), edge feathering, alpha cleanup, presets (`Auto HD`, `Vivid Pop`, `Crisp Lineart`, `Sticker Glow`), and upscale (`1.0× / 1.5× / 2.0×`).
  - **Text / Label & Batch CSV Tools**: Multi-line gradient text with all system fonts, `24-color` + `#HEX` picker, re-editable **Batch Name Pill Labels** (sidebar **Edit** button, double-click, or right-click), **Sheet Cost & Profit Calculator**, and printable **Job Ticket Slip**.
- **Save, Auto-Save & Exports (`SheetExporter`)**:
  - **PDF** (Print & Cut, Cutlines-Only, Artwork-Only; RGB & **DeviceCMYK + `/CutContour`** spot color), **SVG** (standard & dual-layer **KissCut / DieCut**), **AutoCAD DXF**, **PNG**, **JPG**, **BMP**, **Watermarked Client Proof PNG**, **All Pages (PNG)**, and **ZIP** bundle.
  - **Direct Print (`Ctrl+P`)**, **Auto-Save (`Ctrl+Shift+A`)**, **Crash Recovery**, and encrypted **`.ssp v2` Editable Project Files** (preserves full QR, Barcode, Logo Badge, Text, Shape + Inner Text, and Pill Label specs).
- **Compatibility for Older Computers**:
  - Compiles with `--release 21` for broad JDK 21–27 compatibility and launches with legacy-GPU/low-RAM safe defaults (`-Dsun.java2d.d3d=false -Dsun.java2d.noddraw=true -Xms64m -Xmx768m`).
- **Security & Unique Licensing**:
  - **AES-256-GCM** + **PBKDF2-HMAC-SHA256** (100k iterations + random salt) encrypted local storage.
  - **SecurityGuard**: Blocks disguised executables/scripts by binary magic bytes (`SecurityException`), enforces 50 MB / 64 MP limits, sanitizes paths, and verifies **SHA-256** checksums.
  - **Unique Machine-Bound License Keys**: `SSP-<CUST+SERIAL>-<MACHINEID>-<SIG1>-<SIG2>-<SIG3>` generated by the separated seller-only tool in `tools/keygen/KeyGen.java` (not shipped in the release JAR).

## Running, Installing & Building
- **Run Desktop App**: Double-click `Launch Java Desktop App.bat` *(skips recompiling when `java\out` is already up to date; pass `--rebuild` to force recompile)*
- **Install Locally + Desktop Shortcut**: Double-click `Install Sticker Studio Pro.bat`
- **Build Standalone Release (`.jar`, `.sha256`, `.exe`)**: Run `build_release.bat`
- **Sign Windows `.exe` (Smart App Control)**: Run `sign_release.bat path\to\cert.pfx [password]`
- **Generate Unique Customer License Key (Seller Only)**: Run `Generate License Key.bat`

## Keyboard Shortcuts
| Shortcut | Action |
| :--- | :--- |
| `Ctrl + O` | Open Images (Dark Studio Picker) |
| `Ctrl + V` | Paste Image or URL / Pinterest Link |
| `Ctrl + S` / `Ctrl + Shift + S` | Quick Save Snapshot / Choose Format (`Save As…`) |
| `Ctrl + Shift + A` | Toggle Auto-Save |
| `Ctrl + P` | Print Sheet Directly |
| `Ctrl + E` | Export All (ZIP) |
| `Ctrl + Z` / `Ctrl + Y` | Undo / Redo |
| `Ctrl + D` / `Delete` | Duplicate / Remove Selected Sticker |
| `R` / `F` / `V` | Rotate 90° / Flip Horizontally / Flip Vertically |
| `Ctrl + 0` | Zoom Fit |
| `F1` | Show Keyboard Shortcuts |
