import os
import io
import uuid
import time
import hashlib
import zipfile
import base64
import shutil
from flask import Flask, render_template, request, jsonify, send_file
from PIL import Image
import fitz  # PyMuPDF
from sticker_engine import StickerEngine, PAGE_PRESETS, mm_to_px, px_to_mm

app = Flask(__name__, static_folder="static", template_folder="templates")
app.config['MAX_CONTENT_LENGTH'] = 100 * 1024 * 1024  # 100 MB max

TEMP_DIR   = os.path.join(os.path.dirname(__file__), "app_temp")
SESSION_TTL = 2 * 3600  # 2 hours — sessions older than this are cleaned up on startup

os.makedirs(TEMP_DIR, exist_ok=True)

# In-memory session store
SESSIONS: dict = {}
engine = StickerEngine(dpi=300)


# ─── Startup cleanup ──────────────────────────────────────────────────────────
def _cleanup_old_sessions():
    """Remove session directories that are older than SESSION_TTL seconds."""
    now = time.time()
    removed = 0
    try:
        for name in os.listdir(TEMP_DIR):
            full = os.path.join(TEMP_DIR, name)
            if os.path.isdir(full):
                age = now - os.path.getmtime(full)
                if age > SESSION_TTL:
                    shutil.rmtree(full, ignore_errors=True)
                    removed += 1
    except Exception as e:
        print(f"[cleanup] Warning: {e}")
    if removed:
        print(f"[cleanup] Removed {removed} stale session(s).")

_cleanup_old_sessions()


# ─── Helpers ──────────────────────────────────────────────────────────────────
def _param_hash(data: dict) -> str:
    """Create a short hash of processing parameters for caching."""
    keys = [
        "page_index", "alpha_threshold", "bg_threshold", "detection_mode",
        "fill_holes", "min_area_mm2", "offset_mm", "smooth_tolerance_mm",
        "join_style", "page_size_name", "custom_w_mm", "custom_h_mm", "custom_unit",
        "spacing_mm", "margin_mm", "draw_reg_marks", "max_stickers", "sheet_mode",
    ]
    sig = "|".join(str(data.get(k, "")) for k in keys)
    return hashlib.md5(sig.encode()).hexdigest()[:12]


def _process_image(img: Image.Image, data: dict) -> dict:
    """Run sticker engine pipeline and return result dict."""
    target_dpi          = int(data.get("dpi", 300))
    engine.dpi          = target_dpi

    scale_percent       = float(data.get("scale_percent", 100))
    bleed_mm            = float(data.get("bleed_mm", 0.0))

    alpha_threshold     = int(data.get("alpha_threshold", 10))
    bg_threshold        = int(data.get("bg_threshold", 240))
    detection_mode      = data.get("detection_mode", "auto")
    fill_holes          = bool(data.get("fill_holes", True))
    min_area_mm2        = float(data.get("min_area_mm2", 5.0))
    blur_radius         = int(data.get("blur_radius", 0))
    morph_kernel        = int(data.get("morph_kernel", 3))

    offset_mm           = float(data.get("offset_mm", 2.0))
    smooth_tolerance_mm = float(data.get("smooth_tolerance_mm", 0.2))
    join_style          = data.get("join_style", "round")

    page_size_name      = data.get("page_size_name", "A4")
    custom_unit         = data.get("custom_unit", "mm")
    custom_w            = float(data.get("custom_w_mm", 210))
    custom_h            = float(data.get("custom_h_mm", 297))

    if custom_unit == "in":
        custom_w_mm = custom_w * 25.4
        custom_h_mm = custom_h * 25.4
    else:
        custom_w_mm = custom_w
        custom_h_mm = custom_h

    spacing_mm          = float(data.get("spacing_mm", 5.0))
    margin_mm           = float(data.get("margin_mm", 10.0))
    draw_reg_marks      = bool(data.get("draw_reg_marks", True))
    max_stickers        = int(data.get("max_stickers", 0))
    sheet_mode          = bool(data.get("sheet_mode", True))

    # Apply scaling
    scaled_img = engine.resize_artwork(img, scale_percent=scale_percent)

    mask = engine.extract_artwork_mask(
        scaled_img,
        alpha_threshold=alpha_threshold,
        bg_threshold=bg_threshold,
        fill_holes=fill_holes,
        mode=detection_mode,
        blur_radius=blur_radius,
        morph_kernel=morph_kernel,
    )

    if bleed_mm > 0:
        scaled_img = engine.generate_artwork_bleed(scaled_img, mask, bleed_mm=bleed_mm)

    contours     = engine.find_contours(mask, min_area_mm2=min_area_mm2)
    offset_polys = engine.generate_offset_polygons(
        contours,
        offset_mm=offset_mm,
        smooth_tolerance_mm=smooth_tolerance_mm,
        join_style=join_style
    )

    grid_info = {}
    if sheet_mode:
        custom_size = (custom_w_mm, custom_h_mm) if page_size_name == "Custom" else None
        sheet_img, sheet_polys, page_size_px, grid_info = engine.build_sheet_layout(
            img=scaled_img,
            offset_polys=offset_polys,
            page_size_name=page_size_name,
            custom_size_mm=custom_size,
            spacing_mm=spacing_mm,
            margin_mm=margin_mm,
            draw_reg_marks=draw_reg_marks,
            max_stickers=max_stickers if max_stickers > 0 else None
        )
        display_img   = sheet_img
        display_polys = sheet_polys
    else:
        display_img   = scaled_img
        display_polys = offset_polys
        page_size_px  = scaled_img.size

    return {
        "display_img":   display_img,
        "display_polys": display_polys,
        "page_size_px":  page_size_px,
        "grid_info":     grid_info,
        "sticker_w_mm":  round(px_to_mm(scaled_img.width, engine.dpi), 1),
        "sticker_h_mm":  round(px_to_mm(scaled_img.height, engine.dpi), 1),
    }


