# Sticker Studio Pro v2.0 (Java Edition)

Die-cut contour & print-and-cut plotter sheet generator built in pure Java (JDK 27, zero external dependencies).

## Features
- **Automatic & Manual (Drag) Placement**: Auto-pack stickers across multiple pages with exact cutline-aware spacing, or drag & drop individual stickers on the sheet.
- **Multi-Page Preview Switcher**: Inspect every generated sheet page (`◀ Prev` / `Next ▶`) before exporting.
- **Custom Sizing**: Preset widths (`30 mm`, `50 mm`, `75 mm`, `100 mm`, `Original`) or exact `Custom mm` per photo.
- **Image Enhancer & Bleed**: 2x upscale/sharpen and edge bleed for clean print-and-cut edges.
- **Commercial Exports**: AutoCAD DXF, Vector SVG, Print & Cut PDF, Cutlines-Only PDF, Artwork-Only PDF, Preview PNG, and ZIP archive.
- **Offline License System**: Trial mode (Preview PNG export) + offline HMAC-SHA256 Pro License keys (`SSP-...`).

## Running & Building
- **Run Desktop App**: Double-click `Launch Java Desktop App.bat`
- **Run Web Server**: Double-click `Launch Java Web App.bat` (opens `http://127.0.0.1:5000`)
- **Build Standalone Release (`.jar` & `.exe`)**: Run `build_release.bat` -> outputs `dist\StickerStudioPro.jar` and `dist\StickerStudioPro\StickerStudioPro.exe`
- **Generate Customer License Key (Seller Only)**: Run `Generate License Key.bat`
