import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import io
import os
import math
import hashlib
from shapely.geometry import Polygon, MultiPolygon, GeometryCollection
from shapely.ops import unary_union
import ezdxf
import svgwrite
import fitz  # PyMuPDF
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader

# Page size presets in mm
PAGE_PRESETS = {
    "A4": (210, 297),
    "A3": (297, 420),
    "Letter": (215.9, 279.4),
    "12x12": (304.8, 304.8),
}

def mm_to_px(mm, dpi=300):
    return (mm * dpi) / 25.4

def px_to_mm(px, dpi=300):
    return (px * 25.4) / dpi


class StickerEngine:
    def __init__(self, dpi=300):
        self.dpi = dpi

    def load_image(self, file_bytes_or_path):
        """Loads an image from bytes or file path into RGBA format."""
        if isinstance(file_bytes_or_path, (str, bytes)):
            if isinstance(file_bytes_or_path, bytes):
                img = Image.open(io.BytesIO(file_bytes_or_path)).convert("RGBA")
            else:
                img = Image.open(file_bytes_or_path).convert("RGBA")
        elif isinstance(file_bytes_or_path, Image.Image):
            img = file_bytes_or_path.convert("RGBA")
        else:
            raise ValueError("Unsupported input format")
        return img

    def extract_artwork_mask(self, img, alpha_threshold=10, bg_threshold=245, fill_holes=True, mode="auto"):
        """
        Generates a binary mask of the sticker artwork.
        mode: 'alpha', 'white_bg', or 'auto'
        """
        arr = np.array(img)
        h, w, c = arr.shape

        # Check alpha channel
        has_alpha = False
        if c == 4:
            alpha = arr[:, :, 3]
            if np.min(alpha) < 250:
                has_alpha = True

        if mode == "alpha" or (mode == "auto" and has_alpha):
            mask = (arr[:, :, 3] > alpha_threshold).astype(np.uint8) * 255
        else:
            # Grayscale white background detection
            gray = cv2.cvtColor(arr[:, :, :3], cv2.COLOR_RGB2GRAY)
            mask = (gray < bg_threshold).astype(np.uint8) * 255

        # Morphological clean up
        kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (3, 3))
        mask = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel)
        mask = cv2.morphologyEx(mask, cv2.MORPH_OPEN, kernel)

        if fill_holes:
            # Fill internal contours/holes
            contours, hierarchy = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
            filled_mask = np.zeros_like(mask)
            cv2.drawContours(filled_mask, contours, -1, 255, thickness=cv2.FILLED)
            mask = filled_mask

        return mask

    def find_contours(self, mask, min_area_mm2=5.0):
        """Extracts contours from binary mask filtering out small noise."""
        min_area_px = (min_area_mm2 * (self.dpi ** 2)) / (25.4 ** 2)
        contours, hierarchy = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)

        valid_contours = []
        for cnt in contours:
            area = cv2.contourArea(cnt)
            if area >= min_area_px and len(cnt) >= 3:
                valid_contours.append(cnt)
        return valid_contours

    def generate_offset_polygons(self, contours, offset_mm=2.0, smooth_tolerance_mm=0.2, join_style="round"):
        """
        Generates offset cutlines using Shapely geometry buffer operations.
        offset_mm: positive for kiss-cut margin, 0 for exact edge cutline.
        """
        offset_px = mm_to_px(offset_mm, self.dpi)
        smooth_tol_px = mm_to_px(smooth_tolerance_mm, self.dpi)

        shapely_polys = []
        for cnt in contours:
            pts = cnt.reshape(-1, 2)
            if len(pts) < 3:
                continue
            try:
                poly = Polygon(pts)
                if not poly.is_valid:
                    poly = poly.buffer(0)
                if poly.is_empty or poly.area < 1:
                    continue
                shapely_polys.append(poly)
            except Exception:
                continue

        if not shapely_polys:
            return []

        # Combine overlapping boundaries
        unified = unary_union(shapely_polys)

        # Buffer operation for offset
        join_code = 1 if join_style == "round" else (2 if join_style == "mitre" else 3)
        buffered = unified.buffer(offset_px, join_style=join_code)

        if smooth_tol_px > 0:
            buffered = buffered.simplify(smooth_tol_px, preserve_topology=True)

        # Convert back to list of polygons
        result_polys = []
        if isinstance(buffered, Polygon):
            if not buffered.is_empty:
                result_polys.append(buffered)
        elif isinstance(buffered, MultiPolygon):
            for geom in buffered.geoms:
                if not geom.is_empty:
                    result_polys.append(geom)
        elif isinstance(buffered, GeometryCollection):
            for geom in buffered.geoms:
                if isinstance(geom, Polygon) and not geom.is_empty:
                    result_polys.append(geom)

        return result_polys

    def polygon_to_contour_points(self, poly):
        """Converts Shapely Polygon exterior coordinates to numpy contour points."""
        coords = np.array(poly.exterior.coords)
        return coords

    def render_preview(self, img, offset_polys, show_cutlines=True, cutline_color=(255, 0, 127),
                       show_stats=False, sticker_count=0, sheet_dims_mm=None):
        """Renders visual overlay preview image with cutlines drawn on top."""
        bg = img.copy()
        draw_arr = np.array(bg)

        if show_cutlines and offset_polys:
            for poly in offset_polys:
                coords = self.polygon_to_contour_points(poly).astype(np.int32)
                # BGR color for opencv
                bgr_color = (cutline_color[2], cutline_color[1], cutline_color[0])
                cv2.polylines(draw_arr, [coords], isClosed=True, color=bgr_color,
                              thickness=max(2, int(self.dpi / 100)))

        result = Image.fromarray(draw_arr)

        if show_stats and (sticker_count > 0 or sheet_dims_mm):
            # Draw stats overlay using Pillow
            draw = ImageDraw.Draw(result)
            pad = 12
            try:
                font = ImageFont.truetype("arial.ttf", max(18, int(self.dpi / 20)))
            except Exception:
                font = ImageFont.load_default()
            lines = []
            if sticker_count > 0:
                lines.append(f"✂ {sticker_count} sticker(s)")
            if sheet_dims_mm:
                lines.append(f"📄 {sheet_dims_mm[0]:.1f} × {sheet_dims_mm[1]:.1f} mm")
            for i, line in enumerate(lines):
                y = pad + i * (max(20, int(self.dpi / 18)))
                draw.text((pad + 2, y + 2), line, fill=(0, 0, 0, 180), font=font)
                draw.text((pad, y), line, fill=(255, 255, 255, 230), font=font)

        return result

    def export_dxf(self, offset_polys, page_height_px, output_path, layer_name="CUTLINE"):
        """Exports cutlines to AutoCAD DXF format for vinyl plotter cutting machines."""
        doc = ezdxf.new("R2010")
        msp = doc.modelspace()

        # Add red/magenta cutline layer
        doc.layers.new(name=layer_name, dxfattribs={"color": 1})  # 1 = Red

        for poly in offset_polys:
            coords = self.polygon_to_contour_points(poly)
            # Convert px to mm and flip Y axis for standard CAD coordinate space
            mm_coords = []
            for x, y in coords:
                x_mm = px_to_mm(x, self.dpi)
                y_mm = px_to_mm(page_height_px - y, self.dpi)
                mm_coords.append((x_mm, y_mm))

            msp.add_lwpolyline(mm_coords, close=True, dxfattribs={"layer": layer_name})

        doc.saveas(output_path)
        return output_path

    def export_svg(self, img_w_px, img_h_px, offset_polys, output_path, embed_image=None):
        """Exports cutlines to SVG format."""
        w_mm = px_to_mm(img_w_px, self.dpi)
        h_mm = px_to_mm(img_h_px, self.dpi)

        dwg = svgwrite.Drawing(output_path, size=(f"{w_mm}mm", f"{h_mm}mm"),
                               viewBox=f"0 0 {img_w_px} {img_h_px}")

        if embed_image:
            # Save embed image to byte string base64
            buffered = io.BytesIO()
            embed_image.save(buffered, format="PNG")
            img_b64 = buffered.getvalue()
            import base64
            b64_str = base64.b64encode(img_b64).decode("utf-8")
            dwg.add(dwg.image(href=f"data:image/png;base64,{b64_str}",
                              insert=(0, 0), size=(img_w_px, img_h_px)))

        # Cutline path group
        cut_group = dwg.g(id="CUTLINE", stroke="#FF007F",
                          stroke_width=max(1, int(self.dpi / 150)), fill="none")

        for poly in offset_polys:
            coords = self.polygon_to_contour_points(poly)
            path_data = "M " + " L ".join([f"{x:.2f},{y:.2f}" for x, y in coords]) + " Z"
            cut_group.add(dwg.path(d=path_data))

        dwg.add(cut_group)
        dwg.save()
        return output_path

    def export_png_preview(self, preview_img, output_path):
        """Saves the rendered preview image as a PNG file."""
        preview_img.save(output_path, format="PNG", dpi=(self.dpi, self.dpi))
        return output_path

    def build_sheet_layout(
        self,
        img,
        offset_polys,
        page_size_name="A4",
        custom_size_mm=None,
        spacing_mm=5.0,
        margin_mm=10.0,
        draw_reg_marks=True,
        max_stickers=None
    ):
        """
        Lays out multiple copies of the sticker artwork on a print/cut sheet.
        Returns (sheet_img, sheet_offset_polys, (sheet_w_px, sheet_h_px), grid_info_dict).
        grid_info_dict contains: cols, rows, count, sticker_w_mm, sticker_h_mm
        """
        if custom_size_mm:
            sheet_w_mm, sheet_h_mm = custom_size_mm
        else:
            sheet_w_mm, sheet_h_mm = PAGE_PRESETS.get(page_size_name, (210, 297))

        sheet_w_px = int(mm_to_px(sheet_w_mm, self.dpi))
        sheet_h_px = int(mm_to_px(sheet_h_mm, self.dpi))

        spacing_px = int(mm_to_px(spacing_mm, self.dpi))
        margin_px = int(mm_to_px(margin_mm, self.dpi))

        # Sticker bounds
        stk_w, stk_h = img.size

        # Grid calculation
        avail_w = sheet_w_px - 2 * margin_px
        avail_h = sheet_h_px - 2 * margin_px

        cols = max(1, int((avail_w + spacing_px) / (stk_w + spacing_px)))
        rows = max(1, int((avail_h + spacing_px) / (stk_h + spacing_px)))

        sheet_img = Image.new("RGBA", (sheet_w_px, sheet_h_px), (255, 255, 255, 0))
        sheet_polys = []

        count = 0
        total_fit = cols * rows
        if max_stickers and max_stickers > 0:
            total_fit = min(total_fit, max_stickers)

        for r in range(rows):
            for c in range(cols):
                if count >= total_fit:
                    break

                x_pos = margin_px + c * (stk_w + spacing_px)
                y_pos = margin_px + r * (stk_h + spacing_px)

                # Paste image
                sheet_img.paste(img, (x_pos, y_pos), img)

                # Translate offset polygons
                for poly in offset_polys:
                    from shapely.affinity import translate
                    trans_poly = translate(poly, xoff=x_pos, yoff=y_pos)
                    sheet_polys.append(trans_poly)

                count += 1

        if draw_reg_marks:
            # Draw standard 4-corner L registration marks
            arm_len_px = int(mm_to_px(10, self.dpi))
            thick_px = max(2, int(mm_to_px(1, self.dpi)))
            draw_arr = np.array(sheet_img)

            offset = margin_px // 2
            corners = [
                (offset, offset),                          # Top-Left
                (sheet_w_px - offset, offset),             # Top-Right
                (offset, sheet_h_px - offset),             # Bottom-Left
                (sheet_w_px - offset, sheet_h_px - offset) # Bottom-Right
            ]

            for idx, (cx, cy) in enumerate(corners):
                dir_x = 1 if cx < sheet_w_px // 2 else -1
                dir_y = 1 if cy < sheet_h_px // 2 else -1

                p1 = (cx, cy)
                p2 = (cx + dir_x * arm_len_px, cy)
                p3 = (cx, cy + dir_y * arm_len_px)

                cv2.line(draw_arr, p1, p2, (0, 0, 0, 255), thick_px)
                cv2.line(draw_arr, p1, p3, (0, 0, 0, 255), thick_px)

            sheet_img = Image.fromarray(draw_arr)

        grid_info = {
            "cols": cols,
            "rows": rows,
            "count": count,
            "sticker_w_mm": round(px_to_mm(stk_w, self.dpi), 1),
            "sticker_h_mm": round(px_to_mm(stk_h, self.dpi), 1),
        }

        return sheet_img, sheet_polys, (sheet_w_px, sheet_h_px), grid_info

    def export_pdf_package(self, sheet_img, sheet_polys, page_size_px, output_dir, file_prefix="sticker_sheet"):
        """
        Creates full PDF package:
        1. Combined Print & Cut PDF
        2. Clean Artwork PDF (Print only)
        3. Cutlines-only PDF (Plotter cut only)
        """
        w_px, h_px = page_size_px
        w_pt = px_to_mm(w_px, self.dpi) * 72 / 25.4
        h_pt = px_to_mm(h_px, self.dpi) * 72 / 25.4

        pdf_combined = os.path.join(output_dir, f"{file_prefix}_print_and_cut.pdf")
        pdf_artwork  = os.path.join(output_dir, f"{file_prefix}_artwork_only.pdf")
        pdf_cutlines = os.path.join(output_dir, f"{file_prefix}_cutlines_only.pdf")

        # Render sheet image to buffer ONCE — reuse by reseeking
        img_buffer = io.BytesIO()
        sheet_img.save(img_buffer, format="PNG")

        # 1. Clean Artwork PDF
        img_buffer.seek(0)
        c_art = canvas.Canvas(pdf_artwork, pagesize=(w_pt, h_pt))
        c_art.drawImage(ImageReader(img_buffer), 0, 0, width=w_pt, height=h_pt, mask='auto')
        c_art.showPage()
        c_art.save()

        # 2. Cutlines-only PDF
        c_cut = canvas.Canvas(pdf_cutlines, pagesize=(w_pt, h_pt))
        c_cut.setStrokeColorRGB(1.0, 0.0, 0.5)  # Magenta cutlines
        c_cut.setLineWidth(0.75)

        for poly in sheet_polys:
            coords = self.polygon_to_contour_points(poly)
            path = c_cut.beginPath()
            first = True
            for x, y in coords:
                x_pt = px_to_mm(x, self.dpi) * 72 / 25.4
                y_pt = (h_pt - (px_to_mm(y, self.dpi) * 72 / 25.4))
                if first:
                    path.moveTo(x_pt, y_pt)
                    first = False
                else:
                    path.lineTo(x_pt, y_pt)
            path.close()
            c_cut.drawPath(path, fill=0, stroke=1)
        c_cut.showPage()
        c_cut.save()

        # 3. Combined Print & Cut PDF
        img_buffer.seek(0)   # ← FIX: reset buffer position before reuse
        c_comb = canvas.Canvas(pdf_combined, pagesize=(w_pt, h_pt))
        c_comb.drawImage(ImageReader(img_buffer), 0, 0, width=w_pt, height=h_pt, mask='auto')
        c_comb.setStrokeColorRGB(1.0, 0.0, 0.5)
        c_comb.setLineWidth(0.75)
        for poly in sheet_polys:
            coords = self.polygon_to_contour_points(poly)
            path = c_comb.beginPath()
            first = True
            for x, y in coords:
                x_pt = px_to_mm(x, self.dpi) * 72 / 25.4
                y_pt = (h_pt - (px_to_mm(y, self.dpi) * 72 / 25.4))
                if first:
                    path.moveTo(x_pt, y_pt)
                    first = False
                else:
                    path.lineTo(x_pt, y_pt)
            path.close()
            c_comb.drawPath(path, fill=0, stroke=1)
        c_comb.showPage()
        c_comb.save()

        return {
            "combined_pdf": pdf_combined,
            "artwork_pdf":  pdf_artwork,
            "cutlines_pdf": pdf_cutlines,
        }