# ─── Routes ───────────────────────────────────────────────────────────────────
@app.route("/")
def index():
    sample_files = []
    w_dir = os.path.dirname(__file__)
    for root, dirs, files in os.walk(w_dir):
        for f in files:
            if (f.lower().endswith(('.png', '.jpg', '.jpeg', '.pdf'))
                    and not f.startswith('debug_')
                    and 'app_temp' not in root
                    and 'test_output' not in root):
                rel_path = os.path.relpath(os.path.join(root, f), w_dir)
                sample_files.append(rel_path)
    return render_template("index.html", samples=sample_files[:10])


@app.route("/api/upload", methods=["POST"])
def upload_file():
    uploaded_files = request.files.getlist('files') or request.files.getlist('file')
    if not uploaded_files or uploaded_files[0].filename == '':
        return jsonify({"error": "No selected file(s)"}), 400

    session_id  = str(uuid.uuid4())
    session_dir = os.path.join(TEMP_DIR, session_id)
    os.makedirs(session_dir, exist_ok=True)

    pages = []
    try:
        for file in uploaded_files:
            filename = file.filename
            file_path = os.path.join(session_dir, filename)
            file.save(file_path)

            if filename.lower().endswith(".pdf"):
                doc = fitz.open(file_path)
                for idx in range(len(doc)):
                    page = doc[idx]
                    pix  = page.get_pixmap(dpi=300)
                    img_path = os.path.join(session_dir, f"{filename}_page_{idx+1}.png")
                    pix.save(img_path)
                    pages.append({"page_index": len(pages), "label": f"{filename} (p.{idx+1})",
                                  "img_path": img_path, "width": pix.width, "height": pix.height})
            else:
                img = Image.open(file_path).convert("RGBA")
                img_path = os.path.join(session_dir, f"input_{len(pages)}.png")
                img.save(img_path)
                pages.append({"page_index": len(pages), "label": filename,
                              "img_path": img_path, "width": img.width, "height": img.height})
    except Exception as e:
        shutil.rmtree(session_dir, ignore_errors=True)
        return jsonify({"error": f"Failed to load file(s): {e}"}), 400

    SESSIONS[session_id] = {"session_dir": session_dir, "filename": uploaded_files[0].filename,
                             "pages": pages, "results": {}, "cache": {}}

    return jsonify({"session_id": session_id, "filename": uploaded_files[0].filename, "pages": pages})


