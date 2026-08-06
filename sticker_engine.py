import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import io
import os
import math
import hashlib
from shapely.geometry import Polygon, MultiPolygon, GeometryCollection
from shapely.ops import unary_union

# Page size presets in mm
PAGE_PRESETS = {
    "A4": (210, 297),
    "A3": (297, 420),
    "A3+": (329, 483),
    "Letter": (215.9, 279.4),        # 8.5" x 11"
    "Tabloid": (279.4, 431.8),       # 11" x 17"
    "12x12": (304.8, 304.8),         # 12" x 12" Vinyl Roll
    "12x18": (304.8, 457.2),         # 12" x 18" Print Sheet (304.8 mm x 457.2 mm)
    "13x19": (330.2, 482.6),         # 13" x 19" Super B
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

    def resize_artwork(self, img, target_w_mm=None, target_h_mm=None, scale_percent=None, keep_aspect=True):
        """
        Resizes the sticker artwork image using high-quality LANCZOS resampling.
        Can scale by percentage or exact target width/height in mm.
        Returns the resized PIL Image.
        """
        orig_w, orig_h = img.size
        aspect = orig_w / orig_h if orig_h > 0 else 1.0

        if scale_percent is not None and scale_percent > 0:
            factor = float(scale_percent) / 100.0
            new_w = max(1, int(round(orig_w * factor)))
            new_h = max(1, int(round(orig_h * factor)))
        elif target_w_mm is not None and target_w_mm > 0:
            new_w = max(1, int(round(mm_to_px(target_w_mm, self.dpi))))
            if keep_aspect:
                new_h = max(1, int(round(new_w / aspect)))
            elif target_h_mm is not None and target_h_mm > 0:
                new_h = max(1, int(round(mm_to_px(target_h_mm, self.dpi))))
            else:
                new_h = orig_h
        elif target_h_mm is not None and target_h_mm > 0:
            new_h = max(1, int(round(mm_to_px(target_h_mm, self.dpi))))
            if keep_aspect:
                new_w = max(1, int(round(new_h * aspect)))
            else:
                new_w = orig_w
        else:
            return img.copy()

        if (new_w, new_h) == (orig_w, orig_h):
            return img.copy()

        return img.resize((new_w, new_h), resample=Image.Resampling.LANCZOS)

    def enhance_image(
        self,
        img: Image.Image,
        deblur_amount: float = 1.0,     # 0.0 to 3.0 (Unsharp mask deblur strength)
        denoise_amount: float = 0.3,    # 0.0 to 1.0 (Bilateral / smoothing filter strength)
        contrast_boost: float = 1.2,    # 1.0 to 2.0 (CLAHE luminance detail enhancement)
        upscale_factor: float = 2.0,    # 1.0, 2.0, 3.0, 4.0 (HD upscaling multiplier)
        edge_sharpen: bool = True,      # High-pass edge sharpening
        alpha_cleanup: bool = True      # Crisp up fuzzy transparent edges
    ) -> Image.Image:
        """
        Enhances blurry or low-resolution graphic images to make them clear, sharp, and HD.
        Optimized high-speed pipeline for instant live preview without UI freezing.
        """
        orig_w, orig_h = img.size

        # Cap max dimensions to 3840px long edge to prevent CPU/RAM freezing on massive images
        target_w = int(round(orig_w * upscale_factor))
        target_h = int(round(orig_h * upscale_factor))
        max_dim = max(target_w, target_h)
        if max_dim > 3840:
            scale_ratio = 3840.0 / max_dim
            target_w = max(1, int(round(target_w * scale_ratio)))
            target_h = max(1, int(round(target_h * scale_ratio)))

        # 1. HD Upscaling with Lanczos filter
        if (target_w, target_h) != (orig_w, orig_h):
            scaled_img = img.resize((target_w, target_h), resample=Image.Resampling.LANCZOS)
        else:
            scaled_img = img.copy()

        arr = np.array(scaled_img)
        h, w, c = arr.shape
        has_alpha = (c == 4)

        if has_alpha:
            rgb = arr[:, :, :3].copy()
            alpha = arr[:, :, 3].copy()
        else:
            rgb = arr[:, :, :3].copy()
            alpha = np.full((h, w), 255, dtype=np.uint8)

        # 2. Fast Bilateral Denoising (Downscaled for 20x speedup on high-res images)
        if denoise_amount > 0:
            sigma_c = float(denoise_amount * 25.0)
            sigma_s = float(denoise_amount * 25.0)
            if w * h > 1600 * 1600:
                s_w, s_h = max(1, w // 2), max(1, h // 2)
                rgb_small = cv2.resize(rgb, (s_w, s_h), interpolation=cv2.INTER_LINEAR)
                rgb_small = cv2.bilateralFilter(rgb_small, d=5, sigmaColor=sigma_c, sigmaSpace=sigma_s)
                rgb = cv2.resize(rgb_small, (w, h), interpolation=cv2.INTER_LINEAR)
            else:
                rgb = cv2.bilateralFilter(rgb, d=5, sigmaColor=sigma_c, sigmaSpace=sigma_s)

        # 3. CLAHE Contrast & Clarity Enhancement
        if contrast_boost > 1.0:
            lab = cv2.cvtColor(rgb, cv2.COLOR_RGB2LAB)
            l, a, b = cv2.split(lab)
            clip_limit = max(1.0, float(contrast_boost * 2.0))
            clahe = cv2.createCLAHE(clipLimit=clip_limit, tileGridSize=(8, 8))
            cl = clahe.apply(l)
            l_blend = cv2.addWeighted(l, 0.4, cl, 0.6, 0)
            lab = cv2.merge((l_blend, a, b))
            rgb = cv2.cvtColor(lab, cv2.COLOR_LAB2RGB)

        # 4. Unsharp Masking (De-blur filter)
        if deblur_amount > 0:
            sigma = 1.0 + deblur_amount * 1.5
            blur = cv2.GaussianBlur(rgb, (0, 0), sigmaX=sigma, sigmaY=sigma)
            weight = float(deblur_amount * 1.5)
            sharpened = cv2.addWeighted(rgb, 1.0 + weight, blur, -weight, 0)
            rgb = np.clip(sharpened, 0, 255).astype(np.uint8)

        # 5. High-Pass Edge Detail Boost
        if edge_sharpen:
            kernel = np.array([
                [ 0,    -0.25,  0    ],
                [-0.25,  2.00, -0.25 ],
                [ 0,    -0.25,  0    ]
            ], dtype=np.float32)
            edge_boost = cv2.filter2D(rgb, -1, kernel)
            rgb = cv2.addWeighted(rgb, 0.7, edge_boost, 0.3, 0)
            rgb = np.clip(rgb, 0, 255).astype(np.uint8)

        # 6. Alpha Edge Crispness Clean up
        if has_alpha and alpha_cleanup:
            alpha_float = alpha.astype(np.float32) / 255.0
            alpha_crisp = np.where(alpha_float > 0.05, np.clip((alpha_float - 0.05) / 0.85, 0.0, 1.0) ** 0.6, 0.0)
            alpha = (alpha_crisp * 255.0).astype(np.uint8)

        if has_alpha:
            final_arr = np.dstack([rgb, alpha])
        else:
            final_arr = rgb

        return Image.fromarray(final_arr)


    def generate_artwork_bleed(self, img, mask, bleed_mm=2.0):
        """
        Dilates the artwork pixels outward by bleed_mm to prevent white margins
        if vinyl plotters shift slightly during cutting.
        Returns a new PIL Image with color bleed.
        """
        if bleed_mm <= 0:
            return img.copy()

        bleed_px = int(round(mm_to_px(bleed_mm, self.dpi)))
        if bleed_px <= 0:
            return img.copy()

        arr = np.array(img)
        h, w, c = arr.shape
        if c < 4:
            return img.copy()

        # Dilation kernel
        kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (bleed_px * 2 + 1, bleed_px * 2 + 1))
        
        # Dilate RGB channels using mask edge extension (inpaint or channel dilation)
        rgb = arr[:, :, :3].copy()
        alpha = arr[:, :, 3].copy()

        # Dilate alpha channel for bleed area
        bleed_alpha = cv2.dilate(alpha, kernel)

        # For RGB bleed, expand pixels into non-opaque areas using morphological dilation
        rgb_dilated = cv2.dilate(rgb, kernel)

        # Blend: keep original RGB where alpha > 0, use dilated RGB where bleed expanded
        blend_mask = (alpha == 0)[:, :, None]
        final_rgb = np.where(blend_mask, rgb_dilated, rgb)

        final_arr = np.dstack([final_rgb, bleed_alpha])
        return Image.fromarray(final_arr)

    def extract_artwork_mask(self, img, alpha_threshold=10, bg_threshold=245, fill_holes=True,
                             mode="auto", blur_radius=0, morph_kernel=3):
        """
        Generates a binary mask of the sticker artwork.
        mode: 'alpha', 'white_bg', or 'auto'
        blur_radius: Gaussian blur radius before thresholding (0 = off)
        morph_kernel: size of morphological close/open kernel (odd int, 1–9)
        """
        arr = np.array(img)
        h, w, c = arr.shape

        # Optional pre-blur to smooth noisy edges
        if blur_radius > 0:
            ksize = blur_radius * 2 + 1
            arr_rgb = cv2.GaussianBlur(arr[:, :, :3], (ksize, ksize), 0)
            if c == 4:
                arr_alpha = cv2.GaussianBlur(arr[:, :, 3], (ksize, ksize), 0)
                arr = np.dstack([arr_rgb, arr_alpha])
            else:
                arr = np.dstack([arr_rgb, np.full((h, w), 255, np.uint8)])
                c = 4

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

        # Morphological clean up — use user-specified kernel size
        k = max(1, int(morph_kernel))
        if k % 2 == 0:
            k += 1  # ensure odd
        kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (k, k))
        mask = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel)
        mask = cv2.morphologyEx(mask, cv2.MORPH_OPEN, kernel)

        if fill_holes:
            contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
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
                       show_stats=False, sticker_count=0, sheet_dims_mm=None, paper_bg=True):
        """
        Renders visual overlay preview image showing how the printed & cut sticker sheet will look.
        Draws anti-aliased, crisp opaque cutlines on a clean white paper sheet background.
        """
        if paper_bg and img.mode == "RGBA":
            white_paper = Image.new("RGBA", img.size, (255, 255, 255, 255))
            white_paper.paste(img, (0, 0), img)
            bg = white_paper
        else:
            bg = img.copy().convert("RGBA")

        draw_arr = np.array(bg)
        h, w, c = draw_arr.shape

        if show_cutlines and offset_polys:
            # 4-channel RGBA color tuple (R, G, B, A=255) ensures solid opaque line pixels
            line_color = (cutline_color[0], cutline_color[1], cutline_color[2], 255) if c == 4 else cutline_color
            line_thick = max(2, int(round(self.dpi / 100)))

            for poly in offset_polys:
                coords = self.polygon_to_contour_points(poly).astype(np.int32)
                cv2.polylines(draw_arr, [coords], isClosed=True, color=line_color,
                              thickness=line_thick, lineType=cv2.LINE_AA)

        result = Image.fromarray(draw_arr)

        if show_stats and (sticker_count > 0 or sheet_dims_mm):
            draw = ImageDraw.Draw(result)
            pad = 14
            try:
                font = ImageFont.truetype("arial.ttf", max(18, int(self.dpi / 18)))
            except Exception:
                font = ImageFont.load_default()
            lines = []
            if sticker_count > 0:
                lines.append(f"✂ {sticker_count} sticker(s)")
            if sheet_dims_mm:
                lines.append(f"📄 {sheet_dims_mm[0]:.1f} × {sheet_dims_mm[1]:.1f} mm")
            for i, line in enumerate(lines):
                y = pad + i * (max(22, int(self.dpi / 16)))
                draw.text((pad + 2, y + 2), line, fill=(0, 0, 0, 180), font=font)
                draw.text((pad, y), line, fill=(255, 0, 127, 240), font=font)

        return result

    def export_dxf(self, offset_polys, page_height_px, output_path, layer_name="CUTLINE"):
        """Exports cutlines to AutoCAD DXF format for vinyl plotter cutting machines."""
        import ezdxf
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
        import svgwrite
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
        avail_w = max(10, sheet_w_px - 2 * margin_px)
        avail_h = max(10, sheet_h_px - 2 * margin_px)

        if stk_w > avail_w or stk_h > avail_h:
            scale_ratio = min(avail_w / stk_w, avail_h / stk_h)
            stk_w = max(1, int(stk_w * scale_ratio))
            stk_h = max(1, int(stk_h * scale_ratio))
            img = img.resize((stk_w, stk_h), resample=Image.Resampling.LANCZOS)
            from shapely.affinity import scale as shapely_scale
            offset_polys = [shapely_scale(p, xfact=scale_ratio, yfact=scale_ratio, origin=(0, 0)) for p in offset_polys]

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

    def build_multi_graphic_sheet_layout(
        self,
        items,  # list of tuples: (img, offset_polys)
        page_size_name="A4",
        custom_size_mm=None,
        spacing_mm=5.0,
        margin_mm=10.0,
        draw_reg_marks=True
    ):
        """
        Lays out multiple distinct sticker graphics onto a single print & cut sheet.
        items: list of (img_pil, offset_polys)
        Returns (sheet_img, sheet_offset_polys, (sheet_w_px, sheet_h_px), placed_count).
        """
        if custom_size_mm:
            sheet_w_mm, sheet_h_mm = custom_size_mm
        else:
            sheet_w_mm, sheet_h_mm = PAGE_PRESETS.get(page_size_name, (210, 297))

        sheet_w_px = int(mm_to_px(sheet_w_mm, self.dpi))
        sheet_h_px = int(mm_to_px(sheet_h_mm, self.dpi))

        spacing_px = int(mm_to_px(spacing_mm, self.dpi))
        margin_px = int(mm_to_px(margin_mm, self.dpi))

        sheet_img = Image.new("RGBA", (sheet_w_px, sheet_h_px), (255, 255, 255, 0))
        sheet_polys = []

        cur_x = margin_px
        cur_y = margin_px
        row_max_h = 0
        placed_count = 0

        max_w = max(10, sheet_w_px - 2 * margin_px)
        max_h = max(10, sheet_h_px - 2 * margin_px)

        for img, polys in items:
            w, h = img.size

            if w > max_w or h > max_h:
                scale_ratio = min(max_w / w, max_h / h)
                w = max(1, int(w * scale_ratio))
                h = max(1, int(h * scale_ratio))
                img = img.resize((w, h), resample=Image.Resampling.LANCZOS)
                from shapely.affinity import scale as shapely_scale
                polys = [shapely_scale(p, xfact=scale_ratio, yfact=scale_ratio, origin=(0, 0)) for p in polys]

            # Check if fits in current row
            if cur_x + w > sheet_w_px - margin_px:
                # Wrap to next row
                cur_x = margin_px
                cur_y += row_max_h + spacing_px
                row_max_h = 0

            # Check if fits in sheet height
            if cur_y + h > sheet_h_px - margin_px:
                # Sheet full!
                break

            sheet_img.paste(img, (cur_x, cur_y), img)
            for poly in polys:
                from shapely.affinity import translate
                trans_poly = translate(poly, xoff=cur_x, yoff=cur_y)
                sheet_polys.append(trans_poly)

            cur_x += w + spacing_px
            row_max_h = max(row_max_h, h)
            placed_count += 1

        if draw_reg_marks:
            arm_len_px = int(mm_to_px(10, self.dpi))
            thick_px = max(2, int(mm_to_px(1, self.dpi)))
            draw_arr = np.array(sheet_img)

            offset = margin_px // 2
            corners = [
                (offset, offset),
                (sheet_w_px - offset, offset),
                (offset, sheet_h_px - offset),
                (sheet_w_px - offset, sheet_h_px - offset)
            ]

            for (cx, cy) in corners:
                dir_x = 1 if cx < sheet_w_px // 2 else -1
                dir_y = 1 if cy < sheet_h_px // 2 else -1
                cv2.line(draw_arr, (cx, cy), (cx + dir_x * arm_len_px, cy), (0, 0, 0, 255), thick_px)
                cv2.line(draw_arr, (cx, cy), (cx, cy + dir_y * arm_len_px), (0, 0, 0, 255), thick_px)

            sheet_img = Image.fromarray(draw_arr)

        return sheet_img, sheet_polys, (sheet_w_px, sheet_h_px), placed_count

    def export_pdf_package(self, sheet_img, sheet_polys, page_size_px, output_dir, file_prefix="sticker_sheet"):
        """
        Creates full PDF package:
        1. Combined Print & Cut PDF
        2. Clean Artwork PDF (Print only)
        3. Cutlines-only PDF (Plotter cut only)
        """
        from reportlab.pdfgen import canvas
        from reportlab.lib.utils import ImageReader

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
