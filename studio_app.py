"""
Sticker Studio Pro - Desktop Application
Built with CustomTkinter for a modern native desktop GUI.
Includes interactive cutline handle editing and advanced edge detection controls.
"""

import os
import io
import threading
import tkinter as tk
from tkinter import filedialog
import customtkinter as ctk
from PIL import Image, ImageTk
import cv2
import numpy as np
from shapely.geometry import Polygon

from sticker_engine import StickerEngine, PAGE_PRESETS, mm_to_px, px_to_mm

# ─── App Theme ────────────────────────────────────────────────────────────────
ctk.deactivate_automatic_dpi_awareness()
ctk.set_appearance_mode("dark")
ctk.set_default_color_theme("blue")

ACCENT      = "#6366f1"
ACCENT2     = "#ec4899"
CYAN        = "#06b6d4"
GREEN       = "#10b981"
AMBER       = "#f59e0b"
BG_DARK     = "#0f172a"
BG_PANEL    = "#1e293b"
BG_CARD     = "#334155"
TEXT_MUTED  = "#94a3b8"
FONT_HEAD   = ("Segoe UI", 14, "bold")
FONT_SUB    = ("Segoe UI", 11)
FONT_SMALL  = ("Segoe UI", 10)

HANDLE_COLOR      = "#facc15"   # yellow handles
HANDLE_HOVER      = "#f97316"   # orange on hover
CUTLINE_COLOR_OV  = "#ec4899"   # pink polygon overlay in edit mode
HANDLE_RADIUS     = 5           # screen pixels

engine = StickerEngine(dpi=300)
MAX_RECENT = 5


# ─── Toast ────────────────────────────────────────────────────────────────────
class ToastNotification(ctk.CTkToplevel):
    def __init__(self, master, message, color=GREEN, duration_ms=3000):
        super().__init__(master)
        self.overrideredirect(True)
        self.attributes("-topmost", True)
        self.configure(fg_color=color)
        lbl = ctk.CTkLabel(self, text=message, font=FONT_SUB,
                           text_color="white", wraplength=340)
        lbl.pack(padx=16, pady=10)
        self.update_idletasks()
        pw = master.winfo_x() + master.winfo_width()
        ph = master.winfo_y() + master.winfo_height()
        tw = self.winfo_reqwidth()
        th = self.winfo_reqheight()
        self.geometry(f"+{pw - tw - 24}+{ph - th - 44}")
        self.after(duration_ms, self.destroy)


# ─── Batch Modal ──────────────────────────────────────────────────────────────
class BatchProcessingModal(ctk.CTkToplevel):
    def __init__(self, master, current_params_getter, output_dir_default):
        super().__init__(master)
        self.title("📦 Batch Processing Hub — Process Folder of Graphics")
        self.geometry("680x620")
        self.minsize(580, 520)
        self.configure(fg_color=BG_DARK)
        self.attributes("-topmost", True)

        self.get_params = current_params_getter
        self.input_dir  = ""
        self.output_dir = output_dir_default
        self.is_running = False

        self._build_ui()

    def _build_ui(self):
        hdr = ctk.CTkFrame(self, fg_color=BG_PANEL, height=50, corner_radius=0)
        hdr.pack(fill="x")
        ctk.CTkLabel(hdr, text="📦  Batch Folder Processing", font=FONT_HEAD, text_color="white").pack(side="left", padx=16, pady=10)

        main = ctk.CTkScrollableFrame(self, fg_color="transparent")
        main.pack(fill="both", expand=True, padx=16, pady=12)

        # Folders
        f_box = ctk.CTkFrame(main, fg_color=BG_PANEL, corner_radius=8)
        f_box.pack(fill="x", pady=6)
        ctk.CTkLabel(f_box, text="1. Select Directories", font=FONT_SUB, text_color=CYAN).pack(anchor="w", padx=12, pady=(10,4))

        # Input dir row
        r1 = ctk.CTkFrame(f_box, fg_color="transparent")
        r1.pack(fill="x", padx=12, pady=4)
        ctk.CTkLabel(r1, text="Input Folder:", font=FONT_SMALL, text_color=TEXT_MUTED, width=100).pack(side="left")
        self.lbl_input = ctk.CTkLabel(r1, text="No folder selected", font=FONT_SMALL, text_color="white", anchor="w")
        self.lbl_input.pack(side="left", fill="x", expand=True, padx=6)
        ctk.CTkButton(r1, text="Browse...", command=self._browse_input, width=80, height=28, fg_color=BG_CARD).pack(side="right")

        # Output dir row
        r2 = ctk.CTkFrame(f_box, fg_color="transparent")
        r2.pack(fill="x", padx=12, pady=(4,10))
        ctk.CTkLabel(r2, text="Output Folder:", font=FONT_SMALL, text_color=TEXT_MUTED, width=100).pack(side="left")
        self.lbl_output = ctk.CTkLabel(r2, text=self.output_dir, font=FONT_SMALL, text_color="white", anchor="w")
        self.lbl_output.pack(side="left", fill="x", expand=True, padx=6)
        ctk.CTkButton(r2, text="Browse...", command=self._browse_output, width=80, height=28, fg_color=BG_CARD).pack(side="right")

        # Batch Mode
        m_box = ctk.CTkFrame(main, fg_color=BG_PANEL, corner_radius=8)
        m_box.pack(fill="x", pady=6)
        ctk.CTkLabel(m_box, text="2. Batch Output Mode", font=FONT_SUB, text_color=CYAN).pack(anchor="w", padx=12, pady=(10,4))

        self.var_batch_mode = ctk.StringVar(value="individual")
        ctk.CTkRadioButton(m_box, text="Individual Exports per Image (Process each file separately into DXF/SVG/PDF)",
                           variable=self.var_batch_mode, value="individual", font=FONT_SMALL).pack(anchor="w", padx=16, pady=4)
        ctk.CTkRadioButton(m_box, text="Combine All Folder Images onto a Single Sheet (A4 / A3 / Custom)",
                           variable=self.var_batch_mode, value="sheet", font=FONT_SMALL).pack(anchor="w", padx=16, pady=(4,10))

        # Formats
        fmt_box = ctk.CTkFrame(main, fg_color=BG_PANEL, corner_radius=8)
        fmt_box.pack(fill="x", pady=6)
        ctk.CTkLabel(fmt_box, text="3. Output Formats to Generate", font=FONT_SUB, text_color=CYAN).pack(anchor="w", padx=12, pady=(10,4))

        grid = ctk.CTkFrame(fmt_box, fg_color="transparent")
        grid.pack(fill="x", padx=12, pady=(0,10))

        self.var_fmt_dxf = ctk.BooleanVar(value=True)
        self.var_fmt_svg = ctk.BooleanVar(value=True)
        self.var_fmt_pdf = ctk.BooleanVar(value=True)
        self.var_fmt_png = ctk.BooleanVar(value=True)
        self.var_fmt_zip = ctk.BooleanVar(value=False)

        ctk.CTkCheckBox(grid, text="AutoCAD DXF (.dxf)", variable=self.var_fmt_dxf, font=FONT_SMALL).grid(row=0, column=0, padx=8, pady=4, sticky="w")
        ctk.CTkCheckBox(grid, text="Vector SVG (.svg)", variable=self.var_fmt_svg, font=FONT_SMALL).grid(row=0, column=1, padx=8, pady=4, sticky="w")
        ctk.CTkCheckBox(grid, text="Print & Cut PDF (.pdf)", variable=self.var_fmt_pdf, font=FONT_SMALL).grid(row=1, column=0, padx=8, pady=4, sticky="w")
        ctk.CTkCheckBox(grid, text="Preview PNG (.png)", variable=self.var_fmt_png, font=FONT_SMALL).grid(row=1, column=1, padx=8, pady=4, sticky="w")
        ctk.CTkCheckBox(grid, text="Package as ZIP (.zip)", variable=self.var_fmt_zip, font=FONT_SMALL).grid(row=2, column=0, padx=8, pady=4, sticky="w")

        # Progress Section
        p_box = ctk.CTkFrame(main, fg_color=BG_PANEL, corner_radius=8)
        p_box.pack(fill="x", pady=6)
        ctk.CTkLabel(p_box, text="Status & Progress", font=FONT_SUB, text_color=TEXT_MUTED).pack(anchor="w", padx=12, pady=(8,2))

        self.lbl_progress = ctk.CTkLabel(p_box, text="Ready to start", font=FONT_SMALL, text_color=GREEN)
        self.lbl_progress.pack(anchor="w", padx=12)

        self.pbar = ctk.CTkProgressBar(p_box, height=8, corner_radius=4)
        self.pbar.set(0)
        self.pbar.pack(fill="x", padx=12, pady=(4,10))

        # Bottom Actions
        act_row = ctk.CTkFrame(self, fg_color=BG_PANEL, height=54, corner_radius=0)
        act_row.pack(fill="x", side="bottom")

        self.btn_start = ctk.CTkButton(act_row, text="🚀  Start Batch Processing", command=self._start_batch,
                                       fg_color=ACCENT, hover_color="#4f46e5", font=FONT_SUB, height=36)
        self.btn_start.pack(side="right", padx=16, pady=8)

        ctk.CTkButton(act_row, text="Cancel / Close", command=self.destroy,
                      fg_color=BG_CARD, font=FONT_SUB, height=36).pack(side="right", padx=6, pady=8)

    def _browse_input(self):
        d = filedialog.askdirectory(title="Select Input Folder Containing Sticker Graphics")
        if d:
            self.input_dir = d
            self.lbl_input.configure(text=d)

    def _browse_output(self):
        d = filedialog.askdirectory(title="Select Output Folder for Cutlines")
        if d:
            self.output_dir = d
            self.lbl_output.configure(text=d)

    def _start_batch(self):
        if not self.input_dir or not os.path.exists(self.input_dir):
            self.lbl_progress.configure(text="❌ Please select a valid input folder first!", text_color="#ef4444")
            return
        if self.is_running:
            return

        self.is_running = True
        self.btn_start.configure(state="disabled", text="Processing...")
        threading.Thread(target=self._run_worker, daemon=True).start()

    def _run_worker(self):
        try:
            params = self.get_params()
            valid_exts = ('.png', '.jpg', '.jpeg', '.webp', '.pdf')
            files = [os.path.join(self.input_dir, f) for f in os.listdir(self.input_dir)
                     if f.lower().endswith(valid_exts)]

            if not files:
                self.after(0, lambda: self.lbl_progress.configure(
                    text="❌ No supported graphic files (.png, .jpg, .pdf) found in input folder!", text_color="#ef4444"))
                self.after(0, lambda: self.btn_start.configure(state="normal", text="🚀  Start Batch Processing"))
                self.is_running = False
                return

            total = len(files)
            mode  = self.var_batch_mode.get()
            os.makedirs(self.output_dir, exist_ok=True)

            if mode == "individual":
                for idx, fpath in enumerate(files, 1):
                    fname = os.path.splitext(os.path.basename(fpath))[0]
                    self.after(0, lambda i=idx, f=fname: (
                        self.lbl_progress.configure(text=f"[{i}/{total}] Processing {f}...", text_color=CYAN),
                        self.pbar.set(i / total)
                    ))

                    img = engine.load_image(fpath)
                    mask = engine.extract_artwork_mask(
                        img,
                        alpha_threshold=params["alpha_thresh"],
                        bg_threshold=params["bg_thresh"],
                        fill_holes=params["fill_holes"],
                        mode=params["mode"],
                        blur_radius=params["blur_radius"],
                        morph_kernel=params["morph_kernel"]
                    )
                    contours = engine.find_contours(mask, min_area_mm2=params["min_area"])
                    offset_polys = engine.generate_offset_polygons(
                        contours,
                        offset_mm=params["offset"],
                        smooth_tolerance_mm=params["smooth"],
                        join_style=params["join_style"]
                    )

                    # Export selected formats
                    if self.var_fmt_dxf.get():
                        engine.export_dxf(offset_polys, img.height, os.path.join(self.output_dir, f"{fname}_cutline.dxf"))
                    if self.var_fmt_svg.get():
                        engine.export_svg(img.width, img.height, offset_polys, os.path.join(self.output_dir, f"{fname}_cutline.svg"), embed_image=img)
                    if self.var_fmt_pdf.get():
                        engine.export_pdf_package(img, offset_polys, img.size, self.output_dir, file_prefix=fname)
                    if self.var_fmt_png.get():
                        prev = engine.render_preview(img, offset_polys)
                        engine.export_png_preview(prev, os.path.join(self.output_dir, f"{fname}_preview.png"))

            else:
                # Combined sheet mode
                items = []
                for idx, fpath in enumerate(files, 1):
                    self.after(0, lambda i=idx: (
                        self.lbl_progress.configure(text=f"[{i}/{total}] Extracting contours...", text_color=CYAN),
                        self.pbar.set((i / total) * 0.5)
                    ))
                    img = engine.load_image(fpath)
                    mask = engine.extract_artwork_mask(
                        img,
                        alpha_threshold=params["alpha_thresh"],
                        bg_threshold=params["bg_thresh"],
                        fill_holes=params["fill_holes"],
                        mode=params["mode"],
                        blur_radius=params["blur_radius"],
                        morph_kernel=params["morph_kernel"]
                    )
                    contours = engine.find_contours(mask, min_area_mm2=params["min_area"])
                    offset_polys = engine.generate_offset_polygons(
                        contours,
                        offset_mm=params["offset"],
                        smooth_tolerance_mm=params["smooth"],
                        join_style=params["join_style"]
                    )
                    items.append((img, offset_polys))

                self.after(0, lambda: (
                    self.lbl_progress.configure(text="Building unified multi-graphic sheet layout...", text_color=CYAN),
                    self.pbar.set(0.8)
                ))

                sheet_img, sheet_polys, page_size_px, placed = engine.build_multi_graphic_sheet_layout(
                    items,
                    page_size_name=params["preset"],
                    custom_size_mm=params["custom"],
                    spacing_mm=params["spacing"],
                    margin_mm=params["margin"],
                    draw_reg_marks=params["reg_marks"]
                )

                if self.var_fmt_dxf.get():
                    engine.export_dxf(sheet_polys, page_size_px[1], os.path.join(self.output_dir, "batch_sheet_cutlines.dxf"))
                if self.var_fmt_svg.get():
                    engine.export_svg(page_size_px[0], page_size_px[1], sheet_polys, os.path.join(self.output_dir, "batch_sheet_cutlines.svg"), embed_image=sheet_img)
                if self.var_fmt_pdf.get():
                    engine.export_pdf_package(sheet_img, sheet_polys, page_size_px, self.output_dir, file_prefix="batch_sheet")
                if self.var_fmt_png.get():
                    prev = engine.render_preview(sheet_img, sheet_polys)
                    engine.export_png_preview(prev, os.path.join(self.output_dir, "batch_sheet_preview.png"))

            self.after(0, lambda: (
                self.pbar.set(1.0),
                self.lbl_progress.configure(text=f"✅  Batch complete! Output saved to {self.output_dir}", text_color=GREEN),
                self.btn_start.configure(state="normal", text="🚀  Start Batch Processing")
            ))

        except Exception as e:
            self.after(0, lambda: (
                self.lbl_progress.configure(text=f"❌ Batch Error: {e}", text_color="#ef4444"),
                self.btn_start.configure(state="normal", text="🚀  Start Batch Processing")
            ))
        finally:
            self.is_running = False


