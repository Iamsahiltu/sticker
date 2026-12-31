(() => {
  const filterButtons = document.querySelectorAll("[data-filter]");
  const finishButtons = document.querySelectorAll("[data-finish-btn]");
  const gallery = document.getElementById("samples-grid");
  const sampleCards = Array.from(document.querySelectorAll(".sample-card"));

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

  function visibleCards() {
    return sampleCards.filter((card) => !card.hidden);
  }

  // Filter tabs
  filterButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = btn.dataset.filter;
      filterButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      sampleCards.forEach((card) => {
        const match = target === "all" || card.dataset.category === target;
        card.hidden = !match;
      });
    });
  });

  // Vinyl Finish Preview toggle
  finishButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const finish = btn.dataset.finishBtn;
      finishButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      gallery.dataset.finish = finish;
    });
  });

  // Lightbox rendering
  function openSample(index) {
    const cards = visibleCards();
    if (!cards.length) return;
    activeIndex = (index + cards.length) % cards.length;
    const card = cards[activeIndex];
    const trigger = card.querySelector("[data-lightbox]");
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
    lbDownload.setAttribute("download", src.split("/").pop());

    if (!lightbox.open) {
      lightbox.showModal();
    }
  }

  document.querySelectorAll("[data-lightbox]").forEach((trigger) => {
    trigger.addEventListener("click", () => {
      const card = trigger.closest(".sample-card");
      const cards = visibleCards();
      const idx = card ? cards.indexOf(card) : 0;
      openSample(Math.max(0, idx));
    });
  });

  lbPrev.addEventListener("click", () => openSample(activeIndex - 1));
  lbNext.addEventListener("click", () => openSample(activeIndex + 1));
  lbClose.addEventListener("click", () => lightbox.close());

  lightbox.addEventListener("click", (e) => {
    if (e.target === lightbox) lightbox.close();
  });

  document.addEventListener("keydown", (e) => {
    if (!lightbox.open) return;
    if (e.key === "ArrowLeft") openSample(activeIndex - 1);
    if (e.key === "ArrowRight") openSample(activeIndex + 1);
  });

  // Expand / Collapse all feature Read more items
  const toggleAllBtn = document.getElementById("toggle-all-features");
  const featureItems = Array.from(document.querySelectorAll(".feature-item"));
  if (toggleAllBtn && featureItems.length) {
    toggleAllBtn.addEventListener("click", () => {
      const anyClosed = featureItems.some((d) => !d.open);
      featureItems.forEach((d) => {
        d.open = anyClosed;
      });
      toggleAllBtn.textContent = anyClosed ? "Collapse All" : "Expand All";
    });
  }

  // Copy quickstart command
  const copyBtn = document.getElementById("copy-cmd");
  const cmdEl = document.getElementById("quickstart-cmd");
  if (copyBtn && cmdEl) {
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(cmdEl.textContent.trim());
        const prev = copyBtn.textContent;
        copyBtn.textContent = "Copied!";
        setTimeout(() => {
          copyBtn.textContent = prev;
        }, 1600);
      } catch {
        copyBtn.textContent = "Copy manually";
      }
    });
  }
})();