@app.route("/api/load_sample", methods=["POST"])
def load_sample():
    data     = request.json or {}
    rel_path = data.get("sample_path")
    if not rel_path:
        return jsonify({"error": "No sample path provided"}), 400

    full_path = os.path.abspath(os.path.join(os.path.dirname(__file__), rel_path))
    if not os.path.exists(full_path):
        return jsonify({"error": "Sample file not found"}), 404

    session_id  = str(uuid.uuid4())
    session_dir = os.path.join(TEMP_DIR, session_id)
    os.makedirs(session_dir, exist_ok=True)

    filename = os.path.basename(full_path)
    pages    = []
    try:
        if filename.lower().endswith(".pdf"):
            doc = fitz.open(full_path)
            for idx in range(len(doc)):
                page = doc[idx]
                pix  = page.get_pixmap(dpi=300)
                img_path = os.path.join(session_dir, f"page_{idx+1}.png")
                pix.save(img_path)
                pages.append({"page_index": idx, "label": f"Page {idx+1}",
                              "img_path": img_path, "width": pix.width, "height": pix.height})
        else:
            img = Image.open(full_path).convert("RGBA")
            img_path = os.path.join(session_dir, "input.png")
            img.save(img_path)
            pages.append({"page_index": 0, "label": filename,
                          "img_path": img_path, "width": img.width, "height": img.height})
    except Exception as e:
        shutil.rmtree(session_dir, ignore_errors=True)
        return jsonify({"error": f"Failed to load sample: {e}"}), 400

    SESSIONS[session_id] = {"session_dir": session_dir, "filename": filename,
                             "pages": pages, "results": {}, "cache": {}}

    return jsonify({"session_id": session_id, "filename": filename, "pages": pages})


@app.route("/api/process", methods=["POST"])
def process():
    data       = request.json or {}
    session_id = data.get("session_id")
    page_index = int(data.get("page_index", 0))

    if not session_id or session_id not in SESSIONS:
        return jsonify({"error": "Invalid session ID"}), 400

    sess = SESSIONS[session_id]
    if page_index >= len(sess["pages"]):
        return jsonify({"error": "Invalid page index"}), 400

    # ── Param-hash caching: return cached result if params unchanged ──────────
    phash = _param_hash(data)
    cache_key = f"{page_index}:{phash}"
    if cache_key in sess["cache"]:
        return jsonify(sess["cache"][cache_key])

    page_info = sess["pages"][page_index]
    img_path  = page_info["img_path"]

    try:
        img = engine.load_image(img_path)
        res = _process_image(img, data)
    except Exception as e:
        return jsonify({"error": str(e)}), 500

    display_img   = res["display_img"]
    display_polys = res["display_polys"]
    page_size_px  = res["page_size_px"]
    grid_info     = res["grid_info"]

    preview_pil = engine.render_preview(display_img, display_polys)

    # ── Preview base64 ────────────────────────────────────────────────────────
    buf = io.BytesIO()
    preview_pil.save(buf, format="PNG")
    b64_preview = base64.b64encode(buf.getvalue()).decode("utf-8")

    # ── Export files ─────────────────────────────────────────────────────────
    session_dir = sess["session_dir"]
    output_dir  = os.path.join(session_dir, "outputs")
    os.makedirs(output_dir, exist_ok=True)

    dxf_file = os.path.join(output_dir, "sticker_cutlines.dxf")
    svg_file = os.path.join(output_dir, "sticker_cutlines.svg")
    png_file = os.path.join(output_dir, "sticker_preview.png")

    engine.export_dxf(display_polys, page_size_px[1], dxf_file)
    engine.export_svg(page_size_px[0], page_size_px[1], display_polys, svg_file,
                      embed_image=display_img)
    engine.export_png_preview(preview_pil, png_file)

    pdf_dict = engine.export_pdf_package(display_img, display_polys, page_size_px, output_dir)

    zip_file = os.path.join(output_dir, "sticker_cutlines_all.zip")
    with zipfile.ZipFile(zip_file, 'w') as zf:
        zf.write(dxf_file, arcname="sticker_cutlines.dxf")
        zf.write(svg_file, arcname="sticker_cutlines.svg")
        zf.write(png_file, arcname="sticker_preview.png")
        zf.write(pdf_dict["combined_pdf"], arcname="print_and_cut.pdf")
        zf.write(pdf_dict["artwork_pdf"],  arcname="artwork_only.pdf")
        zf.write(pdf_dict["cutlines_pdf"], arcname="cutlines_only.pdf")

    sess["results"] = {
        "dxf":          dxf_file,
        "svg":          svg_file,
        "png_preview":  png_file,
        "pdf_combined": pdf_dict["combined_pdf"],
        "pdf_artwork":  pdf_dict["artwork_pdf"],
        "pdf_cutlines": pdf_dict["cutlines_pdf"],
        "zip":          zip_file,
        "count":        len(display_polys),
        "width_mm":     round(px_to_mm(page_size_px[0], engine.dpi), 1),
        "height_mm":    round(px_to_mm(page_size_px[1], engine.dpi), 1),
    }

    response_payload = {
        "preview_b64": f"data:image/png;base64,{b64_preview}",
        "stats": {
            "cutline_count":    len(display_polys),
            "width_mm":         sess["results"]["width_mm"],
            "height_mm":        sess["results"]["height_mm"],
            "sticker_size_mm":  f"{res['sticker_w_mm']} x {res['sticker_h_mm']} mm",
            "grid":             grid_info,
        }
    }

    # Store in cache (cap at 8 entries per session)
    if len(sess["cache"]) >= 8:
        oldest_key = next(iter(sess["cache"]))
        del sess["cache"][oldest_key]
    sess["cache"][cache_key] = response_payload

    return jsonify(response_payload)


