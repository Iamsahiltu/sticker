document.addEventListener("DOMContentLoaded", () => {
    let currentSessionId = null;
    let currentPageIndex = 0;
    let currentScale = 1.0;
    let debounceTimer = null;
    let isPanning = false;
    let panStart = { x: 0, y: 0 };
    let panOffset = { x: 0, y: 0 };

    const fileInput = document.getElementById("fileInput");
    const dropzone = document.getElementById("dropzone");
    const canvasWrapper = document.getElementById("canvasWrapper");
    const previewImage = document.getElementById("previewImage");
    const loaderOverlay = document.getElementById("loaderOverlay");
    const pageBar = document.getElementById("pageBar");
    const pageChips = document.getElementById("pageChips");
    const viewportInner = document.getElementById("viewportInner");
    const viewport = document.querySelector(".viewport");

    const sampleModal = document.getElementById("sampleModal");
    const btnSampleLoad = document.getElementById("btnSampleLoad");
    const btnCloseModal = document.getElementById("btnCloseModal");

    const paperSizeModal = document.getElementById("paperSizeModal");
    const promptPagePreset = document.getElementById("promptPagePreset");
    const promptCustomDims = document.getElementById("promptCustomDims");
    const promptCustomW = document.getElementById("promptCustomW");
    const promptCustomH = document.getElementById("promptCustomH");
    const btnClosePaperModal = document.getElementById("btnClosePaperModal");
    const btnConfirmPaperSize = document.getElementById("btnConfirmPaperSize");
    let pendingDroppedFiles = null;
    let paperSizeConfirmed = false;

    const licenseModal = document.getElementById("licenseModal");
    const btnLicense = document.getElementById("btnLicense");
    const btnCloseLicense = document.getElementById("btnCloseLicense");
    const licenseKeyInput = document.getElementById("licenseKeyInput");
    const btnActivateLicense = document.getElementById("btnActivateLicense");
    const licenseStatus = document.getElementById("licenseStatus");

    const paramOffset = document.getElementById("paramOffset");
    const paramSmooth = document.getElementById("paramSmooth");
    const paramJoinStyle = document.getElementById("paramJoinStyle");
    const paramDetectionMode = document.getElementById("paramDetectionMode");
    const paramAlphaThresh = document.getElementById("paramAlphaThresh");
    const paramBgThresh = document.getElementById("paramBgThresh");
    const paramFillHoles = document.getElementById("paramFillHoles");
    const paramSheetMode = document.getElementById("paramSheetMode");
    const paramScale = document.getElementById("paramScale");
    const paramRotation = document.getElementById("paramRotation");
    const paramFlipH = document.getElementById("paramFlipH");
    const paramFlipV = document.getElementById("paramFlipV");
    const paramDpi = document.getElementById("paramDpi");
    const paramBleed = document.getElementById("paramBleed");
    const btnRemoveBg = document.getElementById("btnRemoveBg");
    let isProLicensed = false;

    const paramPagePreset = document.getElementById("paramPagePreset");
    const paramCustomW = document.getElementById("paramCustomW");
    const paramCustomH = document.getElementById("paramCustomH");
    const paramSpacing = document.getElementById("paramSpacing");
    const paramMargin = document.getElementById("paramMargin");
    const paramMaxStk = document.getElementById("paramMaxStk");
    const paramRegMarks = document.getElementById("paramRegMarks");

    const lblOffset = document.getElementById("lblOffset");
    const lblSmooth = document.getElementById("lblSmooth");
    const lblAlpha = document.getElementById("lblAlpha");
    const lblBg = document.getElementById("lblBg");
    const lblScale = document.getElementById("lblScale");
    const lblBleed = document.getElementById("lblBleed");
    const lblSpacing = document.getElementById("lblSpacing");
    const lblMargin = document.getElementById("lblMargin");
    const lblMaxStk = document.getElementById("lblMaxStk");

    const chipCount = document.getElementById("chipCount");
    const chipDims = document.getElementById("chipDims");
    const chipSticker = document.getElementById("chipSticker");
    const zoomVal = document.getElementById("zoomVal");

    const statsPanel = document.getElementById("statsPanel");
    const statCutlines = document.getElementById("statCutlines");
    const statSheet = document.getElementById("statSheet");
    const statSticker = document.getElementById("statSticker");
    const statGrid = document.getElementById("statGrid");

    // ── Tabs ──
    document.querySelectorAll(".tab-btn").forEach(btn => {
        btn.addEventListener("click", () => {
            document.querySelectorAll(".tab-btn").forEach(b => {
                b.classList.remove("active");
                b.setAttribute("aria-selected", "false");
            });
            document.querySelectorAll(".tab-content").forEach(c => c.classList.remove("active"));
            btn.classList.add("active");
            btn.setAttribute("aria-selected", "true");
            document.getElementById(btn.dataset.tab).classList.add("active");
        });
    });

    // ── Custom Dimensions Toggle ──
    paramPagePreset.addEventListener("change", () => {
        const box = document.getElementById("customDimsBox");
        if (box) box.hidden = paramPagePreset.value !== "Custom";
        triggerUpdate();
    });

    // ── Slider Binding ──
    const bindSlider = (input, label, suffix = "", customFmt = null) => {
        if (!input || !label) return;
        input.addEventListener("input", () => {
            label.textContent = customFmt ? customFmt(input.value) : `${input.value}${suffix}`;
            triggerUpdateDebounced();
        });
    };

    bindSlider(paramOffset, lblOffset, " mm");
    bindSlider(paramSmooth, lblSmooth, " mm");
    bindSlider(paramAlphaThresh, lblAlpha, "");
    bindSlider(paramBgThresh, lblBg, "");
    bindSlider(paramScale, lblScale, " %");
    bindSlider(paramBleed, lblBleed, " mm");
    bindSlider(paramSpacing, lblSpacing, " mm");
    bindSlider(paramMargin, lblMargin, " mm");
    bindSlider(paramMaxStk, lblMaxStk, "", v => v == 0 ? "0 (all)" : v);

    [paramJoinStyle, paramDetectionMode, paramFillHoles, paramSheetMode,
     paramRotation, paramFlipH, paramFlipV, paramDpi, paramCustomW, paramCustomH, paramRegMarks].forEach(elem => {
        if (elem) elem.addEventListener("change", triggerUpdate);
    });

    // ── Drag & Drop ──
    dropzone.addEventListener("dragover", e => {
        e.preventDefault();
        dropzone.classList.add("dragover");
    });
    dropzone.addEventListener("dragleave", () => dropzone.classList.remove("dragover"));
    dropzone.addEventListener("drop", e => {
        e.preventDefault();
        dropzone.classList.remove("dragover");
        if (e.dataTransfer.files.length > 0) {
            if (!currentSessionId && !paperSizeConfirmed && paperSizeModal) {
                pendingDroppedFiles = e.dataTransfer.files;
                promptPagePreset.value = paramPagePreset.value;
                promptCustomDims.hidden = promptPagePreset.value !== "Custom";
                paperSizeModal.showModal();
            } else {
                handleFileUpload(e.dataTransfer.files);
            }
        }
    });
    fileInput.addEventListener("change", () => {
        if (fileInput.files.length > 0) handleFileUpload(fileInput.files);
    });
    document.querySelector('label[for="fileInput"]')?.addEventListener("click", e => {
        if (!currentSessionId && !paperSizeConfirmed && paperSizeModal) {
            e.preventDefault();
            pendingDroppedFiles = null;
            promptPagePreset.value = paramPagePreset.value;
            promptCustomDims.hidden = promptPagePreset.value !== "Custom";
            paperSizeModal.showModal();
        }
    });
    document.getElementById("btnSelectFile")?.addEventListener("click", () => {
        if (!currentSessionId && !paperSizeConfirmed && paperSizeModal) {
            pendingDroppedFiles = null;
            promptPagePreset.value = paramPagePreset.value;
            promptCustomDims.hidden = promptPagePreset.value !== "Custom";
            paperSizeModal.showModal();
        } else {
            fileInput.click();
        }
    });

    // ── Dialogs (Native <dialog>) ──
    const bindDialogBackdrop = (dlg) => {
        if (!dlg) return;
        dlg.addEventListener("click", e => {
            if (e.target === dlg) dlg.close();
        });
    };
    bindDialogBackdrop(sampleModal);
    bindDialogBackdrop(licenseModal);
    bindDialogBackdrop(paperSizeModal);

    if (promptPagePreset) {
        promptPagePreset.addEventListener("change", () => {
            promptCustomDims.hidden = promptPagePreset.value !== "Custom";
        });
    }
    if (btnClosePaperModal) btnClosePaperModal.addEventListener("click", () => {
        pendingDroppedFiles = null;
        paperSizeModal.close();
    });
    if (btnConfirmPaperSize) {
        btnConfirmPaperSize.addEventListener("click", () => {
            paramPagePreset.value = promptPagePreset.value;
            const box = document.getElementById("customDimsBox");
            if (box) box.hidden = paramPagePreset.value !== "Custom";
            if (paramPagePreset.value === "Custom") {
                const unitSel = document.getElementById("paramCustomUnit");
                if (unitSel) unitSel.value = "mm";
                paramCustomW.value = promptCustomW.value;
                paramCustomH.value = promptCustomH.value;
            }
            paperSizeConfirmed = true;
            paperSizeModal.close();
            if (pendingDroppedFiles) {
                const files = pendingDroppedFiles;
                pendingDroppedFiles = null;
                handleFileUpload(files);
            } else {
                fileInput.click();
            }
        });
    }

    if (btnSampleLoad) btnSampleLoad.addEventListener("click", () => sampleModal.showModal());
    if (btnCloseModal) btnCloseModal.addEventListener("click", () => sampleModal.close());

    document.querySelectorAll(".sample-card").forEach(card => {
        card.addEventListener("click", () => {
            sampleModal.close();
            loadSample(card.dataset.path);
        });
    });

    const setLicensedUI = (licensed, who) => {
        isProLicensed = !!licensed;
        if (!btnLicense) return;
        if (isProLicensed) {
            btnLicense.textContent = "🔑 Pro";
            btnLicense.classList.add("pro");
            if (licenseStatus) {
                licenseStatus.textContent = `Pro License Active (${who || "PRO"})`;
                licenseStatus.style.color = "#34d399";
            }
        } else {
            btnLicense.textContent = "🔑 Trial";
            btnLicense.classList.remove("pro");
        }
    };

    fetch("/api/license")
        .then(r => r.json())
        .then(d => setLicensedUI(d.licensed, d.licensed_to))
        .catch(() => { });

    if (btnLicense) btnLicense.addEventListener("click", () => licenseModal.showModal());
    if (btnCloseLicense) btnCloseLicense.addEventListener("click", () => licenseModal.close());
    if (btnActivateLicense) {
        btnActivateLicense.addEventListener("click", () => {
            const key = (licenseKeyInput.value || "").trim().toUpperCase();
            fetch("/api/license", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ key })
            })
                .then(r => r.json())
                .then(d => {
                    if (d.licensed) {
                        setLicensedUI(true, d.licensed_to);
                        licenseModal.close();
                        showToast(`Pro License activated for ${d.licensed_to}!`, "success");
                    } else {
                        showToast(d.error || "Invalid license key", "error");
                    }
                })
                .catch(() => showToast("Activation request failed", "error"));
        });
    }

    // ── File Upload & Sample Loading ──
    function handleFileUpload(fileList) {
        const formData = new FormData();
        Array.from(fileList).forEach(f => formData.append("files", f));
        showLoader(true);
        fetch("/api/upload", { method: "POST", body: formData })
            .then(res => res.json())
            .then(data => {
                if (data.error) { showToast(data.error, "error"); showLoader(false); return; }
                initSession(data);
                showToast(`Loaded ${data.pages.length} graphic item(s)`, "success");
            })
            .catch(err => { showToast("Upload failed: " + err, "error"); showLoader(false); });
    }

    function loadSample(samplePath) {
        showLoader(true);
        fetch("/api/load_sample", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ sample_path: samplePath })
        })
            .then(res => res.json())
            .then(data => {
                if (data.error) { showToast(data.error, "error"); showLoader(false); return; }
                initSession(data);
            })
            .catch(err => { showToast("Failed to load sample: " + err, "error"); showLoader(false); });
    }

    function initSession(data) {
        currentSessionId = data.session_id;
        currentPageIndex = 0;
        dropzone.style.display = "none";
        canvasWrapper.hidden = false;

        pageChips.innerHTML = "";
        if (data.pages.length > 1) {
            pageBar.hidden = false;
            data.pages.forEach((p, idx) => {
                const chip = document.createElement("button");
                chip.type = "button";
                chip.className = `chip-page ${idx === 0 ? "active" : ""}`;
                chip.textContent = p.label;
                chip.addEventListener("click", () => {
                    document.querySelectorAll(".chip-page").forEach(c => c.classList.remove("active"));
                    chip.classList.add("active");
                    currentPageIndex = idx;
                    triggerUpdate();
                });
                pageChips.appendChild(chip);
            });
        } else {
            pageBar.hidden = true;
        }
        triggerUpdate();
    }

    // ── Processing ──
    function triggerUpdateDebounced() {
        clearTimeout(debounceTimer);
        debounceTimer = setTimeout(triggerUpdate, 260);
    }

    function triggerUpdate() {
        if (!currentSessionId) return;
        showLoader(true);
        viewport.classList.add("processing");

        const payload = {
            session_id: currentSessionId,
            page_index: currentPageIndex,
            scale_percent: paramScale ? parseFloat(paramScale.value) : 100,
            rotation_deg: paramRotation ? parseInt(paramRotation.value) : 0,
            flip_h: paramFlipH ? paramFlipH.checked : false,
            flip_v: paramFlipV ? paramFlipV.checked : false,
            dpi: paramDpi ? parseInt(paramDpi.value) : 300,
            bleed_mm: paramBleed ? parseFloat(paramBleed.value) : 0.0,
            offset_mm: parseFloat(paramOffset.value),
            smooth_tolerance_mm: parseFloat(paramSmooth.value),
            join_style: paramJoinStyle.value,
            detection_mode: paramDetectionMode.value,
            alpha_threshold: parseInt(paramAlphaThresh.value),
            bg_threshold: parseInt(paramBgThresh.value),
            fill_holes: paramFillHoles.checked,
            min_area_mm2: 5.0,
            sheet_mode: paramSheetMode.checked,
            page_size_name: paramPagePreset.value,
            custom_unit: document.getElementById("paramCustomUnit")?.value || "mm",
            custom_w_mm: parseFloat(paramCustomW.value),
            custom_h_mm: parseFloat(paramCustomH.value),
            spacing_mm: parseFloat(paramSpacing.value),
            margin_mm: parseFloat(paramMargin.value),
            draw_reg_marks: paramRegMarks.checked,
            max_stickers: parseInt(paramMaxStk.value),
        };

        fetch("/api/process", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        })
            .then(res => res.json())
            .then(data => {
                showLoader(false);
                viewport.classList.remove("processing");
                if (data.error) { showToast(data.error, "error"); return; }

                const s = data.stats;
                previewImage.classList.remove("loaded");
                previewImage.src = data.preview_b64;
                previewImage.onload = () => previewImage.classList.add("loaded");

                chipCount.textContent = `⬡ ${s.cutline_count} Cutlines`;
                chipDims.textContent = `📏 ${s.width_mm} × ${s.height_mm} mm`;
                if (s.sticker_size_mm) {
                    chipSticker.textContent = `🏷️ ${s.sticker_size_mm}`;
                    chipSticker.hidden = false;
                }

                updateStatsPanel(s);
                currentScale = 1.0;
                updateZoom();
            })
            .catch(err => {
                showLoader(false);
                viewport.classList.remove("processing");
                showToast("Processing failed: " + err, "error");
            });
    }

    function updateStatsPanel(s) {
        statsPanel.hidden = false;
        statCutlines.textContent = s.cutline_count;
        statSheet.textContent = `${s.width_mm} × ${s.height_mm} mm`;
        statSticker.textContent = s.sticker_size_mm || "—";
        statGrid.textContent = (s.grid && s.grid.cols)
            ? `${s.grid.cols} × ${s.grid.rows} = ${s.grid.count}`
            : "Single image";
    }

    function showLoader(show) {
        loaderOverlay.classList.toggle("active", show);
    }

    // ── Zoom & Pan ──
    document.getElementById("btnZoomIn").addEventListener("click", () => {
        currentScale = Math.min(currentScale * 1.25, 5.0);
        updateZoom();
    });
    document.getElementById("btnZoomOut").addEventListener("click", () => {
        currentScale = Math.max(currentScale / 1.25, 0.2);
        updateZoom();
    });
    document.getElementById("btnZoomReset").addEventListener("click", () => {
        currentScale = 1.0;
        panOffset = { x: 0, y: 0 };
        updateZoom();
    });

    viewportInner.addEventListener("wheel", e => {
        if (!currentSessionId) return;
        e.preventDefault();
        currentScale = Math.max(0.2, Math.min(5.0, currentScale * (e.deltaY < 0 ? 1.1 : 0.9)));
        updateZoom();
    }, { passive: false });

    viewportInner.addEventListener("mousedown", e => {
        if (e.button === 0) {
            isPanning = true;
            panStart = { x: e.clientX - panOffset.x, y: e.clientY - panOffset.y };
        }
    });
    document.addEventListener("mousemove", e => {
        if (!isPanning) return;
        panOffset = { x: e.clientX - panStart.x, y: e.clientY - panStart.y };
        previewImage.style.transform = `scale(${currentScale}) translate(${panOffset.x / currentScale}px, ${panOffset.y / currentScale}px)`;
    });
    document.addEventListener("mouseup", () => { isPanning = false; });

    function updateZoom() {
        panOffset = { x: 0, y: 0 };
        previewImage.style.transform = `scale(${currentScale})`;
        zoomVal.textContent = `${Math.round(currentScale * 100)}%`;
    }

    // ── Keyboard Shortcuts ──
    document.addEventListener("keydown", e => {
        if (e.ctrlKey || e.metaKey) {
            switch (e.key.toLowerCase()) {
                case "o": e.preventDefault(); fileInput.click(); break;
                case "e": e.preventDefault(); if (currentSessionId) triggerDownload("zip"); break;
                case "s": e.preventDefault(); if (currentSessionId) triggerDownload("png_preview"); break;
                case "=": case "+": e.preventDefault(); currentScale = Math.min(currentScale * 1.25, 5.0); updateZoom(); break;
                case "-": e.preventDefault(); currentScale = Math.max(currentScale / 1.25, 0.2); updateZoom(); break;
                case "0": e.preventDefault(); currentScale = 1.0; updateZoom(); break;
            }
        }
    });

    // ── Exports ──
    function triggerDownload(exportType) {
        if (!currentSessionId) { showToast("Please upload a file first!", "warning"); return; }
        if (!isProLicensed && exportType !== "png_preview") {
            showToast("Vector/PDF/ZIP exports require a Pro License (Trial allows Preview PNG)", "warning");
            licenseModal.showModal();
            return;
        }
        window.location.href = `/api/download/${currentSessionId}/${exportType}`;
        showToast(`Downloading ${exportType.replace("_", " ")}…`, "info");
    }

    [["btnExportDXF", "dxf"], ["btnExportSVG", "svg"],
    ["btnExportPdfCombined", "pdf_combined"], ["btnExportPdfCutlines", "pdf_cutlines"],
    ["btnExportPdfArtwork", "pdf_artwork"], ["btnExportPng", "png_preview"],
    ["btnExportZip", "zip"]].forEach(([id, type]) => {
        const el = document.getElementById(id);
        if (el) el.addEventListener("click", () => triggerDownload(type));
    });

    // ── Toasts ──
    function showToast(msg, type = "success", durationMs = 3500) {
        const container = document.getElementById("toastContainer");
        const toast = document.createElement("div");
        toast.className = `toast ${type}`;
        const icon = { success: "✅", error: "❌", warning: "⚠️", info: "ℹ️" }[type] || "ℹ️";
        toast.textContent = `${icon} ${msg}`;
        container.appendChild(toast);
        setTimeout(() => toast.remove(), durationMs);
    }

    // ── Custom Paper Presets ──
    const paramCustomUnit = document.getElementById("paramCustomUnit");
    const lblCustomW = document.getElementById("lblCustomW");
    const lblCustomH = document.getElementById("lblCustomH");

    if (paramCustomUnit) {
        paramCustomUnit.addEventListener("change", () => {
            const unit = paramCustomUnit.value;
            if (lblCustomW) lblCustomW.textContent = `W (${unit})`;
            if (lblCustomH) lblCustomH.textContent = `H (${unit})`;
            triggerUpdate();
        });
    }

    const setCustomSize = (w, h, unit) => {
        paramPagePreset.value = "Custom";
        const box = document.getElementById("customDimsBox");
        if (box) box.hidden = false;
        if (paramCustomUnit) paramCustomUnit.value = unit;
        if (lblCustomW) lblCustomW.textContent = `W (${unit})`;
        if (lblCustomH) lblCustomH.textContent = `H (${unit})`;
        paramCustomW.value = w;
        paramCustomH.value = h;
        triggerUpdate();
    };

    document.getElementById("preset12x18")?.addEventListener("click", () => setCustomSize(12, 18, "in"));
    document.getElementById("preset12x12")?.addEventListener("click", () => setCustomSize(12, 12, "in"));
    document.getElementById("presetA4")?.addEventListener("click", () => setCustomSize(210, 297, "mm"));
    document.getElementById("presetA3")?.addEventListener("click", () => setCustomSize(297, 420, "mm"));

    // ── Enhancer Dialog ──
    const enhancerModal = document.getElementById("enhancerModal");
    const btnOpenEnhancer = document.getElementById("btnOpenEnhancer");
    const btnCloseEnhancerModal = document.getElementById("btnCloseEnhancerModal");
    const btnPreviewEnhance = document.getElementById("btnPreviewEnhance");
    const btnApplyEnhance = document.getElementById("btnApplyEnhance");
    const paramEnhDeblur = document.getElementById("paramEnhDeblur");
    const paramEnhDenoise = document.getElementById("paramEnhDenoise");
    const paramEnhContrast = document.getElementById("paramEnhContrast");
    const paramEnhUpscale = document.getElementById("paramEnhUpscale");
    const paramEnhEdgeSharpen = document.getElementById("paramEnhEdgeSharpen");
    const paramEnhAlphaClean = document.getElementById("paramEnhAlphaClean");
    const imgEnhanceOrig = document.getElementById("imgEnhanceOrig");
    const imgEnhanceResult = document.getElementById("imgEnhanceResult");
    const lblOrigDims = document.getElementById("lblOrigDims");
    const lblEnhancedDims = document.getElementById("lblEnhancedDims");

    bindDialogBackdrop(enhancerModal);

    let enhanceDebounceTimer = null;
    const triggerEnhanceDebounced = () => {
        clearTimeout(enhanceDebounceTimer);
        enhanceDebounceTimer = setTimeout(() => runEnhance(false), 300);
    };

    bindSlider(paramEnhDeblur, document.getElementById("lblEnhDeblur"), "");
    bindSlider(paramEnhDenoise, document.getElementById("lblEnhDenoise"), "");
    bindSlider(paramEnhContrast, document.getElementById("lblEnhContrast"), "");

    [paramEnhDeblur, paramEnhDenoise, paramEnhContrast].forEach(el => {
        if (el) el.addEventListener("input", triggerEnhanceDebounced);
    });
    [paramEnhUpscale, paramEnhEdgeSharpen, paramEnhAlphaClean].forEach(el => {
        if (el) el.addEventListener("change", triggerEnhanceDebounced);
    });

    function runEnhance(apply = false) {
        if (!currentSessionId) { showToast("Please upload or select an image first", "warning"); return; }
        const payload = {
            session_id: currentSessionId,
            page_index: currentPageIndex,
            deblur_amount: parseFloat(paramEnhDeblur.value),
            denoise_amount: parseFloat(paramEnhDenoise.value),
            contrast_boost: parseFloat(paramEnhContrast.value),
            upscale_factor: parseFloat(paramEnhUpscale.value),
            edge_sharpen: paramEnhEdgeSharpen.checked,
            alpha_cleanup: paramEnhAlphaClean.checked,
            apply: apply
        };
        if (btnApplyEnhance) btnApplyEnhance.disabled = true;
        if (btnPreviewEnhance) btnPreviewEnhance.disabled = true;

        fetch("/api/enhance", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        })
            .then(res => res.json())
            .then(data => {
                if (btnApplyEnhance) btnApplyEnhance.disabled = false;
                if (btnPreviewEnhance) btnPreviewEnhance.disabled = false;
                if (data.error) { showToast(data.error, "error"); return; }
                if (imgEnhanceOrig) imgEnhanceOrig.src = data.b64_orig;
                if (imgEnhanceResult) imgEnhanceResult.src = data.b64_enhanced;
                if (lblOrigDims) lblOrigDims.textContent = `${data.orig_width} × ${data.orig_height} px`;
                if (lblEnhancedDims) lblEnhancedDims.textContent = `✨ ${data.enhanced_width} × ${data.enhanced_height} px`;
                if (apply) {
                    enhancerModal.close();
                    showToast("Enhanced image applied to sheet!", "success");
                    triggerUpdate();
                }
            })
            .catch(err => {
                if (btnApplyEnhance) btnApplyEnhance.disabled = false;
                if (btnPreviewEnhance) btnPreviewEnhance.disabled = false;
                showToast("Enhancement failed: " + err, "error");
            });
    }

    if (btnRemoveBg) {
        btnRemoveBg.addEventListener("click", () => {
            if (!isProLicensed) {
                showToast("Background Remover is a Pro feature", "warning");
                licenseModal.showModal();
                return;
            }
            if (!currentSessionId) { showToast("Please upload an image or load a sample first", "warning"); return; }
            showLoader(true);
            fetch("/api/remove_bg", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ session_id: currentSessionId, page_index: currentPageIndex, tolerance: 32 })
            })
                .then(r => r.json())
                .then(d => {
                    showLoader(false);
                    if (d.error) { showToast(d.error, "error"); return; }
                    showToast("Background removed!", "success");
                    triggerUpdate();
                })
                .catch(err => { showLoader(false); showToast("BG removal failed: " + err, "error"); });
        });
    }

    if (btnOpenEnhancer) {
        btnOpenEnhancer.addEventListener("click", () => {
            if (!isProLicensed) {
                showToast("Image Enhancer is a Pro feature", "warning");
                licenseModal.showModal();
                return;
            }
            if (!currentSessionId) { showToast("Please upload an image or load a sample first", "warning"); return; }
            enhancerModal.showModal();
            runEnhance(false);
        });
    }
    if (btnCloseEnhancerModal) btnCloseEnhancerModal.addEventListener("click", () => enhancerModal.close());
    if (btnPreviewEnhance) btnPreviewEnhance.addEventListener("click", () => runEnhance(false));
    if (btnApplyEnhance) btnApplyEnhance.addEventListener("click", () => runEnhance(true));
});
