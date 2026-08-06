import os
import sys
from sticker_engine import StickerEngine, px_to_mm, mm_to_px

def test_engine():
    engine = StickerEngine(dpi=300)
    sample_img_path = r"d:\sticker\Untitled design\1.png"
    if not os.path.exists(sample_img_path):
        sample_img_path = r"d:\sticker\page1_300dpi.png"

    print(f"Testing sticker engine on: {sample_img_path}")
    img = engine.load_image(sample_img_path)
    print(f"Loaded image size: {img.size}")

    # 1. Test image scaling (50mm target width)
    scaled_img = engine.resize_artwork(img, target_w_mm=50.0)
    print(f"Resized image for 50mm width: {scaled_img.size}")

    # 2. Mask extraction
    mask = engine.extract_artwork_mask(scaled_img, alpha_threshold=10, bg_threshold=240, fill_holes=True)
    print(f"Mask extracted, shape: {mask.shape}")

    # 3. Test Bleed expansion
    bled_img = engine.generate_artwork_bleed(scaled_img, mask, bleed_mm=2.0)
    print(f"Bled artwork generated: {bled_img.size}")

    # 4. Contours
    contours = engine.find_contours(mask, min_area_mm2=5.0)
    print(f"Found {len(contours)} valid contours")

    # 5. Offset path (2mm white margin kiss-cut)
    offset_polys = engine.generate_offset_polygons(contours, offset_mm=2.0, smooth_tolerance_mm=0.2)
    print(f"Generated {len(offset_polys)} offset cutline polygons")

    # 4. Sheet Layout (A4 sheet)
    output_dir = r"d:\sticker\test_output"
    os.makedirs(output_dir, exist_ok=True)

    sheet_img, sheet_polys, page_size_px, grid_info = engine.build_sheet_layout(
        img=bled_img,
        offset_polys=offset_polys,
        page_size_name="A4",
        spacing_mm=5.0,
        margin_mm=10.0,
        draw_reg_marks=True,
        max_stickers=6
    )
    print(f"Sheet layout built: {page_size_px}, grid: {grid_info}, total cutlines: {len(sheet_polys)}")

    # 5. Exports
    preview_img = engine.render_preview(sheet_img, sheet_polys)
    preview_path = os.path.join(output_dir, "preview.png")
    preview_img.save(preview_path)
    print(f"Saved preview: {preview_path}")

    dxf_path = os.path.join(output_dir, "cutlines.dxf")
    engine.export_dxf(sheet_polys, page_size_px[1], dxf_path)
    print(f"Saved DXF: {dxf_path}")

    svg_path = os.path.join(output_dir, "cutlines.svg")
    engine.export_svg(page_size_px[0], page_size_px[1], sheet_polys, svg_path, embed_image=sheet_img)
    print(f"Saved SVG: {svg_path}")

    pdf_files = engine.export_pdf_package(sheet_img, sheet_polys, page_size_px, output_dir, file_prefix="test_sheet")
    print(f"Saved PDFs: {pdf_files}")

    print("ALL STICKER ENGINE TESTS PASSED SUCCESSFULLY!")

if __name__ == "__main__":
    test_engine()