@app.route("/api/download/<session_id>/<export_type>")
def download_export(session_id, export_type):
    if session_id not in SESSIONS:
        return "Invalid session", 400

    results   = SESSIONS[session_id].get("results", {})
    file_path = results.get(export_type)

    if not file_path or not os.path.exists(file_path):
        return "File not found — please process the image first", 404

    return send_file(file_path, as_attachment=True)


@app.route("/api/enhance", methods=["POST"])
def enhance_image_route():
    data = request.json or {}
    session_id = data.get("session_id")
    page_index = int(data.get("page_index", 0))

    if not session_id or session_id not in SESSIONS:
        return jsonify({"error": "Invalid session ID"}), 400

    sess = SESSIONS[session_id]
    if page_index >= len(sess["pages"]):
        return jsonify({"error": "Invalid page index"}), 400

    page_info = sess["pages"][page_index]
    orig_img_path = page_info.get("orig_img_path", page_info["img_path"])
    if "orig_img_path" not in page_info:
        page_info["orig_img_path"] = orig_img_path

    deblur_amount  = float(data.get("deblur_amount", 1.0))
    denoise_amount = float(data.get("denoise_amount", 0.3))
    contrast_boost = float(data.get("contrast_boost", 1.2))
    upscale_factor = float(data.get("upscale_factor", 2.0))
    edge_sharpen   = bool(data.get("edge_sharpen", True))
    alpha_cleanup  = bool(data.get("alpha_cleanup", True))
    apply_to_session = bool(data.get("apply", False))

    try:
        source_img = engine.load_image(orig_img_path)
        enhanced_img = engine.enhance_image(
            source_img,
            deblur_amount=deblur_amount,
            denoise_amount=denoise_amount,
            contrast_boost=contrast_boost,
            upscale_factor=upscale_factor,
            edge_sharpen=edge_sharpen,
            alpha_cleanup=alpha_cleanup
        )
    except Exception as e:
        return jsonify({"error": f"Enhancement failed: {e}"}), 500

    buf = io.BytesIO()
    enhanced_img.save(buf, format="PNG")
    b64_enhanced = base64.b64encode(buf.getvalue()).decode("utf-8")

    buf_orig = io.BytesIO()
    source_img.save(buf_orig, format="PNG")
    b64_orig = base64.b64encode(buf_orig.getvalue()).decode("utf-8")

    if apply_to_session:
        session_dir = sess["session_dir"]
        enhanced_path = os.path.join(session_dir, f"enhanced_page_{page_index+1}.png")
        enhanced_img.save(enhanced_path, format="PNG")
        page_info["img_path"] = enhanced_path
        page_info["width"] = enhanced_img.width
        page_info["height"] = enhanced_img.height
        sess["cache"].clear()

    return jsonify({
        "success": True,
        "b64_enhanced": f"data:image/png;base64,{b64_enhanced}",
        "b64_orig": f"data:image/png;base64,{b64_orig}",
        "orig_width": source_img.width,
        "orig_height": source_img.height,
        "enhanced_width": enhanced_img.width,
        "enhanced_height": enhanced_img.height,
        "applied": apply_to_session
    })


if __name__ == "__main__":
    print("Starting Sticker Cutline & Plotter Sheet Generator GUI Server...")
    print("Access the app at http://127.0.0.1:5000")
    app.run(host="127.0.0.1", port=5000, debug=False)