# ─── Image Enhancer Modal ──────────────────────────────────────────────────────
class ImageEnhancerModal(ctk.CTkToplevel):
    def __init__(self, master, source_img, apply_callback):
        super().__init__(master)
        self.title("✨ Image Enhancer — Unblur & HD Sharpen")
        self.geometry("980x700")
        self.minsize(820, 580)
        self.configure(fg_color=BG_DARK)
        self.attributes("-topmost", True)

        self.source_img = source_img
        self.apply_callback = apply_callback
        self.enhanced_img = None
        self.is_processing = False

        self._build_ui()
        self._trigger_enhancement()

    def _build_ui(self):
        hdr = ctk.CTkFrame(self, fg_color=BG_PANEL, height=50, corner_radius=0)
        hdr.pack(fill="x")
        ctk.CTkLabel(hdr, text="✨  Image Enhancer (Unblur & HD Sharpen)", font=FONT_HEAD, text_color="white").pack(side="left", padx=16, pady=10)

        main = ctk.CTkFrame(self, fg_color="transparent")
        main.pack(fill="both", expand=True, padx=16, pady=12)

        ctrl_panel = ctk.CTkScrollableFrame(main, fg_color=BG_PANEL, width=330, corner_radius=8)
        ctrl_panel.pack(side="right", fill="y", padx=(12, 0))

        ctk.CTkLabel(ctrl_panel, text="De-Blur & Sharpen Controls", font=FONT_SUB, text_color=CYAN).pack(anchor="w", padx=8, pady=(8, 4))

        self.var_deblur = self._slider(ctrl_panel, "De-blur / Sharpness", 0.0, 3.0, 1.0, step=0.1)
        self.var_denoise = self._slider(ctrl_panel, "Noise Reduction", 0.0, 1.0, 0.3, step=0.05)
        self.var_contrast = self._slider(ctrl_panel, "CLAHE Detail Contrast", 1.0, 2.0, 1.2, step=0.05)

        ctk.CTkLabel(ctrl_panel, text="HD Upscale Multiplier", font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=8, pady=(8, 2))
        self.var_upscale = ctk.StringVar(value="2.0x HD Upscale")
        ctk.CTkOptionMenu(ctrl_panel, variable=self.var_upscale,
                          values=["1.0x (Original Res)", "2.0x HD Upscale", "3.0x Ultra HD", "4.0x Super Res"],
                          command=lambda _: self._trigger_enhancement()).pack(fill="x", padx=8, pady=(0, 6))

        self.var_edge_sharpen = ctk.BooleanVar(value=True)
        ctk.CTkCheckBox(ctrl_panel, text="High-Pass Edge Sharpening", variable=self.var_edge_sharpen,
                        font=FONT_SMALL, command=self._schedule_enhancement).pack(anchor="w", padx=8, pady=4)

        self.var_alpha_clean = ctk.BooleanVar(value=True)
        ctk.CTkCheckBox(ctrl_panel, text="Crisp up fuzzy PNG alpha edges", variable=self.var_alpha_clean,
                        font=FONT_SMALL, command=self._schedule_enhancement).pack(anchor="w", padx=8, pady=4)

        self.lbl_status = ctk.CTkLabel(ctrl_panel, text="Ready", font=FONT_SMALL, text_color=GREEN)
        self.lbl_status.pack(anchor="w", padx=8, pady=(12, 4))

        ctk.CTkButton(ctrl_panel, text="✅ Apply Clear Image", fg_color=GREEN, hover_color="#059669",
                      font=FONT_SUB, height=38, command=self._apply_and_close).pack(fill="x", padx=8, pady=12)

        preview_box = ctk.CTkFrame(main, fg_color=BG_PANEL, corner_radius=8)
        preview_box.pack(side="left", fill="both", expand=True)

        grid = ctk.CTkFrame(preview_box, fg_color="transparent")
        grid.pack(fill="both", expand=True, padx=8, pady=8)

        b_orig = ctk.CTkFrame(grid, fg_color=BG_DARK, corner_radius=6)
        b_orig.pack(side="left", fill="both", expand=True, padx=4)
        ctk.CTkLabel(b_orig, text="Original (Blurry)", font=FONT_SMALL, text_color="#ef4444").pack(anchor="nw", padx=8, pady=6)
        self.lbl_orig_img = ctk.CTkLabel(b_orig, text="", compound="center")
        self.lbl_orig_img.pack(fill="both", expand=True, padx=4, pady=4)
        self.lbl_orig_dims = ctk.CTkLabel(b_orig, text="", font=FONT_SMALL, text_color=TEXT_MUTED)
        self.lbl_orig_dims.pack(anchor="se", padx=8, pady=4)

        b_enh = ctk.CTkFrame(grid, fg_color=BG_DARK, corner_radius=6)
        b_enh.pack(side="right", fill="both", expand=True, padx=4)
        ctk.CTkLabel(b_enh, text="Enhanced (Clear HD)", font=FONT_SMALL, text_color=GREEN).pack(anchor="nw", padx=8, pady=6)
        self.lbl_enh_img = ctk.CTkLabel(b_enh, text="", compound="center")
        self.lbl_enh_img.pack(fill="both", expand=True, padx=4, pady=4)
        self.lbl_enh_dims = ctk.CTkLabel(b_enh, text="", font=FONT_SMALL, text_color=CYAN)
        self.lbl_enh_dims.pack(anchor="se", padx=8, pady=4)

        self._show_orig_preview()

    def _slider(self, parent, label, mn, mx, default, step=0.1):
        var = ctk.DoubleVar(value=default)
        row = ctk.CTkFrame(parent, fg_color="transparent")
        row.pack(fill="x", padx=8, pady=4)
        lbl = ctk.CTkLabel(row, text=f"{label}: {default:.2f}", font=FONT_SMALL, text_color=TEXT_MUTED)
        lbl.pack(anchor="w")

        def _on_change(v):
            lbl.configure(text=f"{label}: {v:.2f}")
            self._schedule_enhancement(250)

        slider = ctk.CTkSlider(row, from_=mn, to=mx, variable=var, number_of_steps=int((mx - mn)/step), command=_on_change)
        slider.pack(fill="x", pady=2)
        return var

    def _show_orig_preview(self):
        if not self.source_img:
            return
        w, h = self.source_img.size
        self.lbl_orig_dims.configure(text=f"{w} × {h} px")
        thumb = self.source_img.copy()
        thumb.thumbnail((360, 360), Image.Resampling.LANCZOS)
        photo = ctk.CTkImage(light_image=thumb, dark_image=thumb, size=thumb.size)
        self.lbl_orig_img.configure(image=photo)

    def _schedule_enhancement(self, delay=250):
        if hasattr(self, "_debounce_timer") and self._debounce_timer:
            try:
                self.after_cancel(self._debounce_timer)
            except Exception:
                pass
        self._debounce_timer = self.after(delay, self._trigger_enhancement)

    def _trigger_enhancement(self):
        if not self.source_img:
            return
        if self.is_processing:
            # Re-schedule after current worker finishes
            self._schedule_enhancement(300)
            return
        self.is_processing = True
        self.lbl_status.configure(text="⏳ Enhancing & unblurring...", text_color=AMBER)
        threading.Thread(target=self._worker_enhance, daemon=True).start()

    def _worker_enhance(self):
        try:
            upscale_str = self.var_upscale.get()
            upscale_factor = float(upscale_str.split("x")[0])

            enhanced = engine.enhance_image(
                self.source_img,
                deblur_amount=self.var_deblur.get(),
                denoise_amount=self.var_denoise.get(),
                contrast_boost=self.var_contrast.get(),
                upscale_factor=upscale_factor,
                edge_sharpen=self.var_edge_sharpen.get(),
                alpha_cleanup=self.var_alpha_clean.get()
            )

            self.enhanced_img = enhanced
            w, h = enhanced.size

            thumb = enhanced.copy()
            thumb.thumbnail((360, 360), Image.Resampling.LANCZOS)

            def _update_ui():
                photo = ctk.CTkImage(light_image=thumb, dark_image=thumb, size=thumb.size)
                self.lbl_enh_img.configure(image=photo)
                self.lbl_enh_dims.configure(text=f"✨ {w} × {h} px HD")
                self.lbl_status.configure(text="✅ Enhanced Clear Preview", text_color=GREEN)

            self.after(0, _update_ui)

        except Exception as e:
            err_msg = str(e)
            self.after(0, lambda: self.lbl_status.configure(text=f"❌ Error: {err_msg}", text_color="#ef4444"))
        finally:
            self.is_processing = False

    def _apply_and_close(self):
        if self.enhanced_img and self.apply_callback:
            self.apply_callback(self.enhanced_img)
            self.destroy()


