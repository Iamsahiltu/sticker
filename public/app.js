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
})();
