(() => {
  // Theme Switcher (Print Studio Light <-> Graphite Dark)
  const root = document.documentElement;
  const themeBtn = document.getElementById("theme-toggle");
  const themeLabel = document.getElementById("theme-label");

  function applyTheme(mode) {
    root.setAttribute("data-theme", mode);
    if (themeLabel) {
      themeLabel.textContent = mode === "dark" ? "Light Mode" : "Dark Mode";
    }
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute("content", mode === "dark" ? "#0c0e12" : "#f7f6f2");
    }
    try {
      localStorage.setItem("ssp_theme", mode);
    } catch {}
  }

  try {
    const saved = localStorage.getItem("ssp_theme");
    if (saved === "dark" || saved === "light") applyTheme(saved);
  } catch {}

  if (themeBtn) {
    themeBtn.addEventListener("click", () => {
      const next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
      applyTheme(next);
    });
  }

  // Hero Vinyl Finish Toggle
  const heroBoard = document.getElementById("hero-mat-board");
  const heroTabs = document.querySelectorAll("[data-hero-finish]");
  heroTabs.forEach((tab) => {
    tab.addEventListener("click", () => {
      const f = tab.dataset.heroFinish;
      heroTabs.forEach((t) => t.classList.toggle("is-active", t === tab));
      if (heroBoard) heroBoard.dataset.finish = f;
    });
  });

  // Samples Gallery Filter & Finish
  const filterButtons = document.querySelectorAll("[data-filter]");
  const finishButtons = document.querySelectorAll("[data-finish-btn]");
  const gallery = document.getElementById("samples-grid");
  const sampleTiles = Array.from(document.querySelectorAll(".sample-tile"));

  function visibleTiles() {
    return sampleTiles.filter((tile) => !tile.hidden);
  }

  filterButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = btn.dataset.filter;
      filterButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      sampleTiles.forEach((tile) => {
        tile.hidden = !(target === "all" || tile.dataset.category === target);
      });
    });
  });

  finishButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const finish = btn.dataset.finishBtn;
      finishButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      if (gallery) gallery.dataset.finish = finish;
    });
  });

  // Accessible Lightbox Dialog
  const lightbox = document.getElementById("sample-lightbox");
  const lbImg = document.getElementById("lb-img");
  const lbTitle = document.getElementById("lb-title");
  const lbSpec = document.getElementById("lb-spec");
  const lbDesc = document.getElementById("lb-desc");
  const lbStage = document.getElementById("lb-stage");
  const lbDownload = document.getElementById("lb-download");
  const lbPrev = document.getElementById("lb-prev");
  const lbNext = document.getElementById("lb-next");
  const lbClose = document.getElementById("lb-close");
  let activeIndex = 0;

  function openSample(index) {
    const tiles = visibleTiles();
    if (!tiles.length || !lightbox) return;
    activeIndex = (index + tiles.length) % tiles.length;
    const tile = tiles[activeIndex];
    const trigger = tile.querySelector("[data-lightbox]");
    if (!trigger) return;

    const src = trigger.dataset.full || trigger.querySelector("img").src;
    const title = trigger.dataset.title || "";
    const spec = trigger.dataset.spec || "";
    const desc = trigger.dataset.desc || "";
    const checker = trigger.dataset.checker === "true";

    lbImg.src = src;
    lbImg.alt = title;
    lbTitle.textContent = title;
    lbSpec.textContent = spec;
    lbDesc.textContent = desc;
    lbStage.classList.toggle("is-checker", checker);
    lbDownload.href = src;
    lbDownload.setAttribute("download", src.split("/").pop().split("?")[0]);

    if (!lightbox.open) lightbox.showModal();
  }

  document.querySelectorAll("[data-lightbox]").forEach((trigger) => {
    trigger.addEventListener("click", () => {
      const tile = trigger.closest(".sample-tile");
      const tiles = visibleTiles();
      const idx = tile ? tiles.indexOf(tile) : 0;
      openSample(Math.max(0, idx));
    });
  });

  if (lbPrev) lbPrev.addEventListener("click", () => openSample(activeIndex - 1));
  if (lbNext) lbNext.addEventListener("click", () => openSample(activeIndex + 1));
  if (lbClose) lbClose.addEventListener("click", () => lightbox.close());
  if (lightbox) {
    lightbox.addEventListener("click", (e) => {
      if (e.target === lightbox) lightbox.close();
    });
  }
  document.addEventListener("keydown", (e) => {
    if (!lightbox || !lightbox.open) return;
    if (e.key === "ArrowLeft") openSample(activeIndex - 1);
    if (e.key === "ArrowRight") openSample(activeIndex + 1);
  });

  // Expand / Collapse All Bento Details
  const toggleAllBtn = document.getElementById("toggle-all-features");
  const bentoDetails = Array.from(document.querySelectorAll("#studio-bento .bento-details"));
  if (toggleAllBtn && bentoDetails.length) {
    toggleAllBtn.addEventListener("click", () => {
      const anyClosed = bentoDetails.some((d) => !d.open);
      bentoDetails.forEach((d) => { d.open = anyClosed; });
      toggleAllBtn.textContent = anyClosed ? "Collapse All Details" : "Expand All Details";
    });
  }

  // Interactive Yield & Profit Estimator
  const selSheet = document.getElementById("calc-sheet");
  const rngSticker = document.getElementById("calc-sticker-mm");
  const rngGap = document.getElementById("calc-gap-mm");
  const inpCost = document.getElementById("calc-cost");
  const inpPrice = document.getElementById("calc-price");
  const lblStickerVal = document.getElementById("calc-sticker-val");
  const lblGapVal = document.getElementById("calc-gap-val");
  const outCount = document.getElementById("out-count");
  const outGrid = document.getElementById("out-grid");
  const outRev = document.getElementById("out-rev");
  const outProfit = document.getElementById("out-profit");
  const sheetMock = document.getElementById("calc-sheet-mock");

  function updateEstimator() {
    if (!selSheet || !rngSticker || !rngGap) return;
    const [sheetW, sheetH] = selSheet.value.split("x").map(Number);
    const sMm = Number(rngSticker.value);
    const gMm = Number(rngGap.value);
    const cost = Math.max(0, Number(inpCost.value) || 0);
    const price = Math.max(0, Number(inpPrice.value) || 0);

    lblStickerVal.textContent = `${sMm} mm`;
    lblGapVal.textContent = `${gMm} mm`;

    const safeBorderMm = 12;
    const availW = Math.max(sMm, sheetW - safeBorderMm * 2);
    const availH = Math.max(sMm, sheetH - safeBorderMm * 2);

    const cols = Math.max(1, Math.floor((availW + gMm) / (sMm + gMm)));
    const rows = Math.max(1, Math.floor((availH + gMm) / (sMm + gMm)));
    const total = cols * rows;
    const revenue = total * price;
    const profit = revenue - cost;

    outCount.textContent = String(total);
    outGrid.innerHTML = `${cols} &times; ${rows}`;
    outRev.textContent = `$${revenue.toFixed(2)}`;
    outProfit.textContent = `${profit < 0 ? "-" : ""}$${Math.abs(profit).toFixed(2)}`;

    if (sheetMock) {
      sheetMock.style.aspectRatio = `${sheetW} / ${sheetH}`;
      const drawCols = Math.min(cols, 10);
      const drawRows = Math.min(rows, 14);
      const cellPx = Math.max(10, Math.min(26, Math.floor(170 / Math.max(drawCols, drawRows))));
      sheetMock.style.gridTemplateColumns = `repeat(${drawCols}, ${cellPx}px)`;
      sheetMock.innerHTML = "";
      const frag = document.createDocumentFragment();
      for (let i = 0; i < drawCols * drawRows; i++) {
        const d = document.createElement("div");
        d.className = "calc-cell";
        d.style.width = `${cellPx}px`;
        d.style.height = `${cellPx}px`;
        frag.appendChild(d);
      }
      sheetMock.appendChild(frag);
    }
  }

  [selSheet, rngSticker, rngGap, inpCost, inpPrice].forEach((el) => {
    if (el) el.addEventListener("input", updateEstimator);
  });
  updateEstimator();

  // Live RGB -> DeviceCMYK & CutContour Pre-Press Demo
  const cmykColorInput = document.getElementById("cmyk-color-input");
  const cmykHexInput = document.getElementById("cmyk-hex-input");
  const cmykPresets = Array.from(document.querySelectorAll("[data-cmyk-preset]"));
  const cmykRgbChip = document.getElementById("cmyk-rgb-chip");
  const cmykProofChip = document.getElementById("cmyk-proof-chip");
  const cmykRgbReadout = document.getElementById("cmyk-rgb-readout");
  const cmykTacReadout = document.getElementById("cmyk-tac-readout");
  const cmykValC = document.getElementById("cmyk-val-c");
  const cmykValM = document.getElementById("cmyk-val-m");
  const cmykValY = document.getElementById("cmyk-val-y");
  const cmykValK = document.getElementById("cmyk-val-k");
  const cmykBarC = document.getElementById("cmyk-bar-c");
  const cmykBarM = document.getElementById("cmyk-bar-m");
  const cmykBarY = document.getElementById("cmyk-bar-y");
  const cmykBarK = document.getElementById("cmyk-bar-k");
  const cmykGamutNote = document.getElementById("cmyk-gamut-note");
  const cmykPdfOps = document.getElementById("cmyk-pdf-ops");
  const cmykCanvas = document.getElementById("cmyk-canvas");
  const cmykModeBtns = Array.from(document.querySelectorAll("[data-cmyk-mode]"));
  const cmykBgToggle = document.getElementById("cmyk-bg-toggle");
  const cmykBgTol = document.getElementById("cmyk-bg-tol");
  const cmykBgTolVal = document.getElementById("cmyk-bg-tol-val");
  const cmykCutToggle = document.getElementById("cmyk-cut-toggle");
  const cmykVinylToggle = document.getElementById("cmyk-vinyl-toggle");
  const cmykFileUpload = document.getElementById("cmyk-file-upload");
  const cmykResetBtn = document.getElementById("cmyk-reset-sample");
  const cmykSolidSampleBtn = document.getElementById("cmyk-sample-solid");
  const cmykCanvasStatus = document.getElementById("cmyk-canvas-status");

  function rgbToCmyk(r, g, b) {
    const max = Math.max(r, g, b);
    if (max <= 0) return [0, 0, 0, 255];
    const k = 255 - max;
    const c = Math.max(0, Math.min(255, Math.round(((max - r) * 255) / max)));
    const m = Math.max(0, Math.min(255, Math.round(((max - g) * 255) / max)));
    const y = Math.max(0, Math.min(255, Math.round(((max - b) * 255) / max)));
    return [c, m, y, k];
  }

  function cmykToProofRgb(c, m, y, k, simulateVinyl) {
    const kFactor = 255 - k;
    let r = Math.round(((255 - c) * kFactor) / 255);
    let g = Math.round(((255 - m) * kFactor) / 255);
    let b = Math.round(((255 - y) * kFactor) / 255);
    if (simulateVinyl) {
      const lum = 0.299 * r + 0.587 * g + 0.114 * b;
      const chroma = Math.max(r, g, b) - Math.min(r, g, b);
      if (chroma > 110) {
        const pull = Math.min(0.24, ((chroma - 110) / 145) * 0.24);
        r = Math.round(r + (lum - r) * pull);
        g = Math.round(g + (lum - g) * pull);
        b = Math.round(b + (lum - b) * pull);
      }
      r = Math.max(12, Math.min(252, r));
      g = Math.max(12, Math.min(252, g));
      b = Math.max(13, Math.min(250, b));
    }
    return [r, g, b];
  }

  function parseHexColor(hex) {
    const clean = String(hex || "").trim().replace(/^#/, "");
    if (!/^[0-9a-fA-F]{6}$/.test(clean)) return null;
    return [
      parseInt(clean.slice(0, 2), 16),
      parseInt(clean.slice(2, 4), 16),
      parseInt(clean.slice(4, 6), 16)
    ];
  }

  function toHex(r, g, b) {
    return "#" + [r, g, b].map((v) => v.toString(16).padStart(2, "0").toUpperCase()).join("");
  }

  function updateCmykInspector(r, g, b, syncInputs) {
    const hex = toHex(r, g, b);
    const [c, m, y, k] = rgbToCmyk(r, g, b);
    const simulateVinyl = Boolean(cmykVinylToggle && cmykVinylToggle.checked);
    const [pr, pg, pb] = cmykToProofRgb(c, m, y, k, simulateVinyl);

    const pct = (v) => ((v * 100) / 255).toFixed(1);
    const dec = (v) => (v / 255).toFixed(3);
    const tac = (((c + m + y + k) * 100) / 255).toFixed(1);

    if (syncInputs) {
      if (cmykColorInput) cmykColorInput.value = hex.toLowerCase();
      if (cmykHexInput) cmykHexInput.value = hex;
    }
    cmykPresets.forEach((btn) => {
      btn.classList.toggle("is-active", (btn.dataset.cmykPreset || "").toUpperCase() === hex);
    });

    if (cmykRgbChip) cmykRgbChip.style.backgroundColor = `rgb(${r}, ${g}, ${b})`;
    if (cmykProofChip) cmykProofChip.style.backgroundColor = `rgb(${pr}, ${pg}, ${pb})`;
    if (cmykRgbReadout) cmykRgbReadout.textContent = `rgb(${r}, ${g}, ${b})`;
    if (cmykTacReadout) cmykTacReadout.textContent = `TAC ${tac}%`;

    if (cmykValC) cmykValC.textContent = `${pct(c)}% (${c}/255)`;
    if (cmykValM) cmykValM.textContent = `${pct(m)}% (${m}/255)`;
    if (cmykValY) cmykValY.textContent = `${pct(y)}% (${y}/255)`;
    if (cmykValK) cmykValK.textContent = `${pct(k)}% (${k}/255)`;

    if (cmykBarC) cmykBarC.style.width = `${pct(c)}%`;
    if (cmykBarM) cmykBarM.style.width = `${pct(m)}%`;
    if (cmykBarY) cmykBarY.style.width = `${pct(y)}%`;
    if (cmykBarK) cmykBarK.style.width = `${pct(k)}%`;

    const chroma = Math.max(r, g, b) - Math.min(r, g, b);
    const isNeon = chroma > 180 && (g > 210 || (r > 230 && b > 190));
    if (cmykGamutNote) {
      cmykGamutNote.classList.toggle("is-warning", isNeon);
      if (r === 0 && g === 0 && b === 0) {
        cmykGamutNote.innerHTML = "Pure black isolates cleanly to <strong>0% C / 0% M / 0% Y / 100% K</strong> — zero 4-color bleed on barcodes and fine text.";
      } else if (r === 255 && g === 255 && b === 255) {
        cmykGamutNote.innerHTML = "Pure white drops cleanly to <strong>0% C / 0% M / 0% Y / 0% K</strong> (unprinted white vinyl substrate).";
      } else if (isNeon) {
        cmykGamutNote.innerHTML = "<strong>Out-of-gamut neon RGB:</strong> Glowing LED neon looks brighter than physical CMYK ink on vinyl. Toggle <em>Vinyl Gamut</em> to preview coated press softness while <code>DeviceCMYK</code> keeps exact chromatic hue ratios.";
      } else {
        cmykGamutNote.innerHTML = "Exact ratio preserved by <code>StickerEngine.rgbToCmyk</code>. Click any pixel on the artwork preview right &rarr; to sample real ink plates.";
      }
    }

    if (cmykPdfOps) {
      cmykPdfOps.textContent =
        `/ColorSpace /DeviceCMYK\n` +
        `/CSCut [/Separation /CutContour /DeviceCMYK ...]\n` +
        `${dec(c)} ${dec(m)} ${dec(y)} ${dec(k)} k  % Active fill separation (${hex})\n` +
        `/CSCut CS 1 SCN            % Vector CutContour magenta (0 1 0 0 K)`;
    }
  }

  let cmykRawData = null;
  let cmykSourceData = null;
  let cmykSourceW = 420;
  let cmykSourceH = 420;
  let activeCmykMode = "cmyk";
  let sourceLabel = "enhanced-artwork.webp";
  let lastBgInfo = { state: "transparent", removedPct: 0 };

  function estimateBorderBackground(raw, w, h) {
    const rs = [], gs = [], bs = [];
    const pushPx = (idx) => {
      const i = idx * 4;
      if (raw[i + 3] > 20) {
        rs.push(raw[i]);
        gs.push(raw[i + 1]);
        bs.push(raw[i + 2]);
      }
    };
    const stepX = Math.max(1, Math.floor(w / 16));
    const stepY = Math.max(1, Math.floor(h / 16));
    // Sample top edge & upper 75% left/right edges so bottom foreground crops (suits/torsos) do not skew backdrop color
    for (let x = 0; x < w; x += stepX) pushPx(x);
    pushPx(w - 1);
    const maxSideY = Math.max(1, Math.floor(h * 0.75));
    for (let y = stepY; y < maxSideY; y += stepY) {
      pushPx(y * w);
      pushPx(y * w + (w - 1));
    }
    if (rs.length === 0) return [255, 255, 255];
    rs.sort((a, b) => a - b);
    gs.sort((a, b) => a - b);
    bs.sort((a, b) => a - b);
    const mid = rs.length >> 1;
    return [rs[mid], gs[mid], bs[mid]];
  }

  function isBgMatch(r, g, b, bgR, bgG, bgB, tolSq) {
    const dr = r - bgR;
    const dg = g - bgG;
    const db = b - bgB;
    const meanD = (dr + dg + db) / 3;
    const cdR = dr - meanD;
    const cdG = dg - meanD;
    const cdB = db - meanD;
    const chromaSq = cdR * cdR + cdG * cdG + cdB * cdB;
    // Weight chromaticity shift strongly so warm skin highlights / collars never bleed into neutral white/gray studio backdrops
    return (dr * dr + dg * dg + db * db + chromaSq * 6.0) <= tolSq;
  }

  // Edge-connected flood-fill BG remover with chroma protection (only runs when image has no BG removed yet)
  function processSourceWithBgRemover() {
    if (!cmykRawData) return;
    const w = cmykSourceW;
    const h = cmykSourceH;
    const raw = cmykRawData.data;
    const totalPx = w * h;

    let transparentPx = 0;
    for (let i = 3; i < raw.length; i += 4) {
      if (raw[i] <= 24) transparentPx++;
    }

    const alreadyTransparent = transparentPx > totalPx * 0.05;
    const bgEnabled = Boolean(cmykBgToggle && cmykBgToggle.checked);
    const tol = cmykBgTol ? Math.max(6, Math.min(70, Number(cmykBgTol.value) || 22)) : 22;
    if (cmykBgTolVal) cmykBgTolVal.textContent = String(tol);

    const tolPill = cmykBgTol && cmykBgTol.closest ? cmykBgTol.closest(".tol-pill") : null;
    if (tolPill) tolPill.classList.toggle("is-idle", alreadyTransparent || !bgEnabled);

    const copy = new Uint8ClampedArray(raw);
    if (alreadyTransparent) {
      cmykSourceData = { data: copy, width: w, height: h };
      lastBgInfo = { state: "already-cut", removedPct: 0 };
      return;
    }

    if (!bgEnabled) {
      cmykSourceData = { data: copy, width: w, height: h };
      lastBgInfo = { state: "opaque-off", removedPct: 0 };
      return;
    }

    const [bgR, bgG, bgB] = estimateBorderBackground(raw, w, h);

    const visited = new Uint8Array(totalPx);
    const isBg = new Uint8Array(totalPx);
    const queue = new Int32Array(totalPx);
    let head = 0, tail = 0;
    const tolSq = tol * tol * 3;

    for (let x = 0; x < w; x++) {
      queue[tail++] = x;
      visited[x] = 1;
      if (h > 1) {
        const bIdx = (h - 1) * w + x;
        queue[tail++] = bIdx;
        visited[bIdx] = 1;
      }
    }
    for (let y = 1; y < h - 1; y++) {
      const lIdx = y * w;
      queue[tail++] = lIdx;
      visited[lIdx] = 1;
      if (w > 1) {
        const rIdx = y * w + (w - 1);
        queue[tail++] = rIdx;
        visited[rIdx] = 1;
      }
    }

    let removedCount = 0;
    while (head < tail) {
      const p = queue[head++];
      const i = p * 4;
      const a = raw[i + 3];
      if (a < 20 || isBgMatch(raw[i], raw[i + 1], raw[i + 2], bgR, bgG, bgB, tolSq)) {
        isBg[p] = 1;
        removedCount++;
        const x = p % w;
        const y = (p - x) / w;
        if (x > 0 && !visited[p - 1]) { visited[p - 1] = 1; queue[tail++] = p - 1; }
        if (x + 1 < w && !visited[p + 1]) { visited[p + 1] = 1; queue[tail++] = p + 1; }
        if (y > 0 && !visited[p - w]) { visited[p - w] = 1; queue[tail++] = p - w; }
        if (y + 1 < h && !visited[p + w]) { visited[p + w] = 1; queue[tail++] = p + w; }
      }
    }

    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const p = y * w + x;
        const i = p * 4;
        if (isBg[p]) {
          copy[i] = 0;
          copy[i + 1] = 0;
          copy[i + 2] = 0;
          copy[i + 3] = 0;
        } else {
          let bgNeighbors = 0;
          if (x > 0 && isBg[p - 1]) bgNeighbors++;
          if (x + 1 < w && isBg[p + 1]) bgNeighbors++;
          if (y > 0 && isBg[p - w]) bgNeighbors++;
          if (y + 1 < h && isBg[p + w]) bgNeighbors++;
          if (bgNeighbors > 0) {
            copy[i + 3] = Math.max(0, Math.round(copy[i + 3] * (1.0 - bgNeighbors * 0.2)));
          }
        }
      }
    }

    cmykSourceData = { data: copy, width: w, height: h };
    lastBgInfo = { state: "removed", removedPct: Math.round((removedCount * 100) / totalPx) };
  }

  function updateCanvasStatusMessage() {
    if (!cmykCanvasStatus) return;
    if (lastBgInfo.state === "removed") {
      cmykCanvasStatus.textContent = `BG removed (${lastBgInfo.removedPct}% backdrop cleared) + CutContour traced \u2022 ${sourceLabel}`;
    } else if (lastBgInfo.state === "opaque-off") {
      cmykCanvasStatus.textContent = `No transparency yet (solid backdrop) — toggle Remove BG to cut out & trace /CutContour \u2022 ${sourceLabel}`;
    } else {
      cmykCanvasStatus.textContent = `Already transparent cutout (original alpha preserved) \u2022 Click pixels to sample C/M/Y/K \u2022 ${sourceLabel}`;
    }
  }

  function dilateMask(src, w, h, radius) {
    const tmp = new Uint8Array(w * h);
    const out = new Uint8Array(w * h);
    for (let y = 0; y < h; y++) {
      const row = y * w;
      for (let x = 0; x < w; x++) {
        if (src[row + x]) {
          const x0 = Math.max(0, x - radius);
          const x1 = Math.min(w - 1, x + radius);
          for (let xi = x0; xi <= x1; xi++) tmp[row + xi] = 1;
        }
      }
    }
    for (let x = 0; x < w; x++) {
      for (let y = 0; y < h; y++) {
        if (tmp[y * w + x]) {
          const y0 = Math.max(0, y - radius);
          const y1 = Math.min(h - 1, y + radius);
          for (let yi = y0; yi <= y1; yi++) out[yi * w + x] = 1;
        }
      }
    }
    return out;
  }

  function renderCmykCanvas() {
    if (!cmykCanvas || !cmykSourceData) return;
    const ctx = cmykCanvas.getContext("2d");
    const w = cmykSourceW;
    const h = cmykSourceH;
    cmykCanvas.width = w;
    cmykCanvas.height = h;

    const src = cmykSourceData.data;
    const outImg = ctx.createImageData(w, h);
    const dst = outImg.data;
    const showCut = Boolean(cmykCutToggle && cmykCutToggle.checked);
    const simulateVinyl = Boolean(cmykVinylToggle && cmykVinylToggle.checked);

    let transparentCount = 0;
    const opaque = new Uint8Array(w * h);

    for (let i = 0, p = 0; i < src.length; i += 4, p++) {
      const r = src[i];
      const g = src[i + 1];
      const b = src[i + 2];
      const a = src[i + 3];
      if (a <= 24) {
        transparentCount++;
      } else {
        opaque[p] = 1;
      }

      if (a === 0) {
        dst[i] = 0;
        dst[i + 1] = 0;
        dst[i + 2] = 0;
        dst[i + 3] = 0;
        continue;
      }

      if (activeCmykMode === "rgb") {
        dst[i] = r;
        dst[i + 1] = g;
        dst[i + 2] = b;
        dst[i + 3] = a;
      } else {
        const [c, m, y, k] = rgbToCmyk(r, g, b);
        if (activeCmykMode === "plate-c") {
          dst[i] = 255 - c;
          dst[i + 1] = 255;
          dst[i + 2] = 255;
        } else if (activeCmykMode === "plate-m") {
          dst[i] = 255;
          dst[i + 1] = 255 - m;
          dst[i + 2] = 255;
        } else if (activeCmykMode === "plate-y") {
          dst[i] = 255;
          dst[i + 1] = 255;
          dst[i + 2] = 255 - y;
        } else if (activeCmykMode === "plate-k") {
          const kv = 255 - k;
          dst[i] = kv;
          dst[i + 1] = kv;
          dst[i + 2] = kv;
        } else {
          const [pr, pg, pb] = cmykToProofRgb(c, m, y, k, simulateVinyl);
          dst[i] = pr;
          dst[i + 1] = pg;
          dst[i + 2] = pb;
        }
        dst[i + 3] = a;
      }
    }

    const hasTransparentBg = transparentCount > w * h * 0.02;
    if (showCut && hasTransparentBg) {
      // Trace CutContour only around the exterior silhouette (so enclosed holes inside faces/artwork never draw inner magenta loops)
      const isExterior = new Uint8Array(w * h);
      const q = new Int32Array(w * h);
      let qh = 0, qt = 0;
      const pushExt = (p) => {
        if (!opaque[p] && !isExterior[p]) {
          isExterior[p] = 1;
          q[qt++] = p;
        }
      };
      for (let x = 0; x < w; x++) {
        pushExt(x);
        if (h > 1) pushExt((h - 1) * w + x);
      }
      for (let y = 1; y < h - 1; y++) {
        pushExt(y * w);
        if (w > 1) pushExt(y * w + (w - 1));
      }
      while (qh < qt) {
        const p = q[qh++];
        const x = p % w;
        const y = (p - x) / w;
        if (x > 0) pushExt(p - 1);
        if (x + 1 < w) pushExt(p + 1);
        if (y > 0) pushExt(p - w);
        if (y + 1 < h) pushExt(p + w);
      }

      const filledSubject = new Uint8Array(w * h);
      for (let p = 0; p < filledSubject.length; p++) {
        filledSubject[p] = isExterior[p] ? 0 : 1;
      }

      const inner = dilateMask(filledSubject, w, h, 3);
      const outer = dilateMask(filledSubject, w, h, 5);
      for (let p = 0; p < outer.length; p++) {
        if (!filledSubject[p]) {
          const i = p * 4;
          if (outer[p] && !inner[p]) {
            dst[i] = 236;
            dst[i + 1] = 0;
            dst[i + 2] = 140;
            dst[i + 3] = 255;
          } else if (inner[p] && dst[i + 3] < 40) {
            dst[i] = 255;
            dst[i + 1] = 255;
            dst[i + 2] = 255;
            dst[i + 3] = 245;
          }
        }
      }
    }

    ctx.putImageData(outImg, 0, 0);

    if (showCut && !hasTransparentBg) {
      ctx.save();
      ctx.strokeStyle = "#ec008c";
      ctx.lineWidth = 2.5;
      ctx.strokeRect(10, 10, w - 20, h - 20);
      ctx.restore();
    }
  }

  function loadImageIntoCmykCanvas(imgEl, label) {
    if (!cmykCanvas) return;
    const maxDim = 420;
    const scale = Math.min(1, maxDim / Math.max(imgEl.naturalWidth || 420, imgEl.naturalHeight || 420));
    const w = Math.max(60, Math.round((imgEl.naturalWidth || 420) * scale));
    const h = Math.max(60, Math.round((imgEl.naturalHeight || 420) * scale));

    const off = document.createElement("canvas");
    off.width = w;
    off.height = h;
    const octx = off.getContext("2d");
    octx.drawImage(imgEl, 0, 0, w, h);

    try {
      cmykRawData = octx.getImageData(0, 0, w, h);
      cmykSourceW = w;
      cmykSourceH = h;
      sourceLabel = label;
      processSourceWithBgRemover();
      renderCmykCanvas();
      updateCanvasStatusMessage();
    } catch {
      drawProceduralFallbackSticker();
    }
  }

  function drawProceduralFallbackSticker() {
    if (!cmykCanvas) return;
    const off = document.createElement("canvas");
    off.width = 420;
    off.height = 420;
    const octx = off.getContext("2d");
    octx.clearRect(0, 0, 420, 420);
    octx.beginPath();
    octx.arc(210, 210, 155, 0, Math.PI * 2);
    const grad = octx.createLinearGradient(70, 70, 350, 350);
    grad.addColorStop(0, "#1d4ed8");
    grad.addColorStop(0.55, "#db1b88");
    grad.addColorStop(1, "#eab308");
    octx.fillStyle = grad;
    octx.fill();
    octx.fillStyle = "#ffffff";
    octx.font = "800 38px Segoe UI, sans-serif";
    octx.textAlign = "center";
    octx.fillText("CMYK", 210, 204);
    octx.font = "700 22px Segoe UI, sans-serif";
    octx.fillText("STUDIO v2.7", 210, 240);
    cmykRawData = octx.getImageData(0, 0, 420, 420);
    cmykSourceW = 420;
    cmykSourceH = 420;
    sourceLabel = "Built-in CMYK Vector Proof";
    processSourceWithBgRemover();
    renderCmykCanvas();
    updateCanvasStatusMessage();
  }

  function drawSolidBgDemoPhoto() {
    if (!cmykCanvas) return;
    const off = document.createElement("canvas");
    off.width = 420;
    off.height = 420;
    const octx = off.getContext("2d");
    // Opaque studio backdrop (#dce7f5) to demonstrate border-connected BG removal
    octx.fillStyle = "#dce7f5";
    octx.fillRect(0, 0, 420, 420);

    // Bold die-cut rocket/crest badge with pure black keyline + interior pure white crest
    octx.beginPath();
    octx.arc(210, 210, 134, 0, Math.PI * 2);
    const grad = octx.createLinearGradient(85, 85, 335, 335);
    grad.addColorStop(0, "#1d4ed8");
    grad.addColorStop(0.55, "#db1b88");
    grad.addColorStop(1, "#e11d48");
    octx.fillStyle = grad;
    octx.fill();
    octx.lineWidth = 10;
    octx.strokeStyle = "#000000";
    octx.stroke();

    // Pure white inner highlight & star silhouette (preserved by flood-fill BG remover)
    octx.beginPath();
    octx.arc(210, 210, 62, 0, Math.PI * 2);
    octx.fillStyle = "#ffffff";
    octx.fill();

    octx.fillStyle = "#000000";
    octx.font = "800 30px Segoe UI, sans-serif";
    octx.textAlign = "center";
    octx.fillText("INK", 210, 206);
    octx.fillStyle = "#db1b88";
    octx.font = "800 18px Segoe UI, sans-serif";
    octx.fillText("CUT DEMO", 210, 232);

    cmykRawData = octx.getImageData(0, 0, 420, 420);
    cmykSourceW = 420;
    cmykSourceH = 420;
    sourceLabel = "Solid-BG Demo Photo";
    processSourceWithBgRemover();
    renderCmykCanvas();
    updateCanvasStatusMessage();
  }

  function loadDefaultSample() {
    const img = new Image();
    img.onload = () => loadImageIntoCmykCanvas(img, "enhanced-artwork.webp");
    img.onerror = drawProceduralFallbackSticker;
    img.src = "./samples/enhanced-artwork.webp";
  }

  if (cmykColorInput) {
    cmykColorInput.addEventListener("input", () => {
      const rgb = parseHexColor(cmykColorInput.value);
      if (rgb) updateCmykInspector(rgb[0], rgb[1], rgb[2], true);
    });
  }

  if (cmykHexInput) {
    cmykHexInput.addEventListener("input", () => {
      const rgb = parseHexColor(cmykHexInput.value);
      if (rgb) updateCmykInspector(rgb[0], rgb[1], rgb[2], true);
    });
  }

  cmykPresets.forEach((btn) => {
    btn.addEventListener("click", () => {
      const rgb = parseHexColor(btn.dataset.cmykPreset);
      if (rgb) updateCmykInspector(rgb[0], rgb[1], rgb[2], true);
    });
  });

  cmykModeBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      activeCmykMode = btn.dataset.cmykMode || "cmyk";
      cmykModeBtns.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      renderCmykCanvas();
    });
  });

  if (cmykBgToggle) {
    cmykBgToggle.addEventListener("change", () => {
      processSourceWithBgRemover();
      renderCmykCanvas();
      updateCanvasStatusMessage();
    });
  }

  if (cmykBgTol) {
    cmykBgTol.addEventListener("input", () => {
      processSourceWithBgRemover();
      renderCmykCanvas();
      updateCanvasStatusMessage();
    });
  }

  if (cmykCutToggle) cmykCutToggle.addEventListener("change", renderCmykCanvas);
  if (cmykVinylToggle) {
    cmykVinylToggle.addEventListener("change", () => {
      renderCmykCanvas();
      const rgb = parseHexColor(cmykHexInput ? cmykHexInput.value : "#DB1B88");
      if (rgb) updateCmykInspector(rgb[0], rgb[1], rgb[2], false);
    });
  }

  if (cmykFileUpload) {
    cmykFileUpload.addEventListener("change", () => {
      const file = cmykFileUpload.files && cmykFileUpload.files[0];
      if (!file) return;
      const reader = new FileReader();
      reader.onload = () => {
        const img = new Image();
        img.onload = () => loadImageIntoCmykCanvas(img, file.name);
        img.src = String(reader.result || "");
      };
      reader.readAsDataURL(file);
    });
  }

  if (cmykResetBtn) cmykResetBtn.addEventListener("click", loadDefaultSample);
  if (cmykSolidSampleBtn) cmykSolidSampleBtn.addEventListener("click", drawSolidBgDemoPhoto);

  if (cmykCanvas) {
    cmykCanvas.addEventListener("click", (e) => {
      if (!cmykSourceData) return;
      const rect = cmykCanvas.getBoundingClientRect();
      const x = Math.max(0, Math.min(cmykSourceW - 1, Math.floor(((e.clientX - rect.left) / rect.width) * cmykSourceW)));
      const y = Math.max(0, Math.min(cmykSourceH - 1, Math.floor(((e.clientY - rect.top) / rect.height) * cmykSourceH)));
      const idx = (y * cmykSourceW + x) * 4;
      const a = cmykSourceData.data[idx + 3];
      if (a < 20) return;
      const r = cmykSourceData.data[idx];
      const g = cmykSourceData.data[idx + 1];
      const b = cmykSourceData.data[idx + 2];
      updateCmykInspector(r, g, b, true);
      if (cmykCanvasStatus) {
        const [c, m, yv, k] = rgbToCmyk(r, g, b);
        const pct = (v) => ((v * 100) / 255).toFixed(0);
        cmykCanvasStatus.textContent = `Sampled (${x}, ${y}) ${toHex(r, g, b)} \u2192 C${pct(c)}% M${pct(m)}% Y${pct(yv)}% K${pct(k)}% \u2022 ${sourceLabel}`;
      }
    });
  }

  updateCmykInspector(219, 27, 136, true);
  if (cmykCanvas) loadDefaultSample();

  // Copy Quickstart Command
  const copyBtn = document.getElementById("copy-cmd");
  const cmdEl = document.getElementById("quickstart-cmd");
  if (copyBtn && cmdEl) {
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(cmdEl.textContent.trim());
        const prev = copyBtn.textContent;
        copyBtn.textContent = "Copied!";
        setTimeout(() => { copyBtn.textContent = prev; }, 1600);
      } catch {
        copyBtn.textContent = "Copy manually";
      }
    });
  }

  // Live GitHub Releases Download Counter + Per-Release Breakdown (cached 5 min in sessionStorage)
  const dlCountVal = document.getElementById("dl-count-val");
  const dlCounterLink = document.getElementById("dl-counter-link");
  const dlBreakdownPanel = document.getElementById("dl-breakdown-panel");

  function renderDownloadBreakdown(total, breakdown) {
    if (dlCountVal) dlCountVal.textContent = total.toLocaleString();
    if (dlCounterLink) {
      dlCounterLink.title = `Total downloads across ${breakdown.length} GitHub release(s) — click to expand`;
    }
    if (!dlBreakdownPanel) return;
    dlBreakdownPanel.innerHTML = "";
    const list = document.createElement("div");
    list.className = "dl-breakdown-list";
    for (let i = 0; i < breakdown.length; i++) {
      const rel = breakdown[i];
      const head = document.createElement("div");
      head.className = "dl-rel-head";
      const tagSpan = document.createElement("span");
      tagSpan.textContent = rel.tag;
      const sumSpan = document.createElement("span");
      sumSpan.textContent = `${rel.sum.toLocaleString()} dl`;
      head.appendChild(tagSpan);
      head.appendChild(sumSpan);
      list.appendChild(head);
      for (let j = 0; j < rel.assets.length; j++) {
        const a = rel.assets[j];
        const row = document.createElement("div");
        row.className = "dl-asset-row";
        const nm = document.createElement("span");
        nm.textContent = a.name;
        const cnt = document.createElement("span");
        cnt.textContent = a.count.toLocaleString();
        row.appendChild(nm);
        row.appendChild(cnt);
        list.appendChild(row);
      }
    }
    if (!breakdown.length) {
      const empty = document.createElement("p");
      empty.className = "dl-breakdown-note";
      empty.textContent = "No published release assets found yet.";
      list.appendChild(empty);
    }
    dlBreakdownPanel.appendChild(list);
    const note = document.createElement("p");
    note.className = "dl-breakdown-note";
    note.textContent = "Counts are anonymous from GitHub Releases API (GitHub does not share downloader names or emails).";
    dlBreakdownPanel.appendChild(note);
  }

  async function loadDownloadCount() {
    if (!dlCountVal || typeof fetch !== "function") return;
    const cacheKey = "ssp_dl_count_v2";
    try {
      const cached = JSON.parse(sessionStorage.getItem(cacheKey) || "null");
      if (cached && typeof cached.total === "number" && Array.isArray(cached.breakdown) && Date.now() - cached.ts < 300000) {
        renderDownloadBreakdown(cached.total, cached.breakdown);
        return;
      }
    } catch {}
    try {
      const res = await fetch("https://api.github.com/repos/Iamsahiltu/sticker/releases?per_page=100", {
        headers: { Accept: "application/vnd.github+json" }
      });
      if (!res.ok) return;
      const releases = await res.json();
      if (!Array.isArray(releases)) return;
      let total = 0;
      const breakdown = [];
      for (let i = 0; i < releases.length; i++) {
        const rel = releases[i];
        const assets = rel && Array.isArray(rel.assets) ? rel.assets : [];
        let relSum = 0;
        const assetRows = [];
        for (let j = 0; j < assets.length; j++) {
          const c = Number(assets[j].download_count) || 0;
          relSum += c;
          assetRows.push({ name: String(assets[j].name || "asset"), count: c });
        }
        total += relSum;
        breakdown.push({ tag: String(rel && rel.tag_name ? rel.tag_name : "release"), sum: relSum, assets: assetRows });
      }
      renderDownloadBreakdown(total, breakdown);
      try {
        sessionStorage.setItem(cacheKey, JSON.stringify({ total, breakdown, ts: Date.now() }));
      } catch {}
    } catch {}
  }
  loadDownloadCount();
})();