# ─── Main App ─────────────────────────────────────────────────────────────────
class StickerStudioApp(ctk.CTk):
    def __init__(self):
        super().__init__()
        self.title("Sticker Studio Pro — Cutline & Plotter Sheet Generator")
        self.geometry("1400x860")
        self.minsize(1100, 700)
        self.configure(fg_color=BG_DARK)
        self.update_idletasks()

        # ── Processing state
        self.loaded_photos:  list[dict]         = []  # list of {"path": str, "img": PIL_Image, "name": str, "copies": int}
        self.current_img:    Image.Image | None = None
        self.current_polys:  list              = []
        self.sheet_polys:    list              = []
        self.page_size_px:   tuple             = (0, 0)
        self.sheet_img:      Image.Image | None = None
        self.preview_img:    Image.Image | None = None
        self.preview_tk:     ImageTk.PhotoImage | None = None
        self.grid_info:      dict              = {}
        self.output_dir:     str               = os.path.join(os.path.dirname(__file__), "output")
        os.makedirs(self.output_dir, exist_ok=True)
        self.recent_files: list[str] = []

        # ── Canvas / zoom state
        self.canvas_scale  = 1.0
        self.canvas_offset = [0, 0]
        self.drag_start    = None

        # ── Edit-mode state
        self.edit_mode           = False
        self.edit_polys_coords: list[list[tuple]] = []   # simplified editable points
        self.edit_handle_map: dict[int, tuple]    = {}   # canvas_id → (poly_idx, pt_idx)
        self.dragging: tuple | None               = None  # (poly_idx, pt_idx) being dragged

        self._build_header()
        self._build_body()
        self._bind_shortcuts()

    # ─── Shortcuts ────────────────────────────────────────────────────────────
    def _bind_shortcuts(self):
        self.bind("<Control-n>",     lambda e: self._open_new_window())
        self.bind("<Control-N>",     lambda e: self._open_new_window())
        self.bind("<Control-o>",     lambda e: self._open_file())
        self.bind("<Control-O>",     lambda e: self._open_file())
        self.bind("<Control-e>",     lambda e: self._export_zip())
        self.bind("<Control-E>",     lambda e: self._export_zip())
        self.bind("<Control-equal>", lambda e: self._zoom_in())
        self.bind("<Control-minus>", lambda e: self._zoom_out())
        self.bind("<Control-0>",     lambda e: self._zoom_fit())
        self.bind("<Control-s>",     lambda e: self._export_png_preview())
        self.bind("<Control-S>",     lambda e: self._export_png_preview())
        self.bind("<Escape>",        lambda e: self._exit_edit_mode(apply=False) if self.edit_mode else None)

    # ─── Header ───────────────────────────────────────────────────────────────
    def _build_header(self):
        hdr = ctk.CTkFrame(self, fg_color=BG_PANEL, height=62, corner_radius=0)
        hdr.pack(fill="x", side="top")
        hdr.pack_propagate(False)

        brand = ctk.CTkFrame(hdr, fg_color="transparent")
        brand.pack(side="left", padx=20, pady=8)
        ctk.CTkLabel(brand, text="✂  Sticker Studio Pro",
                     font=("Segoe UI", 18, "bold"), text_color="white").pack(side="left")
        ctk.CTkLabel(brand, text="  Cutline & Plotter Engine",
                     font=("Segoe UI", 11), text_color=CYAN).pack(side="left", padx=8)

        acts = ctk.CTkFrame(hdr, fg_color="transparent")
        acts.pack(side="right", padx=20, pady=8)
        ctk.CTkButton(acts, text="✨  Image Enhancer (Unblur)", command=self._open_enhancer_modal,
                      fg_color="#db2777", hover_color="#be185d", font=FONT_SUB, height=34).pack(side="right", padx=6)
        ctk.CTkButton(acts, text="🆕  New Window  [Ctrl+N]", command=self._open_new_window,
                      fg_color=BG_CARD, hover_color="#475569", font=FONT_SUB, height=34).pack(side="right", padx=6)
        ctk.CTkButton(acts, text="➕  Add Photos / Graphics  [Ctrl+O]", command=self._open_file,
                      fg_color=ACCENT, hover_color="#4f46e5", font=FONT_SUB, height=34).pack(side="right", padx=6)
        ctk.CTkButton(acts, text="📦  Batch Process Folder", command=self._open_batch_modal,
                      fg_color="#7c3aed", hover_color="#6d28d9", font=FONT_SUB, height=34).pack(side="right", padx=6)
        ctk.CTkButton(acts, text="📁  Output Folder", command=self._open_output_folder,
                      fg_color=BG_CARD, hover_color="#475569", font=FONT_SUB, height=34).pack(side="right", padx=6)

    # ─── Body ─────────────────────────────────────────────────────────────────
    def _build_body(self):
        body = ctk.CTkFrame(self, fg_color="transparent")
        body.pack(fill="both", expand=True)
        self._build_sidebar(body)
        self._build_canvas(body)

    # ─── Sidebar ──────────────────────────────────────────────────────────────
    def _build_sidebar(self, parent):
        sb = ctk.CTkFrame(parent, fg_color=BG_PANEL, width=385, corner_radius=0)
        sb.pack(side="left", fill="y")
        sb.pack_propagate(False)

        scroll = ctk.CTkScrollableFrame(sb, fg_color="transparent", width=365)
        scroll.pack(fill="both", expand=True, padx=6, pady=6)

        # ── Loaded Photos List
        self._section_label(scroll, "🖼️  Photos & Graphics")
        self.photos_container = ctk.CTkFrame(scroll, fg_color="transparent")
        self.photos_container.pack(fill="x", padx=2, pady=2)
        
        photo_btns = ctk.CTkFrame(scroll, fg_color="transparent")
        photo_btns.pack(fill="x", padx=4, pady=(2, 8))
        ctk.CTkButton(photo_btns, text="➕  Add More Photos", height=28, fg_color=ACCENT,
                      command=self._open_file, font=FONT_SMALL).pack(side="left", fill="x", expand=True, padx=(0, 4))
        ctk.CTkButton(photo_btns, text="🗑 Clear All", width=80, height=28, fg_color=BG_CARD,
                      command=self._clear_all_photos, font=FONT_SMALL).pack(side="right")

        # ── Detection
        self._section_label(scroll, "🔍  Boundary Detection")
        self.var_mode = ctk.StringVar(value="auto")
        ctk.CTkLabel(scroll, text="Detection Mode", font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=4)
        ctk.CTkOptionMenu(scroll, variable=self.var_mode,
                          values=["auto", "alpha", "white_bg"],
                          command=lambda _: self._schedule_update()).pack(fill="x", padx=4, pady=(0, 6))

        self.var_alpha_thresh = self._slider(scroll, "Alpha Threshold",    1,   250, 10,  suffix="")
        self.var_bg_thresh    = self._slider(scroll, "Background Cutoff",  150, 255, 240, suffix="")
        self.var_fill_holes   = self._checkbox(scroll, "Fill internal holes / cutouts", True)

        # ── Edge Refinement
        self._section_label(scroll, "🔧  Edge Refinement")
        self.var_blur_radius  = self._slider(scroll, "Pre-Blur Radius",     0,  5, 0,  step=1,   suffix=" px",
                                             help_text="Gaussian blur before detection — smooths noisy edges")
        self.var_morph_kernel = self._slider(scroll, "Morphology Kernel",   1,  9, 3,  step=2,   suffix=" px",
                                             help_text="Size of close/open kernel — larger = smoother mask")
        self.var_min_area     = self._slider(scroll, "Min Contour Area",    0, 50, 5,  step=1,   suffix=" mm²",
                                             help_text="Ignore contours smaller than this area")

        # ── Cutline Offset
        self._section_label(scroll, "✂  Cutline Offset")
        self.var_offset = self._slider(scroll, "Cutline Margin (Kiss-Cut)", 0, 15, 2.0, step=0.5, suffix=" mm")
        self.var_smooth = self._slider(scroll, "Contour Smoothness",        0,  2, 0.2, step=0.1, suffix=" mm")
        ctk.CTkLabel(scroll, text="Corner Join Style", font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=4)
        self.var_join = ctk.StringVar(value="round")
        ctk.CTkOptionMenu(scroll, variable=self.var_join,
                          values=["round", "mitre"],
                          command=lambda _: self._schedule_update()).pack(fill="x", padx=4, pady=(0, 6))

        # ── Sticker Size & Scale
        self._section_label(scroll, "📏  Sticker Size & Scale")
        self.var_scale_pct = self._slider(scroll, "Artwork Scale", 10, 400, 100, step=5, suffix=" %",
                                         help_text="Adjust individual sticker physical size")

        quick_f = ctk.CTkFrame(scroll, fg_color="transparent")
        quick_f.pack(fill="x", padx=4, pady=4)
        ctk.CTkLabel(quick_f, text="Presets:", font=FONT_SMALL, text_color=TEXT_MUTED).pack(side="left", padx=(0, 6))
        
        def set_preset_size(w_mm):
            if self.current_img is not None:
                orig_w_mm = px_to_mm(self.current_img.width, engine.dpi)
                if orig_w_mm > 0:
                    pct = (w_mm / orig_w_mm) * 100.0
                    self.var_scale_pct.set(min(400, max(10, round(pct))))
                    self._schedule_update()

        for lbl, w_mm in [("30mm", 30), ("50mm", 50), ("75mm", 75), ("100mm", 100)]:
            ctk.CTkButton(quick_f, text=lbl, width=54, height=24, font=FONT_SMALL, fg_color=BG_CARD,
                          command=lambda w=w_mm: set_preset_size(w)).pack(side="left", padx=2)
        ctk.CTkButton(quick_f, text="Reset", width=50, height=24, font=FONT_SMALL, fg_color=AMBER, text_color="black",
                      command=lambda: (self.var_scale_pct.set(100), self._schedule_update())).pack(side="left", padx=2)

        # ── Print Quality & Bleed
        self._section_label(scroll, "🖨️  Print Quality & Bleed")
        ctk.CTkLabel(scroll, text="Print Resolution (DPI)", font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=4)
        self.var_dpi_mode = ctk.StringVar(value="300 DPI (Print Standard)")
        ctk.CTkOptionMenu(scroll, variable=self.var_dpi_mode,
                          values=["300 DPI (Print Standard)", "600 DPI (Ultra Sharp)", "150 DPI (Fast Draft)"],
                          command=lambda _: self._schedule_update()).pack(fill="x", padx=4, pady=(0, 6))

        self.var_bleed_mm = self._slider(scroll, "Artwork Bleed Expansion", 0.0, 5.0, 0.0, step=0.5, suffix=" mm",
                                         help_text="Extends artwork color outward to prevent white edges during cutting shifts")

        # ── Sheet Layout
        self._section_label(scroll, "📄  Sheet Layout")
        self.var_sheet_mode = self._checkbox(scroll, "Enable Sticker Sheet Grid Mode", True)

        ctk.CTkLabel(scroll, text="Paper Size Preset", font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=4)
        self.var_preset = ctk.StringVar(value="A4")
        ctk.CTkOptionMenu(scroll, variable=self.var_preset,
                          values=list(PAGE_PRESETS.keys()) + ["Custom"],
                          command=self._on_preset_change).pack(fill="x", padx=4, pady=(0, 6))

        self.custom_frame = ctk.CTkFrame(scroll, fg_color=BG_CARD, corner_radius=8)
        inner_c = ctk.CTkFrame(self.custom_frame, fg_color="transparent")
        inner_c.pack(fill="x", padx=8, pady=6)

        ctk.CTkLabel(inner_c, text="Units", font=FONT_SMALL, text_color=TEXT_MUTED).grid(row=0, column=0, padx=(0,6), sticky="w")
        self.var_custom_unit = ctk.StringVar(value="inches")
        ctk.CTkOptionMenu(inner_c, variable=self.var_custom_unit, values=["inches", "mm"], width=90,
                          command=self._on_custom_unit_change).grid(row=0, column=1, sticky="w")

        self.lbl_custom_w = ctk.CTkLabel(inner_c, text="Width (in)", font=FONT_SMALL, text_color=TEXT_MUTED)
        self.lbl_custom_w.grid(row=1, column=0, padx=(0,6), pady=(6,0), sticky="w")
        self.var_custom_w = ctk.StringVar(value="12")
        ctk.CTkEntry(inner_c, textvariable=self.var_custom_w, width=90).grid(row=1, column=1, pady=(6,0))

        self.lbl_custom_h = ctk.CTkLabel(inner_c, text="Height (in)", font=FONT_SMALL, text_color=TEXT_MUTED)
        self.lbl_custom_h.grid(row=2, column=0, padx=(0,6), pady=(6,0), sticky="w")
        self.var_custom_h = ctk.StringVar(value="18")
        ctk.CTkEntry(inner_c, textvariable=self.var_custom_h, width=90).grid(row=2, column=1, pady=(6,0))

        btn_row = ctk.CTkFrame(self.custom_frame, fg_color="transparent")
        btn_row.pack(fill="x", padx=8, pady=(0, 6))
        ctk.CTkButton(btn_row, text="12\"x18\"", width=52, height=24, font=FONT_SMALL,
                      command=lambda: self._set_quick_preset(12, 18, "inches")).pack(side="left", padx=2)
        ctk.CTkButton(btn_row, text="12\"x12\"", width=52, height=24, font=FONT_SMALL,
                      command=lambda: self._set_quick_preset(12, 12, "inches")).pack(side="left", padx=2)
        ctk.CTkButton(btn_row, text="A4", width=42, height=24, font=FONT_SMALL,
                      command=lambda: self._set_quick_preset(210, 297, "mm")).pack(side="left", padx=2)
        ctk.CTkButton(btn_row, text="A3", width=42, height=24, font=FONT_SMALL,
                      command=lambda: self._set_quick_preset(297, 420, "mm")).pack(side="left", padx=2)

        self.custom_frame.pack_forget()

        self.var_spacing   = self._slider(scroll, "Sticker Spacing (Gap)", 1, 20, 5.0, step=0.5, suffix=" mm")
        self.var_margin    = self._slider(scroll, "Sheet Margin",          5, 30, 10,  step=1.0, suffix=" mm")
        self.var_max_stk   = self._slider(scroll, "Max Stickers (0=all)", 0, 100, 0,  step=1,   suffix="")
        self.var_reg_marks = self._checkbox(scroll, "Plotter Registration Marks (L-Marks)", True)

        # ── Exports
        self._section_label(scroll, "💾  Export Cutlines")
        exports = [
            ("📐  AutoCAD DXF   (Vinyl Plotter)", ACCENT,    self._export_dxf),
            ("🔷  Vector SVG    (Cutline Layer)",  "#0891b2", self._export_svg),
            ("🖨  Print & Cut PDF",                "#dc2626", self._export_pdf_combined),
            ("✂  Cutlines-Only PDF",               ACCENT2,  self._export_pdf_cutlines),
            ("🎨  Artwork-Only PDF",               "#059669", self._export_pdf_artwork),
            ("🖼  Save Preview as PNG  [Ctrl+S]",  "#7c3aed", self._export_png_preview),
            ("📦  Download All as ZIP  [Ctrl+E]",  "#374151", self._export_zip),
        ]
        for txt, color, cmd in exports:
            ctk.CTkButton(scroll, text=txt, fg_color=color, hover_color=BG_CARD,
                          command=cmd, font=FONT_SMALL, height=34).pack(fill="x", padx=4, pady=3)

    # ─── Canvas ───────────────────────────────────────────────────────────────
    def _build_canvas(self, parent):
        right = ctk.CTkFrame(parent, fg_color=BG_DARK, corner_radius=0)
        right.pack(side="right", fill="both", expand=True)

        # Toolbar
        tb = ctk.CTkFrame(right, fg_color=BG_PANEL, height=44, corner_radius=0)
        tb.pack(fill="x")
        tb.pack_propagate(False)

        # Zoom controls (left side)
        ctk.CTkButton(tb, text="➕", command=self._zoom_in,  width=36, height=30,
                      fg_color=BG_CARD, hover_color="#475569").pack(side="left", padx=(10,4), pady=6)
        ctk.CTkButton(tb, text="➖", command=self._zoom_out, width=36, height=30,
                      fg_color=BG_CARD, hover_color="#475569").pack(side="left", padx=4, pady=6)
        ctk.CTkButton(tb, text="⊡ Fit", command=self._zoom_fit, width=64, height=30,
                      fg_color=BG_CARD, hover_color="#475569").pack(side="left", padx=4, pady=6)
        self.lbl_zoom = ctk.CTkLabel(tb, text="100%", font=FONT_SMALL, text_color=TEXT_MUTED, width=50)
        self.lbl_zoom.pack(side="left", padx=8)

        # Separator
        ctk.CTkFrame(tb, fg_color=BG_CARD, width=1, height=28).pack(side="left", padx=8, pady=6)

        # ── Edit mode buttons
        self.btn_edit = ctk.CTkButton(
            tb, text="✏  Edit Cutline Handles",
            command=self._toggle_edit_mode,
            fg_color=BG_CARD, hover_color="#7c3aed",
            font=FONT_SMALL, height=30, width=180
        )
        self.btn_edit.pack(side="left", padx=4, pady=6)

        self.btn_reset_edit = ctk.CTkButton(
            tb, text="↺ Reset",
            command=lambda: self._exit_edit_mode(apply=False),
            fg_color="#7f1d1d", hover_color="#991b1b",
            font=FONT_SMALL, height=30, width=70
        )
        # Only shown in edit mode; start hidden

        self.btn_apply_edit = ctk.CTkButton(
            tb, text="✅ Apply Edits",
            command=lambda: self._exit_edit_mode(apply=True),
            fg_color=GREEN, hover_color="#059669",
            font=FONT_SMALL, height=30, width=110
        )
        # Only shown in edit mode

        # Edit-mode hint label
        self.lbl_edit_hint = ctk.CTkLabel(
            tb, text="⚠  Drag handles · Right-click to delete · Esc to cancel",
            font=("Segoe UI", 9), text_color=AMBER
        )

        # Status right-side
        right_info = ctk.CTkFrame(tb, fg_color="transparent")
        right_info.pack(side="right", padx=16, pady=6)
        self.lbl_status = ctk.CTkLabel(right_info, text="No file loaded",
                                       font=FONT_SMALL, text_color=TEXT_MUTED)
        self.lbl_status.pack(side="right")
        self.lbl_cutlines = ctk.CTkLabel(right_info, text="",
                                         font=FONT_SMALL, text_color=CYAN)
        self.lbl_cutlines.pack(side="right", padx=16)

        # Progress bar
        self.progress_bar = ctk.CTkProgressBar(right, height=3, corner_radius=0,
                                               fg_color=BG_PANEL, progress_color=ACCENT2)
        self.progress_bar.set(0)
        self.progress_bar.pack(fill="x")
        self.progress_bar.pack_forget()

        # Canvas
        self.canvas_frame = ctk.CTkFrame(right, fg_color="#090d16", corner_radius=0)
        self.canvas_frame.pack(fill="both", expand=True)

        self.canvas = tk.Canvas(self.canvas_frame, bg="#0a0f1e",
                                cursor="crosshair", highlightthickness=0)
        self.canvas.pack(fill="both", expand=True)
        self._draw_empty_state()

        # Bindings — managed dynamically based on edit_mode
        self.canvas.bind("<Configure>", lambda e: self._on_canvas_configure(e))
        self._bind_normal_canvas()

    # ─── Canvas bindings switcher ─────────────────────────────────────────────
    def _bind_normal_canvas(self):
        self.canvas.unbind("<ButtonPress-1>")
        self.canvas.unbind("<B1-Motion>")
        self.canvas.unbind("<ButtonRelease-1>")
        self.canvas.unbind("<Button-3>")
        self.canvas.bind("<ButtonPress-2>",  self._pan_start)
        self.canvas.bind("<B2-Motion>",      self._pan_move)
        self.canvas.bind("<MouseWheel>",     self._scroll_zoom)
        self.canvas.bind("<ButtonPress-3>",  self._pan_start)
        self.canvas.bind("<B3-Motion>",      self._pan_move)

    def _bind_edit_canvas(self):
        self.canvas.unbind("<ButtonPress-2>")
        self.canvas.unbind("<B2-Motion>")
        self.canvas.unbind("<ButtonPress-3>")
        self.canvas.unbind("<B3-Motion>")
        self.canvas.bind("<ButtonPress-1>",   self._on_edit_press)
        self.canvas.bind("<B1-Motion>",       self._on_edit_drag)
        self.canvas.bind("<ButtonRelease-1>", self._on_edit_release)
        self.canvas.bind("<Button-3>",        self._on_edit_right_click)
        self.canvas.bind("<MouseWheel>",      self._scroll_zoom)

    def _on_canvas_configure(self, _event):
        if self.edit_mode:
            self._refresh_canvas()
            self._draw_edit_overlays()
        else:
            self._refresh_canvas()

    # ─── Helpers ──────────────────────────────────────────────────────────────
    def _section_label(self, parent, text):
        f = ctk.CTkFrame(parent, fg_color=BG_CARD, corner_radius=8)
        f.pack(fill="x", padx=4, pady=(10, 4))
        ctk.CTkLabel(f, text=text, font=FONT_HEAD, text_color="white").pack(
            anchor="w", padx=12, pady=6)

    def _slider(self, parent, label, mn, mx, default, step=1, suffix="", help_text=None):
        var = ctk.DoubleVar(value=default)
        row = ctk.CTkFrame(parent, fg_color="transparent")
        row.pack(fill="x", padx=4, pady=2)
        lbl = ctk.CTkLabel(row, text=f"{label}:  {default}{suffix}",
                           font=FONT_SMALL, text_color=TEXT_MUTED)
        lbl.pack(anchor="w")
        slider = ctk.CTkSlider(row, from_=mn, to=mx, variable=var,
                               number_of_steps=max(1, int((mx - mn) / step)))
        slider.pack(fill="x")
        if help_text:
            ctk.CTkLabel(row, text=help_text, font=("Segoe UI", 9),
                         text_color="#64748b", wraplength=320).pack(anchor="w")

        def on_change(val):
            lbl.configure(text=f"{label}:  {round(float(val), 2)}{suffix}")
            self._schedule_update()

        slider.configure(command=on_change)
        return var

    def _checkbox(self, parent, label, default):
        var = ctk.BooleanVar(value=default)
        ctk.CTkCheckBox(parent, text=label, variable=var, font=FONT_SMALL,
                        command=self._schedule_update).pack(anchor="w", padx=4, pady=3)
        return var

    def _on_preset_change(self, val):
        if val == "Custom":
            self.custom_frame.pack(fill="x", padx=4, pady=(0, 6))
        else:
            self.custom_frame.pack_forget()
        self._schedule_update()

    def _on_custom_unit_change(self, unit):
        if unit == "inches":
            self.lbl_custom_w.configure(text="Width (in)")
            self.lbl_custom_h.configure(text="Height (in)")
        else:
            self.lbl_custom_w.configure(text="Width (mm)")
            self.lbl_custom_h.configure(text="Height (mm)")
        self._schedule_update()

    def _set_quick_preset(self, w, h, unit):
        self.var_preset.set("Custom")
        self.custom_frame.pack(fill="x", padx=4, pady=(0, 6))
        self.var_custom_unit.set(unit)
        self._on_custom_unit_change(unit)
        self.var_custom_w.set(str(w))
        self.var_custom_h.set(str(h))
        self._schedule_update()

    def _open_enhancer_modal(self):
        active_img = self.current_img
        if not active_img and self.loaded_photos:
            active_img = self.loaded_photos[0].get("img")

        if not active_img:
            self._toast("Please load an artwork graphic first!", color=AMBER)
            return

        def _apply_enhanced(new_img):
            self.current_img = new_img
            if self.loaded_photos:
                self.loaded_photos[0]["img"] = new_img
            self._toast("✨ Graphic unblurred & clear image applied!", color=GREEN)
            self._schedule_update()

        ImageEnhancerModal(self, active_img, _apply_enhanced)

    def _toast(self, msg, color=GREEN):
        try:
            ToastNotification(self, msg, color=color)
        except Exception:
            pass

    def _draw_empty_state(self):
        self.canvas.delete("all")
        w = self.canvas.winfo_width() or 900
        h = self.canvas.winfo_height() or 600
        step = 30
        for x in range(0, w, step):
            for y in range(0, h, step):
                self.canvas.create_oval(x, y, x+1, y+1, fill="#1e293b", outline="")
        cx, cy = w // 2, h // 2
        self.canvas.create_text(cx, cy - 40, text="✂", font=("Segoe UI", 60), fill=ACCENT)
        self.canvas.create_text(cx, cy + 30, text="Drag & Drop an image or PDF here",
                                font=("Segoe UI", 16), fill=TEXT_MUTED)
        self.canvas.create_text(cx, cy + 60, text="or click  Open  [Ctrl+O]  in the toolbar",
                                font=("Segoe UI", 11), fill=BG_CARD)
        self.drop_target()

    def drop_target(self):
        try:
            from tkinterdnd2 import DND_FILES
            self.canvas.drop_target_register(DND_FILES)
            self.canvas.dnd_bind("<<Drop>>", self._on_drop)
        except Exception:
            pass

    def _on_drop(self, event):
        raw = event.data.strip()
        import re
        paths = re.findall(r'\{([^}]+)\}|(\S+)', raw)
        clean_paths = [p[0] or p[1] for p in paths]
        valid_paths = [p for p in clean_paths if os.path.exists(p)]
        if valid_paths:
            self._add_files(valid_paths)

    def _open_new_window(self, paths=None):
        """Spawns a new independent window instance of Sticker Studio Pro."""
        new_app = StickerStudioApp()
        if paths:
            new_app.after(300, lambda: new_app._add_files(paths))
        new_app.focus()
        return new_app

    # ─── File Handling ────────────────────────────────────────────────────────
    def _open_file(self):
        paths = filedialog.askopenfilenames(
            title="Select One or Multiple Sticker Photos / Graphics",
            filetypes=[("All supported", "*.png *.jpg *.jpeg *.webp *.pdf"),
                       ("Images", "*.png *.jpg *.jpeg *.webp"),
                       ("PDF", "*.pdf")])
        if paths:
            self._add_files(paths)

    def _add_files(self, paths: list[str] | tuple[str]):
        added_count = 0
        for path in paths:
            try:
                ext = os.path.splitext(path)[1].lower()
                if ext == ".pdf":
                    import fitz
                    doc = fitz.open(path)
                    for page_idx in range(len(doc)):
                        page = doc[page_idx]
                        pix = page.get_pixmap(dpi=300)
                        img = Image.frombytes("RGBA" if pix.alpha else "RGB", (pix.width, pix.height), pix.samples).convert("RGBA")
                        name = f"{os.path.basename(path)} (p.{page_idx+1})"
                        self.loaded_photos.append({
                            "path": path, "img": img, "name": name, "copies": 1,
                            "size_mode": "50 mm (2\")", "target_w_mm": 50.0, "custom_w_mm": 50.0
                        })
                        added_count += 1
                else:
                    img = Image.open(path).convert("RGBA")
                    name = os.path.basename(path)
                    self.loaded_photos.append({
                        "path": path, "img": img, "name": name, "copies": 1,
                        "size_mode": "50 mm (2\")", "target_w_mm": 50.0, "custom_w_mm": 50.0
                    })
                    added_count += 1
                self._add_recent(path)
            except Exception as e:
                self._toast(f"Error loading {os.path.basename(path)}: {e}", color="#dc2626")

        if added_count > 0:
            if self.edit_mode:
                self._exit_edit_mode(apply=False, silent=True)
            self._render_photos_list()
            self._toast(f"Added {added_count} photo(s)!")
            self._run_processing()

    def _clear_all_photos(self):
        self.loaded_photos.clear()
        self._render_photos_list()
        self._draw_empty_state()
        self.lbl_status.configure(text="Ready — Add photos to begin")
        self.lbl_cutlines.configure(text="✂ 0 Cutlines")

    def _render_photos_list(self):
        for widget in self.photos_container.winfo_children():
            widget.destroy()

        if not self.loaded_photos:
            ctk.CTkLabel(self.photos_container, text="No photos added yet",
                         font=FONT_SMALL, text_color=TEXT_MUTED).pack(anchor="w", padx=4, pady=4)
            return

        for idx, item in enumerate(self.loaded_photos):
            card = ctk.CTkFrame(self.photos_container, fg_color=BG_CARD, corner_radius=6)
            card.pack(fill="x", padx=2, pady=3)
            
            top_r = ctk.CTkFrame(card, fg_color="transparent")
            top_r.pack(fill="x", padx=6, pady=(4, 2))
            
            name_lbl = ctk.CTkLabel(top_r, text=f"🖼 {item['name']}", font=FONT_SMALL, text_color="white", anchor="w")
            name_lbl.pack(side="left", fill="x", expand=True)

            del_btn = ctk.CTkButton(top_r, text="✕", width=20, height=20, fg_color="#ef4444", hover_color="#dc2626",
                                    font=("Segoe UI", 9, "bold"),
                                    command=lambda i=idx: self._remove_photo(i))
            del_btn.pack(side="right")

            mid_r = ctk.CTkFrame(card, fg_color="transparent")
            mid_r.pack(fill="x", padx=6, pady=2)

            ctk.CTkLabel(mid_r, text="Size:", font=("Segoe UI", 9), text_color=TEXT_MUTED).pack(side="left", padx=(0, 4))

            var_size = ctk.StringVar(value=item.get("size_mode", "50 mm (2\")"))
            opt_size = ctk.CTkOptionMenu(
                mid_r, variable=var_size, width=120, height=22, font=("Segoe UI", 9),
                values=["50 mm (2\")", "30 mm (1.2\")", "75 mm (3\")", "100 mm (4\")", "Original Size", "Custom mm"],
                command=lambda val, i=idx: self._on_photo_size_change(i, val)
            )
            opt_size.pack(side="left")

            if item.get("size_mode") == "Custom mm":
                var_custom = ctk.StringVar(value=str(item.get("target_w_mm", 50.0)))
                ent_custom = ctk.CTkEntry(mid_r, textvariable=var_custom, width=50, height=22, font=("Segoe UI", 9))
                ent_custom.pack(side="left", padx=4)
                ent_custom.bind("<FocusOut>", lambda e, i=idx, v=var_custom: self._on_custom_size_entry(i, v.get()))
                ent_custom.bind("<Return>", lambda e, i=idx, v=var_custom: self._on_custom_size_entry(i, v.get()))

            bot_r = ctk.CTkFrame(card, fg_color="transparent")
            bot_r.pack(fill="x", padx=6, pady=(2, 4))

            w_mm = item.get("target_w_mm")
            if not w_mm:
                w_mm = px_to_mm(item['img'].width, 300)
            aspect = item['img'].height / item['img'].width if item['img'].width > 0 else 1.0
            h_mm = w_mm * aspect

            dim_txt = f"📏 {round(w_mm, 1)} × {round(h_mm, 1)} mm"
            ctk.CTkLabel(bot_r, text=dim_txt, font=("Segoe UI", 9), text_color=CYAN).pack(side="left")

            cp_box = ctk.CTkFrame(bot_r, fg_color="transparent")
            cp_box.pack(side="right")
            
            ctk.CTkLabel(cp_box, text="Copies:", font=("Segoe UI", 9), text_color=TEXT_MUTED).pack(side="left", padx=(0, 4))
            
            btn_dec = ctk.CTkButton(cp_box, text="-", width=18, height=18, fg_color=BG_PANEL,
                                    command=lambda i=idx: self._change_photo_copies(i, -1))
            btn_dec.pack(side="left")

            lbl_cp = ctk.CTkLabel(cp_box, text=str(item["copies"]), width=22, font=FONT_SMALL, text_color="white")
            lbl_cp.pack(side="left", padx=2)

            btn_inc = ctk.CTkButton(cp_box, text="+", width=18, height=18, fg_color=BG_PANEL,
                                    command=lambda i=idx: self._change_photo_copies(i, 1))
            btn_inc.pack(side="left")

    def _on_photo_size_change(self, index: int, val: str):
        if 0 <= index < len(self.loaded_photos):
            photo = self.loaded_photos[index]
            photo["size_mode"] = val
            if "30 mm" in val:
                photo["target_w_mm"] = 30.0
            elif "50 mm" in val:
                photo["target_w_mm"] = 50.0
            elif "75 mm" in val:
                photo["target_w_mm"] = 75.0
            elif "100 mm" in val:
                photo["target_w_mm"] = 100.0
            elif "Original" in val:
                photo["target_w_mm"] = None
            elif "Custom" in val:
                photo["target_w_mm"] = photo.get("custom_w_mm", 50.0)

            self._render_photos_list()
            self._schedule_update()

    def _on_custom_size_entry(self, index: int, val_str: str):
        if 0 <= index < len(self.loaded_photos):
            try:
                val = float(val_str)
                if val > 0:
                    self.loaded_photos[index]["target_w_mm"] = val
                    self.loaded_photos[index]["custom_w_mm"] = val
                    self._schedule_update()
            except ValueError:
                pass

    def _remove_photo(self, index: int):
        if 0 <= index < len(self.loaded_photos):
            del self.loaded_photos[index]
            self._render_photos_list()
            if not self.loaded_photos:
                self._draw_empty_state()
            else:
                self._run_processing()

    def _change_photo_copies(self, index: int, delta: int):
        if 0 <= index < len(self.loaded_photos):
            new_val = max(1, self.loaded_photos[index]["copies"] + delta)
            self.loaded_photos[index]["copies"] = new_val
            self._render_photos_list()
            self._schedule_update()

    def _add_recent(self, path: str):
        if path in self.recent_files:
            self.recent_files.remove(path)
        self.recent_files.insert(0, path)
        self.recent_files = self.recent_files[:MAX_RECENT]

    def _open_output_folder(self):
        os.startfile(self.output_dir)

    def _open_batch_modal(self):
        BatchProcessingModal(self, self._get_current_params, self.output_dir)

    def _get_current_params(self):
        preset = self.var_preset.get()
        unit_var = getattr(self, "var_custom_unit", None)
        u_val = unit_var.get() if unit_var else "mm"
        try:
            w_val = float(self.var_custom_w.get())
            h_val = float(self.var_custom_h.get())
            if u_val == "inches":
                custom = (w_val * 25.4, h_val * 25.4)
            else:
                custom = (w_val, h_val)
        except ValueError:
            custom = None

        return {
            "mode":         self.var_mode.get(),
            "alpha_thresh": int(self.var_alpha_thresh.get()),
            "bg_thresh":    int(self.var_bg_thresh.get()),
            "fill_holes":   self.var_fill_holes.get(),
            "blur_radius":  int(self.var_blur_radius.get()),
            "morph_kernel": int(self.var_morph_kernel.get()),
            "min_area":     self.var_min_area.get(),
            "offset":       self.var_offset.get(),
            "smooth":       self.var_smooth.get(),
            "join_style":   self.var_join.get(),
            "sheet_mode":   self.var_sheet_mode.get(),
            "preset":       preset,
            "custom":       custom,
            "spacing":      self.var_spacing.get(),
            "margin":       self.var_margin.get(),
            "max_stk":      int(self.var_max_stk.get()),
            "reg_marks":    self.var_reg_marks.get(),
        }

    # ─── Processing ───────────────────────────────────────────────────────────
    _update_pending = False

    def _schedule_update(self):
        if not self._update_pending:
            self._update_pending = True
            self.after(300, self._run_processing_scheduled)

    def _run_processing_scheduled(self):
        self._update_pending = False
        self._run_processing()

    def _show_progress(self, show: bool):
        if show:
            self.progress_bar.pack(fill="x", before=self.canvas_frame)
            self.progress_bar.configure(mode="indeterminate")
            self.progress_bar.start()
        else:
            self.progress_bar.stop()
            self.progress_bar.pack_forget()

    def _run_processing(self):
        if not self.loaded_photos:
            return
        if self.edit_mode:
            self._exit_edit_mode(apply=False, silent=True)
        self.lbl_cutlines.configure(text="⏳ Processing...")
        self._show_progress(True)
        threading.Thread(target=self._process_worker, daemon=True).start()

    def _process_worker(self):
        try:
            if not self.loaded_photos:
                self.after(0, lambda: self._show_progress(False))
                self.after(0, self._draw_empty_state)
                return

            dpi_txt = self.var_dpi_mode.get()
            if "600" in dpi_txt:
                target_dpi = 600
            elif "150" in dpi_txt:
                target_dpi = 150
            else:
                target_dpi = 300
            engine.dpi = target_dpi

            scale_pct = self.var_scale_pct.get()
            bleed_mm = self.var_bleed_mm.get()

            items = []
            for photo in self.loaded_photos:
                raw_img = photo["img"]
                w_mm = photo.get("target_w_mm")
                if w_mm and w_mm > 0:
                    img = engine.resize_artwork(raw_img, target_w_mm=w_mm)
                else:
                    img = engine.resize_artwork(raw_img, scale_percent=scale_pct)
                mask = engine.extract_artwork_mask(
                    img,
                    alpha_threshold=int(self.var_alpha_thresh.get()),
                    bg_threshold=int(self.var_bg_thresh.get()),
                    fill_holes=self.var_fill_holes.get(),
                    mode=self.var_mode.get(),
                    blur_radius=int(self.var_blur_radius.get()),
                    morph_kernel=int(self.var_morph_kernel.get()),
                )
                if bleed_mm > 0:
                    img = engine.generate_artwork_bleed(img, mask, bleed_mm=bleed_mm)

                contours = engine.find_contours(mask, min_area_mm2=max(0.5, self.var_min_area.get()))
                offset_polys = engine.generate_offset_polygons(
                    contours,
                    offset_mm=self.var_offset.get(),
                    smooth_tolerance_mm=self.var_smooth.get(),
                    join_style=self.var_join.get()
                )

                copies = photo.get("copies", 1)
                for _ in range(copies):
                    items.append((img, offset_polys))

            if not items:
                self.after(0, lambda: self._show_progress(False))
                return

            preset = self.var_preset.get()
            unit_var = getattr(self, "var_custom_unit", None)
            u_val = unit_var.get() if unit_var else "mm"
            try:
                w_val = float(self.var_custom_w.get())
                h_val = float(self.var_custom_h.get())
                if u_val == "inches":
                    custom = (w_val * 25.4, h_val * 25.4)
                else:
                    custom = (w_val, h_val)
            except ValueError:
                custom = None

            if len(self.loaded_photos) == 1 and self.loaded_photos[0].get("copies", 1) == 1 and self.var_sheet_mode.get():
                img, offset_polys = items[0]
                max_stk = int(self.var_max_stk.get())
                sheet_img, sheet_polys, page_size_px, grid_info = engine.build_sheet_layout(
                    img=img,
                    offset_polys=offset_polys,
                    page_size_name=preset,
                    custom_size_mm=custom if preset == "Custom" else None,
                    spacing_mm=self.var_spacing.get(),
                    margin_mm=self.var_margin.get(),
                    draw_reg_marks=self.var_reg_marks.get(),
                    max_stickers=max_stk if max_stk > 0 else None
                )
                display_img, display_polys = sheet_img, sheet_polys
            elif self.var_sheet_mode.get():
                sheet_img, sheet_polys, page_size_px, placed = engine.build_multi_graphic_sheet_layout(
                    items,
                    page_size_name=preset,
                    custom_size_mm=custom if preset == "Custom" else None,
                    spacing_mm=self.var_spacing.get(),
                    margin_mm=self.var_margin.get(),
                    draw_reg_marks=self.var_reg_marks.get()
                )
                display_img, display_polys = sheet_img, sheet_polys
                grid_info = {"count": placed, "cols": "-", "rows": "-"}
            else:
                display_img, display_polys = items[0][0], items[0][1]
                page_size_px = display_img.size
                grid_info = {"count": 1}

            preview = engine.render_preview(display_img, display_polys)

            self.current_img   = items[0][0]
            self.current_polys = items[0][1]
            self.sheet_polys   = display_polys
            self.page_size_px  = page_size_px
            self.sheet_img     = display_img
            self.preview_img   = preview
            self.grid_info     = grid_info

            self.after(0, self._update_ui, len(display_polys), page_size_px, grid_info)
        except Exception as e:
            self.after(0, self._show_progress, False)
            self.after(0, lambda: self._toast(f"Processing Error:\n{e}", color="#dc2626"))

    def _update_ui(self, cut_count, page_size_px, grid_info):
        w_mm = round(px_to_mm(page_size_px[0], 300), 1)
        h_mm = round(px_to_mm(page_size_px[1], 300), 1)
        grid_str = ""
        if grid_info:
            c, r, n = grid_info.get("cols",0), grid_info.get("rows",0), grid_info.get("count",0)
            sw, sh = grid_info.get("sticker_w_mm",0), grid_info.get("sticker_h_mm",0)
            grid_str = f"  |  {c}×{r} grid = {n} stickers  |  each {sw}×{sh} mm"
        self.lbl_cutlines.configure(
            text=f"✅  {cut_count} cutline(s)  |  Sheet: {w_mm}×{h_mm} mm{grid_str}")
        self._show_progress(False)
        self.canvas_scale  = 1.0
        self.canvas_offset = [0, 0]
        self._zoom_fit()

    # ─── Canvas Rendering ─────────────────────────────────────────────────────
    def _refresh_canvas(self):
        if self.preview_img is None:
            return
        self.canvas.delete("all")
        cw = self.canvas.winfo_width()
        ch = self.canvas.winfo_height()
        if cw < 10 or ch < 10:
            return

        pw, ph = self.preview_img.size
        new_w = int(pw * self.canvas_scale)
        new_h = int(ph * self.canvas_scale)
        scaled = self.preview_img.resize((new_w, new_h), Image.LANCZOS)

        bg_disp = Image.new("RGB", (new_w, new_h), (255, 255, 255))
        if scaled.mode == "RGBA":
            bg_disp.paste(scaled, (0, 0), scaled)
        else:
            bg_disp.paste(scaled, (0, 0))

        self.preview_tk = ImageTk.PhotoImage(bg_disp)
        ox = self.canvas_offset[0] + cw // 2 - new_w // 2
        oy = self.canvas_offset[1] + ch // 2 - new_h // 2

        # Draw a clean paper border and drop shadow on the Tkinter canvas
        self.canvas.create_rectangle(ox + 6, oy + 6, ox + new_w + 6, oy + new_h + 6, fill="#070d19", outline="")
        self.canvas.create_image(ox, oy, anchor="nw", image=self.preview_tk)
        self.canvas.create_rectangle(ox, oy, ox + new_w, oy + new_h, outline="#6366f1", width=1)

        if self.edit_mode:
            self._draw_edit_overlays()

    # ─── Coordinate Helpers ───────────────────────────────────────────────────
    def _get_image_origin(self):
        """Returns (ox, oy) — canvas pixel where the preview image top-left is placed."""
        cw = self.canvas.winfo_width()
        ch = self.canvas.winfo_height()
        if self.preview_img:
            pw, ph = self.preview_img.size
            new_w = int(pw * self.canvas_scale)
            new_h = int(ph * self.canvas_scale)
            ox = self.canvas_offset[0] + cw // 2 - new_w // 2
            oy = self.canvas_offset[1] + ch // 2 - new_h // 2
            return ox, oy
        return 0, 0

    def _img_to_canvas(self, x, y):
        ox, oy = self._get_image_origin()
        return ox + x * self.canvas_scale, oy + y * self.canvas_scale

    def _canvas_to_img(self, cx, cy):
        ox, oy = self._get_image_origin()
        return (cx - ox) / self.canvas_scale, (cy - oy) / self.canvas_scale

    # ─── Edit Mode ────────────────────────────────────────────────────────────
    def _toggle_edit_mode(self):
        if self.edit_mode:
            self._exit_edit_mode(apply=True)
        else:
            self._enter_edit_mode()

    def _enter_edit_mode(self):
        if not self.sheet_polys:
            self._toast("Open a file and process it first.", color=AMBER)
            return

        self.edit_mode = True
        self.edit_polys_coords = []
        self.edit_handle_map   = {}
        self.dragging          = None

        # Simplify polygons to a manageable number of control points
        tol_px = mm_to_px(1.2, engine.dpi)
        for poly in self.sheet_polys:
            simplified = poly.simplify(tol_px, preserve_topology=True)
            if simplified.is_empty:
                continue
            coords = list(simplified.exterior.coords)[:-1]  # drop repeated last pt
            self.edit_polys_coords.append(list(coords))

        # Toolbar: switch to edit buttons
        self.btn_edit.configure(text="✏  Editing…", fg_color="#7c3aed", state="disabled")
        self.btn_reset_edit.pack(side="left", padx=(0, 4), pady=6)
        self.btn_apply_edit.pack(side="left", padx=4, pady=6)
        self.lbl_edit_hint.pack(side="left", padx=8)

        self.canvas.configure(cursor="hand2")
        self._bind_edit_canvas()
        self._refresh_canvas()
        self._draw_edit_overlays()
        self._toast("Edit mode: drag yellow handles · right-click to delete · Esc to cancel", color="#7c3aed")

    def _exit_edit_mode(self, apply=True, silent=False):
        if apply and self.edit_polys_coords:
            new_polys = []
            for coords in self.edit_polys_coords:
                if len(coords) >= 3:
                    try:
                        poly = Polygon(coords)
                        if not poly.is_valid:
                            poly = poly.buffer(0)
                        if not poly.is_empty:
                            new_polys.append(poly)
                    except Exception:
                        pass
            if new_polys:
                self.sheet_polys = new_polys
                preview = engine.render_preview(
                    self.sheet_img if self.sheet_img else self.current_img,
                    new_polys)
                self.preview_img = preview
                if not silent:
                    self._toast("Cutline edits applied!", color=GREEN)

        self.edit_mode = False
        self.edit_polys_coords = []
        self.edit_handle_map   = {}
        self.dragging          = None

        # Restore toolbar
        self.btn_edit.configure(text="✏  Edit Cutline Handles", fg_color=BG_CARD, state="normal")
        self.btn_reset_edit.pack_forget()
        self.btn_apply_edit.pack_forget()
        self.lbl_edit_hint.pack_forget()

        self.canvas.configure(cursor="crosshair")
        self._bind_normal_canvas()
        self._refresh_canvas()

    def _draw_edit_overlays(self):
        """Draw polygon outlines + draggable handles on the canvas (in edit mode)."""
        self.canvas.delete("edit_overlay")
        self.edit_handle_map = {}

        for p_idx, coords in enumerate(self.edit_polys_coords):
            if len(coords) < 2:
                continue

            # Draw filled polygon outline
            canvas_pts = []
            for x, y in coords:
                cx, cy = self._img_to_canvas(x, y)
                canvas_pts.extend([cx, cy])

            if len(canvas_pts) >= 4:
                self.canvas.create_polygon(
                    canvas_pts,
                    outline=CUTLINE_COLOR_OV, fill="",
                    width=2, tags=("edit_overlay",), smooth=False
                )
                # Close line back to start
                sx, sy = self._img_to_canvas(*coords[0])
                ex, ey = self._img_to_canvas(*coords[-1])
                self.canvas.create_line(ex, ey, sx, sy, fill=CUTLINE_COLOR_OV,
                                        width=2, tags=("edit_overlay",))

            # Draw handles
            for pt_idx, (x, y) in enumerate(coords):
                cx, cy = self._img_to_canvas(x, y)
                r = HANDLE_RADIUS
                h_id = self.canvas.create_oval(
                    cx - r, cy - r, cx + r, cy + r,
                    fill=HANDLE_COLOR, outline="white",
                    width=1, tags=("edit_overlay", "handle")
                )
                self.edit_handle_map[h_id] = (p_idx, pt_idx)

    # ─── Edit mode mouse events ───────────────────────────────────────────────
    def _find_handle_at(self, ex, ey, radius=10):
        """Return (poly_idx, pt_idx) of the handle closest to (ex, ey), or None."""
        items = self.canvas.find_overlapping(ex - radius, ey - radius,
                                             ex + radius, ey + radius)
        for item in items:
            if "handle" in self.canvas.gettags(item):
                info = self.edit_handle_map.get(item)
                if info is not None:
                    return info
        return None

    def _on_edit_press(self, event):
        hit = self._find_handle_at(event.x, event.y)
        if hit:
            self.dragging = hit
        else:
            self.dragging = None

    def _on_edit_drag(self, event):
        if self.dragging is None:
            return
        p_idx, pt_idx = self.dragging
        if p_idx >= len(self.edit_polys_coords):
            return
        if pt_idx >= len(self.edit_polys_coords[p_idx]):
            return
        img_x, img_y = self._canvas_to_img(event.x, event.y)
        self.edit_polys_coords[p_idx][pt_idx] = (img_x, img_y)
        self._draw_edit_overlays()  # fast overlay-only redraw (no PIL re-render)

    def _on_edit_release(self, _event):
        self.dragging = None

    def _on_edit_right_click(self, event):
        """Right-click on handle → delete that control point."""
        hit = self._find_handle_at(event.x, event.y)
        if hit:
            p_idx, pt_idx = hit
            coords = self.edit_polys_coords[p_idx]
            if len(coords) > 3:
                coords.pop(pt_idx)
                self._draw_edit_overlays()
            else:
                self._toast("Cannot delete — minimum 3 points required.", color=AMBER)

    # ─── Zoom / Pan ───────────────────────────────────────────────────────────
    def _zoom_in(self):
        self.canvas_scale = min(self.canvas_scale * 1.25, 8.0)
        self.lbl_zoom.configure(text=f"{round(self.canvas_scale*100)}%")
        self._refresh_canvas()

    def _zoom_out(self):
        self.canvas_scale = max(self.canvas_scale / 1.25, 0.1)
        self.lbl_zoom.configure(text=f"{round(self.canvas_scale*100)}%")
        self._refresh_canvas()

    def _zoom_fit(self):
        if self.preview_img is None:
            return
        cw = self.canvas.winfo_width()
        ch = self.canvas.winfo_height()
        if cw < 10 or ch < 10:
            self.after(100, self._zoom_fit)
            return
        pw, ph = self.preview_img.size
        self.canvas_scale  = min((cw - 60) / pw, (ch - 60) / ph)
        self.canvas_offset = [0, 0]
        self.lbl_zoom.configure(text=f"{round(self.canvas_scale*100)}%")
        self._refresh_canvas()

    def _pan_start(self, event):
        self.drag_start = (event.x, event.y)

    def _pan_move(self, event):
        if self.drag_start:
            dx = event.x - self.drag_start[0]
            dy = event.y - self.drag_start[1]
            self.canvas_offset[0] += dx
            self.canvas_offset[1] += dy
            self.drag_start = (event.x, event.y)
            self._refresh_canvas()

    def _scroll_zoom(self, event):
        factor = 1.1 if event.delta > 0 else 0.9
        self.canvas_scale = max(0.1, min(8.0, self.canvas_scale * factor))
        self.lbl_zoom.configure(text=f"{round(self.canvas_scale*100)}%")
        self._refresh_canvas()

    # ─── Exports ──────────────────────────────────────────────────────────────
    def _check_ready(self):
        if self.sheet_img is None or not self.sheet_polys:
            self._toast("Open a file and wait for processing to complete.", color=AMBER)
            return False
        return True

    def _export_dxf(self):
        if not self._check_ready(): return
        path = filedialog.asksaveasfilename(defaultextension=".dxf",
            initialfile="sticker_cutlines.dxf", filetypes=[("AutoCAD DXF", "*.dxf")])
        if path:
            engine.export_dxf(self.sheet_polys, self.page_size_px[1], path)
            self._toast(f"DXF saved!\n{os.path.basename(path)}")

    def _export_svg(self):
        if not self._check_ready(): return
        path = filedialog.asksaveasfilename(defaultextension=".svg",
            initialfile="sticker_cutlines.svg", filetypes=[("Scalable Vector Graphic", "*.svg")])
        if path:
            engine.export_svg(self.page_size_px[0], self.page_size_px[1],
                              self.sheet_polys, path, embed_image=self.sheet_img)
            self._toast(f"SVG saved!\n{os.path.basename(path)}")

    def _export_pdf_combined(self):
        if not self._check_ready(): return
        path = filedialog.asksaveasfilename(defaultextension=".pdf",
            initialfile="print_and_cut.pdf", filetypes=[("PDF File", "*.pdf")])
        if path:
            result = engine.export_pdf_package(self.sheet_img, self.sheet_polys,
                                               self.page_size_px,
                                               os.path.dirname(path),
                                               file_prefix=os.path.splitext(os.path.basename(path))[0])
            os.replace(result["combined_pdf"], path)
            self._toast(f"Print & Cut PDF saved!\n{os.path.basename(path)}")

    def _export_pdf_cutlines(self):
        if not self._check_ready(): return
        path = filedialog.asksaveasfilename(defaultextension=".pdf",
            initialfile="cutlines_only.pdf", filetypes=[("PDF File", "*.pdf")])
        if path:
            result = engine.export_pdf_package(self.sheet_img, self.sheet_polys,
                                               self.page_size_px, self.output_dir)
            os.replace(result["cutlines_pdf"], path)
            self._toast(f"Cutlines PDF saved!\n{os.path.basename(path)}")

    def _export_pdf_artwork(self):
        if not self._check_ready(): return
        path = filedialog.asksaveasfilename(defaultextension=".pdf",
            initialfile="artwork_only.pdf", filetypes=[("PDF File", "*.pdf")])
        if path:
            result = engine.export_pdf_package(self.sheet_img, self.sheet_polys,
                                               self.page_size_px, self.output_dir)
            os.replace(result["artwork_pdf"], path)
            self._toast(f"Artwork PDF saved!\n{os.path.basename(path)}")

    def _export_png_preview(self):
        if self.preview_img is None:
            self._toast("No preview yet. Open a file first.", color=AMBER); return
        path = filedialog.asksaveasfilename(defaultextension=".png",
            initialfile="sticker_preview.png", filetypes=[("PNG Image", "*.png")])
        if path:
            engine.export_png_preview(self.preview_img, path)
            self._toast(f"Preview PNG saved!\n{os.path.basename(path)}")

    def _export_zip(self):
        if not self._check_ready(): return
        import zipfile
        path = filedialog.asksaveasfilename(defaultextension=".zip",
            initialfile="sticker_cutlines_all.zip", filetypes=[("ZIP Archive", "*.zip")])
        if not path:
            return
        tmp = os.path.join(self.output_dir, "_zip_tmp")
        os.makedirs(tmp, exist_ok=True)
        dxf_p = os.path.join(tmp, "sticker_cutlines.dxf")
        svg_p = os.path.join(tmp, "sticker_cutlines.svg")
        png_p = os.path.join(tmp, "sticker_preview.png")
        engine.export_dxf(self.sheet_polys, self.page_size_px[1], dxf_p)
        engine.export_svg(self.page_size_px[0], self.page_size_px[1],
                          self.sheet_polys, svg_p, embed_image=self.sheet_img)
        engine.export_png_preview(self.preview_img, png_p)
        pdf_r = engine.export_pdf_package(self.sheet_img, self.sheet_polys,
                                          self.page_size_px, tmp)
        with zipfile.ZipFile(path, "w") as zf:
            zf.write(dxf_p, "sticker_cutlines.dxf")
            zf.write(svg_p, "sticker_cutlines.svg")
            zf.write(png_p, "sticker_preview.png")
            zf.write(pdf_r["combined_pdf"], "print_and_cut.pdf")
            zf.write(pdf_r["artwork_pdf"],  "artwork_only.pdf")
            zf.write(pdf_r["cutlines_pdf"], "cutlines_only.pdf")
        self._toast(f"All formats saved!\n{os.path.basename(path)}", color="#7c3aed")


# ─── Entry Point ──────────────────────────────────────────────────────────────
if __name__ == "__main__":
    app = StickerStudioApp()
    app.mainloop()
