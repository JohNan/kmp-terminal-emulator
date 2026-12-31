/* KMP Terminal Emulator — Interactive Showcase & Site Controller */
(() => {
  "use strict";

  // ---------------------------------------------------------------------------
  // 1. Responsive Navbar (popover <-> inline via ResizeObserver)
  // ---------------------------------------------------------------------------
  const header = document.getElementById("site-header");
  const headerInner = header ? header.querySelector(".header-inner") : null;
  const siteMenu = document.getElementById("site-menu");

  if (header && headerInner && siteMenu) {
    let lastCollapsedWidth = 0;

    const updateNavLayout = () => {
      const wasWide = header.classList.contains("is-wide");
      const currentWidth = header.getBoundingClientRect().width;

      if (!wasWide && currentWidth <= lastCollapsedWidth) {
        return;
      }

      const wasOpen = siteMenu.matches(":popover-open");
      header.classList.add("is-measuring");
      header.classList.add("is-wide");
      siteMenu.removeAttribute("popover");

      const fitsInline = headerInner.scrollWidth <= headerInner.clientWidth;

      if (fitsInline) {
        lastCollapsedWidth = 0;
      } else {
        header.classList.remove("is-wide");
        siteMenu.setAttribute("popover", "auto");
        lastCollapsedWidth = currentWidth;
        if (wasOpen && typeof siteMenu.showPopover === "function") {
          try {
            siteMenu.showPopover();
          } catch (_) {
            // ignore if already open or unsupported
          }
        }
      }

      requestAnimationFrame(() => {
        header.classList.remove("is-measuring");
      });
    };

    const navObserver = new ResizeObserver(updateNavLayout);
    navObserver.observe(header);
    navObserver.observe(siteMenu);
    updateNavLayout();

    siteMenu.addEventListener("click", (event) => {
      const link = event.target.closest("a[href^='#']");
      if (link && !header.classList.contains("is-wide") && typeof siteMenu.hidePopover === "function") {
        try {
          siteMenu.hidePopover();
        } catch (_) {
          // ignore
        }
      }
    });
  }

  // Highlight active section link in navbar
  const navLinks = Array.from(document.querySelectorAll(".site-menu a[href^='#']"));
  const sectionTargets = navLinks
    .map((a) => document.querySelector(a.getAttribute("href")))
    .filter(Boolean);

  if (sectionTargets.length && "IntersectionObserver" in window) {
    const spy = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((e) => e.isIntersecting)
          .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top)[0];
        if (!visible) return;
        const id = `#${visible.target.id}`;
        for (const a of navLinks) {
          if (a.getAttribute("href") === id) a.setAttribute("aria-current", "page");
          else a.removeAttribute("aria-current");
        }
      },
      { rootMargin: "-20% 0px -65% 0px", threshold: 0.05 },
    );
    for (const el of sectionTargets) spy.observe(el);
  }

  // ---------------------------------------------------------------------------
  // 2. Integration Tabs (focusgroup + fallback + hidden="until-found" sync)
  // ---------------------------------------------------------------------------
  const tabContainer = document.getElementById("integration-tabs");
  if (tabContainer) {
    const tablist = tabContainer.querySelector("[role='tablist']");
    const tabs = Array.from(tabContainer.querySelectorAll("[role='tab']"));
    const panels = Array.from(tabContainer.querySelectorAll("[role='tabpanel']"));
    const hasNativeFocusGroup = Object.hasOwn(HTMLElement.prototype, "focusGroup");

    const activateTab = (targetTab, shouldFocus = false) => {
      for (let i = 0; i < tabs.length; i++) {
        const tab = tabs[i];
        const panel = panels[i];
        const selected = tab === targetTab;
        tab.setAttribute("aria-selected", String(selected));
        tab.toggleAttribute("focusgroupstart", selected);
        if (!hasNativeFocusGroup) {
          tab.tabIndex = selected ? 0 : -1;
        }
        if (selected) {
          panel.hidden = false;
          panel.setAttribute("tabindex", "0");
        } else {
          panel.hidden = "until-found";
          panel.removeAttribute("tabindex");
        }
      }
      if (shouldFocus) {
        targetTab.focus();
      }
      targetTab.scrollIntoView({ block: "nearest", inline: "nearest", container: "nearest" });
    };

    for (let i = 0; i < tabs.length; i++) {
      const tab = tabs[i];
      const panel = panels[i];

      if (!hasNativeFocusGroup) {
        tab.tabIndex = i === 0 ? 0 : -1;
      }

      tab.addEventListener("click", () => activateTab(tab, false));

      tab.addEventListener("focus", () => {
        if (tab.getAttribute("aria-selected") !== "true") {
          activateTab(tab, false);
        }
      });

      tab.addEventListener("keydown", (event) => {
        if (hasNativeFocusGroup) return;
        const idx = tabs.indexOf(tab);
        let nextIdx = -1;
        if (event.key === "ArrowRight") nextIdx = (idx + 1) % tabs.length;
        else if (event.key === "ArrowLeft") nextIdx = (idx - 1 + tabs.length) % tabs.length;
        else if (event.key === "Home") nextIdx = 0;
        else if (event.key === "End") nextIdx = tabs.length - 1;
        if (nextIdx >= 0) {
          event.preventDefault();
          activateTab(tabs[nextIdx], true);
        }
      });

      panel.addEventListener("beforematch", () => {
        activateTab(tab, false);
      });
    }

    // Fallback fade hints for browsers without scroll-driven animations
    if (tablist && !CSS.supports("animation-timeline", "scroll()")) {
      const startSentinel = document.createElement("div");
      const endSentinel = document.createElement("div");
      for (const s of [startSentinel, endSentinel]) {
        s.setAttribute("aria-hidden", "true");
        s.style.cssText = "min-inline-size: 1px; min-block-size: 1px; flex: none;";
      }
      tablist.prepend(startSentinel);
      tablist.append(endSentinel);

      const fadeObserver = new IntersectionObserver(
        (entries) => {
          for (const entry of entries) {
            if (entry.target === startSentinel) {
              tablist.classList.toggle("more-start", !entry.isIntersecting);
            } else if (entry.target === endSentinel) {
              tablist.classList.toggle("more-end", !entry.isIntersecting);
            }
          }
        },
        { root: tablist, threshold: 0 },
      );
      fadeObserver.observe(startSentinel);
      fadeObserver.observe(endSentinel);
    }
  }

  // Copy buttons
  const copyAnnouncer = document.getElementById("copy-announcer");
  document.querySelectorAll(".copy-btn").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const targetId = btn.getAttribute("data-copy-target");
      const codeEl = targetId ? document.getElementById(targetId) : null;
      if (!codeEl) return;
      const original = btn.textContent;
      try {
        await navigator.clipboard.writeText(codeEl.textContent || "");
        btn.textContent = "Copied";
        if (copyAnnouncer) copyAnnouncer.textContent = "Code snippet copied to clipboard.";
      } catch (_) {
        btn.textContent = "Failed";
        if (copyAnnouncer) copyAnnouncer.textContent = "Unable to copy code snippet.";
      }
      setTimeout(() => {
        btn.textContent = original;
      }, 1600);
    });
  });

  // ---------------------------------------------------------------------------
  // 3. Interactive WebAssembly Terminal Showcase
  // ---------------------------------------------------------------------------
  const stageFrame = document.getElementById("terminal-stage-frame");
  const overlay = document.getElementById("stage-overlay");
  const overlaySpinner = document.getElementById("stage-spinner");
  const overlayTitle = document.getElementById("stage-overlay-title");
  const overlayDesc = document.getElementById("stage-overlay-desc");

  const titleEl = document.getElementById("term-window-title");
  const pillGrid = document.getElementById("pill-grid");
  const pillCwd = document.getElementById("pill-cwd");
  const pillProgress = document.getElementById("pill-progress");
  const pillAttention = document.getElementById("pill-attention");
  const statusAnimation = document.getElementById("status-animation");

  const searchInput = document.getElementById("search-input");
  const searchCount = document.getElementById("search-count");

  let termInstance = null;
  let currentFontSize = 14;
  let activeInterval = null;
  let activeDemoName = null;
  let isPausedForVisibility = false;
  let isInAltScreen = false;
  let commandBuffer = "";
  let attentionTimeout = null;
  let lastSearchMatches = [];
  let htopTick = 0;
  let progressPct = 0;
  let matrixState = null;

  const setStatusText = (text) => {
    if (statusAnimation) statusAnimation.textContent = text;
  };

  const showAttention = (label) => {
    if (!pillAttention) return;
    pillAttention.textContent = label;
    pillAttention.hidden = false;
    if (attentionTimeout) clearTimeout(attentionTimeout);
    attentionTimeout = setTimeout(() => {
      pillAttention.hidden = true;
    }, 3200);
  };

  const stopActiveAnimation = () => {
    if (activeInterval) {
      clearInterval(activeInterval);
      activeInterval = null;
    }
    if (isInAltScreen && termInstance) {
      termInstance.write("\u001B[?1049l\u001B[?25h");
      isInAltScreen = false;
    }
    activeDemoName = null;
    isPausedForVisibility = false;
    matrixState = null;
    setStatusText("Idle");
  };

  const pauseAnimationForScroll = () => {
    if (activeInterval && activeDemoName) {
      clearInterval(activeInterval);
      activeInterval = null;
      isPausedForVisibility = true;
      setStatusText(`Paused (${activeDemoName} off-screen)`);
    }
  };

  const resumeAnimationIfPaused = () => {
    if (!isPausedForVisibility || !activeDemoName || !termInstance) return;
    isPausedForVisibility = false;
    if (activeDemoName === "htop") startHtopLoop();
    else if (activeDemoName === "matrix") startMatrixLoop();
    else if (activeDemoName === "shell") startShellProgressLoop();
  };

  if (stageFrame && "IntersectionObserver" in window) {
    const visibilityObserver = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) resumeAnimationIfPaused();
          else pauseAnimationForScroll();
        }
      },
      { rootMargin: "120px" },
    );
    visibilityObserver.observe(stageFrame);
  }

  const writePrompt = () => {
    if (termInstance) termInstance.write("kmp-wasm-shell$ ");
  };

  const createRgbaTestImage = (w, h, pattern) => {
    const data = new Uint8Array(w * h * 4);
    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const idx = (y * w + x) * 4;
        if (pattern === "gradient") {
          data[idx] = Math.floor((x / w) * 255);
          data[idx + 1] = Math.floor((y / h) * 255);
          data[idx + 2] = 220;
          data[idx + 3] = 255;
        } else if (pattern === "checker") {
          const check = ((Math.floor(x / 4) + Math.floor(y / 4)) % 2) === 0;
          data[idx] = check ? 88 : 247;
          data[idx + 1] = check ? 166 : 120;
          data[idx + 2] = check ? 255 : 186;
          data[idx + 3] = 255;
        } else {
          const isBorder = x === 0 || x === w - 1 || y === 0 || y === h - 1;
          const isPrompt = y >= 6 && y <= 10 && x >= 4 && x <= y - 2;
          const isCursor = y >= 8 && y <= 11 && x >= 12 && x <= 16;
          if (isBorder) {
            data[idx] = 88; data[idx + 1] = 166; data[idx + 2] = 255; data[idx + 3] = 255;
          } else if (isPrompt) {
            data[idx] = 63; data[idx + 1] = 185; data[idx + 2] = 80; data[idx + 3] = 255;
          } else if (isCursor) {
            data[idx] = 247; data[idx + 1] = 120; data[idx + 2] = 186; data[idx + 3] = 255;
          } else {
            data[idx] = 22; data[idx + 1] = 27; data[idx + 2] = 34; data[idx + 3] = 255;
          }
        }
      }
    }
    let binary = "";
    for (let i = 0; i < data.length; i++) {
      binary += String.fromCharCode(data[i]);
    }
    return btoa(binary);
  };

  const runColorsDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    let out = "\r\n\u001B[1;37m=== 16 ANSI Colors · 256 Palette · 24-bit TrueColor ===\u001B[0m\r\nNormal: ";
    for (let c = 30; c <= 37; c++) out += `\u001B[${c}m■ ${c} \u001B[0m`;
    out += "\r\nBright: ";
    for (let c = 90; c <= 97; c++) out += `\u001B[${c}m■ ${c} \u001B[0m`;
    out += "\r\n\r\n256 Cube:\r\n";
    for (let r = 0; r < 6; r++) {
      for (let g = 0; g < 6; g++) {
        for (let b = 0; b < 6; b++) {
          const code = 16 + r * 36 + g * 6 + b;
          out += `\u001B[48;5;${code}m  \u001B[0m`;
        }
        out += " ";
      }
      out += "\r\n";
    }
    out += "Grayscale: ";
    for (let code = 232; code <= 255; code++) out += `\u001B[48;5;${code}m  \u001B[0m`;
    out += "\r\n\r\nTrueColor: ";
    for (let i = 0; i < 64; i++) {
      const ratio = i / 64;
      const r = Math.floor(Math.sin(ratio * Math.PI) * 255);
      const g = Math.floor(Math.sin((ratio + 0.33) * Math.PI) * 255);
      const b = Math.floor(Math.sin((ratio + 0.66) * Math.PI) * 255);
      out += `\u001B[38;2;${r};${g};${b}m█\u001B[0m`;
    }
    out += "\r\n\r\n";
    termInstance.write(out);
    writePrompt();
  };

  const runStylesDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    const out =
      "\r\n\u001B[1;37m=== SGR Text Attributes, Styled Underlines & OSC 8 Links ===\u001B[0m\r\n" +
      "  \u001B[1mBold\u001B[0m  \u001B[2mDim\u001B[0m  \u001B[3mItalic\u001B[0m  \u001B[9mStrikethrough\u001B[0m  \u001B[53mOverline\u001B[0m  \u001B[7mInverse\u001B[0m\r\n" +
      "  Underlines: \u001B[4:1mSingle\u001B[0m  \u001B[4:2mDouble\u001B[0m  " +
      "\u001B[4:3;58:2::248:81:73mCurly RGB\u001B[0m  " +
      "\u001B[4:4;58:2::88:166:255mDotted\u001B[0m  " +
      "\u001B[4:5;58:2::63:185:80mDashed\u001B[0m\r\n" +
      "  Hyperlink (hover to preview pill): " +
      "\u001B]8;;https://github.com/JohNan/kmp-terminal-emulator\u001B\\JohNan/kmp-terminal-emulator\u001B]8;;\u001B\\\r\n\r\n";
    termInstance.write(out);
    writePrompt();
  };

  const runUnicodeDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    const out =
      "\r\n\u001B[1;37m=== Box Drawing, Braille, Powerline & UAX #29 Grapheme Clusters ===\u001B[0m\r\n" +
      "\u001B[36m┌────────────────────────────────────────────────────────┐\u001B[0m\r\n" +
      "\u001B[36m│\u001B[0m Double: ╔═╦═╗  Rounded: ╭───┬───╮  Shades: ░▒▓█▌▐▄▀    \u001B[36m│\u001B[0m\r\n" +
      "\u001B[36m│\u001B[0m         ╠═╬═╣           │   │   │  Braille: ⡀⣀⣄⣤⣦⣶⣷⣿   \u001B[36m│\u001B[0m\r\n" +
      "\u001B[36m│\u001B[0m         ╚═╩═╝           ╰───┴───╯                      \u001B[36m│\u001B[0m\r\n" +
      "\u001B[36m├────────────────────────────────────────────────────────┤\u001B[0m\r\n" +
      "\u001B[36m│\u001B[0m Powerline: \u001B[44;30m main \u001B[42;34m\uE0B0\u001B[30m v1.3.1 \u001B[49;32m\uE0B0\u001B[0m                             \u001B[36m│\u001B[0m\r\n" +
      "\u001B[36m│\u001B[0m Clusters (DEC 2027): cafe\u0301  \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66  \uD83D\uDC4D\uD83C\uDFFD  \uD83C\uDDF8\uD83C\uDDEA  \u26A0\uFE0F      \u001B[36m│\u001B[0m\r\n" +
      "\u001B[36m└────────────────────────────────────────────────────────┘\u001B[0m\r\n\r\n";
    termInstance.write(out);
    writePrompt();
  };

  const runKittyDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    const logoB64 = createRgbaTestImage(24, 24, "logo");
    const checkerB64 = createRgbaTestImage(32, 32, "checker");
    const gradientB64 = createRgbaTestImage(32, 32, "gradient");
    const pngB64 =
      "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAABKklEQVR4nBXM0bRtIQAAwG1wEEIIIYQQQgghhBBCCCGEBN5aIYRw3/Qxv/N937+/H4FIIlOoNDqDyWJzuHzfT0AgksgUKo3OYLLYHO7vBUFAIJLIFCqNzmCy2BxueEEUEIgkMoVKozOYLDaHG1+QBAQiiUyh0ugMJovN4aYXZAGBSCJTqDQ6g8lic7j5BUVAIJLIFCqNzmCy2BxueUEVEIgkMoVKozOYLDaHW1/QBAQiiUyh0ugMJovN4bYXdAGBSCJTqDQ6g8lic7j9BUNAIJLIFCqNzmCy2BzueMEUEIgkMoVKozOYLDaHO1+wBAQiiUyh0ugMJovN4a4XbAGBSCJTqDQ6g8lic7j7BUdAIJLIFCqNzmCy2BzuecEVEIgkMoVKozOYLDaHy39afMk/Z8rkpgAAAABJRU5ErkJggg==";

    const out =
      "\r\n\u001B[1;35m=== Kitty Graphics Protocol 0.50.0 (Native Compose Canvas) ===\u001B[0m\r\n\r\n" +
      "\u001B[1;36m1. Inline RGBA (a=T, f=32, 24x24 px):\u001B[0m\r\n" +
      `\u001B_Ga=T,f=32,s=24,v=24,c=4,r=2,i=1;${logoB64}\u001B\\\r\n\r\n` +
      "\u001B[1;36m2. Pure-KMP PNG Decoding (a=T, f=100, 16x16 px):\u001B[0m\r\n" +
      `\u001B_Ga=T,f=100,c=4,r=2,i=2;${pngB64}\u001B\\\r\n\r\n` +
      "\u001B[1;36m3. Z-Index Layering (z=-1 under terminal text):\u001B[0m\r\n" +
      `\u001B_Ga=T,f=32,s=32,v=32,c=8,r=3,z=-1,C=0,i=3;${checkerB64}\u001B\\` +
      "  \u001B[1;37m[TEXT OVERLAY]\u001B[0m\r\n  \u001B[1;33mLayered cleanly\u001B[0m\r\n\r\n" +
      "\u001B[1;36m4. Unicode Placeholders (U=1 with diacritics):\u001B[0m\r\n" +
      `\u001B_Ga=t,f=32,s=32,v=32,i=4,U=1,c=6,r=2;${gradientB64}\u001B\\` +
      "Virtual cells: \u001B[38;2;0;0;4m\uDBFB\uDEEE\u0305\u0305\uDBFB\uDEEE\u0305\u030D\uDBFB\uDEEE\u0305\u030E\u0305\u0310\uDBFB\uDEEE\u0305\u0312\uDBFB\uDEEE\u0305\u033D\u001B[0m\r\n" +
      "               \u001B[38;2;0;0;4m\uDBFB\uDEEE\u030D\u0305\uDBFB\uDEEE\u030D\u030D\uDBFB\uDEEE\u030D\u030E\u0305\u0310\uDBFB\uDEEE\u030D\u0312\uDBFB\uDEEE\u030D\u033D\u001B[0m\r\n\r\n" +
      "\u001B[32m✔ Rendered natively via :terminal-core + :terminal-ui Skia canvas.\u001B[0m\r\n\r\n";
    termInstance.write(out);
    writePrompt();
  };

  const runSixelDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    const out =
      "\r\n\u001B[1;36m=== DEC Sixel Raster Graphics (DCS 0;1;0q) ===\u001B[0m\r\n" +
      "\u001BP0;1;0q\"1;1;144;36" +
      "#1;2;34;65;100#2;2;25;73;31#3;2;97;47;73#4;2;82;60;13" +
      "#1!36~#2!36~#3!36~#4!36~-" +
      "#2!36~#3!36~#4!36~#1!36~-" +
      "#3!36~#4!36~#1!36~#2!36~-" +
      "#4!36~#1!36~#2!36~#3!36~-" +
      "#1!36~#2!36~#3!36~#4!36~-" +
      "#2!36~#3!36~#4!36~#1!36~\u001B\\\r\n\r\n" +
      "\u001B[32m✔ Decoded in pure Kotlin by SixelDecoder (RGB/HLS registers, repeat counts).\u001B[0m\r\n\r\n";
    termInstance.write(out);
    writePrompt();
  };

  const startShellProgressLoop = () => {
    activeDemoName = "shell";
    setStatusText("Running OSC 9;4 progress");
    const spinners = ["⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"];

    activeInterval = setInterval(() => {
      if (!termInstance) return;
      progressPct = Math.min(100, progressPct + 4);
      const sp = spinners[Math.floor(progressPct / 4) % spinners.length];
      const filled = Math.floor(progressPct / 5);
      const bar = "█".repeat(filled) + "░".repeat(20 - filled);
      termInstance.write(
        `\u001B]9;4;1;${progressPct}\u001B\\\r\u001B[K\u001B[35m${sp}\u001B[0m Building artifacts: [${bar}] ${progressPct}%`,
      );
      if (progressPct >= 100) {
        stopActiveAnimation();
        termInstance.write(
          "\u001B]9;4;0\u001B\\\r\n\u001B[32m✔ Build finished (exit code 0)\u001B[0m\u001B]133;D;0\u001B\\\u001B]9;KMP Terminal Build Complete\u001B\\\r\n",
        );
        setTimeout(() => {
          if (!termInstance) return;
          const extracted = termInstance.extractLastCommandOutput
            ? termInstance.extractLastCommandOutput()
            : null;
          if (extracted) {
            const firstLine = extracted.trim().split("\n")[0].slice(0, 72);
            termInstance.write(`\u001B[2mextractLastCommandOutput() => "${firstLine}"\u001B[0m\r\n\r\n`);
          }
          writePrompt();
        }, 80);
      }
    }, 65);
  };

  const runShellDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    progressPct = 0;
    termInstance.write(
      "\r\n\u001B]7;file://localhost/workspace/kmp-terminal\u001B\\" +
      "\u001B]2;kmp-terminal — build running\u001B\\" +
      "\u001B]133;A\u001B\\\u001B[1;33m[OSC 133 + OSC 7 + OSC 9;4 Demo]\u001B[0m\r\n" +
      "\u001B]133;B\u001B\\$ ./gradlew assemble\r\n\u001B]133;C\u001B\\",
    );
    startShellProgressLoop();
  };

  const startMatrixLoop = () => {
    activeDemoName = "matrix";
    setStatusText("Running Matrix Rain (press 'q' or Clear)");
    if (!matrixState) {
      matrixState = {
        cols: 84,
        rows: 24,
        drops: Array.from({ length: 84 }, () => -Math.floor(Math.random() * 18)),
        chars: "abcdefghijklmnopqrstuvwxyz0123456789@#$%&*+-=~<>",
        frames: 0,
      };
    }

    activeInterval = setInterval(() => {
      if (!termInstance || !matrixState) return;
      let frame = "";
      for (let c = 0; c < matrixState.cols; c++) {
        const r = matrixState.drops[c];
        if (r >= 1 && r <= matrixState.rows) {
          const ch = matrixState.chars[Math.floor(Math.random() * matrixState.chars.length)];
          frame += `\u001B[${r};${c + 1}H\u001B[1;37m${ch}`;
          if (r > 1) frame += `\u001B[${r - 1};${c + 1}H\u001B[1;32m${ch}`;
          if (r > 3) frame += `\u001B[${r - 3};${c + 1}H\u001B[2;32m${ch}`;
          if (r > 8) frame += `\u001B[${r - 8};${c + 1}H `;
        }
        matrixState.drops[c]++;
        if (matrixState.drops[c] > matrixState.rows + 10) {
          matrixState.drops[c] = -Math.floor(Math.random() * 10);
        }
      }
      termInstance.write(frame);
      matrixState.frames++;
      if (matrixState.frames > 180) {
        stopActiveAnimation();
        termInstance.write("\u001B[?25h\u001B[2J\u001B[H\u001B[32m[Matrix completed]\u001B[0m\r\n\r\n");
        writePrompt();
      }
    }, 45);
  };

  const runMatrixDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    matrixState = null;
    termInstance.write("\u001B[?25l\u001B[2J\u001B[H");
    startMatrixLoop();
  };

  const startHtopLoop = () => {
    activeDemoName = "htop";
    setStatusText("Alternate screen active (DEC 1049 — press 'q' to exit)");
    const makeBar = (pct) => {
      const filled = Math.floor(pct / 5);
      return `\u001B[32m${"|".repeat(filled)}\u001B[0m${" ".repeat(20 - filled)}`;
    };

    const renderTick = () => {
      if (!termInstance || !isInAltScreen) return;
      const cpu1 = Math.min(98, Math.max(8, Math.floor(40 + 30 * Math.sin(htopTick * 0.2))));
      const cpu2 = Math.min(98, Math.max(8, Math.floor(55 + 25 * Math.cos(htopTick * 0.15))));
      const cpu3 = Math.min(98, Math.max(8, Math.floor(30 + 40 * Math.sin(htopTick * 0.3))));
      const mem = 3840 + (htopTick % 50) * 16;

      termInstance.write(
        "\u001B[H" +
        `\u001B[1;36m 1 \u001B[0m[${makeBar(cpu1)}] \u001B[1m${cpu1}%\u001B[0m   \u001B[1;36mBuffer:\u001B[0m \u001B[1;33mAlternate Screen (DEC 1049)\u001B[0m\r\n` +
        `\u001B[1;36m 2 \u001B[0m[${makeBar(cpu2)}] \u001B[1m${cpu2}%\u001B[0m   \u001B[1;36mScrollback:\u001B[0m \u001B[1;32mHidden at y = 0 (restores on exit)\u001B[0m\r\n` +
        `\u001B[1;36m 3 \u001B[0m[${makeBar(cpu3)}] \u001B[1m${cpu3}%\u001B[0m   \u001B[1;36mVersion:\u001B[0m kmp-terminal v1.3.1\r\n` +
        `\u001B[1;36mMem\u001B[0m[\u001B[34m${"|".repeat(12)}\u001B[0m        ] ${mem}/16384 MB\r\n\r\n` +
        "\u001B[7;1m  PID USER      S CPU% MEM%   Command                                     \u001B[0m\r\n" +
        ` 1024 app       S ${(cpu1 * 0.4).toFixed(1).padStart(4)}  1.2   compose-skia-render (wasmJs)              \r\n` +
        ` 1432 core      R ${(cpu2 * 0.3).toFixed(1).padStart(4)}  0.8   terminal-core-ansi-parser                   \r\n` +
        ` 2048 tgk       S ${(cpu3 * 0.5).toFixed(1).padStart(4)}  0.5   kitty-graphics-0.50-compositor              \r\n\r\n` +
        "\u001B[1;33m[Press 'q', Ctrl+C, or Clear to return with primary scrollback intact]\u001B[0m",
      );
      htopTick++;
    };

    renderTick();
    activeInterval = setInterval(renderTick, 550);
  };

  const runHtopDemo = () => {
    stopActiveAnimation();
    if (!termInstance) return;
    isInAltScreen = true;
    htopTick = 0;
    termInstance.write("\u001B[?1049h\u001B[?25l\u001B[2J\u001B[H");
    startHtopLoop();
  };

  const handleShellCommand = (rawCmd) => {
    const cmd = rawCmd.trim();
    if (!termInstance) return;
    termInstance.write("\r\n");
    const [action = "", ...rest] = cmd.split(/\s+/);
    switch (action.toLowerCase()) {
      case "help":
        termInstance.write(
          "\u001B[1;36mkmp-terminal v1.3.1 Interactive Showcase\u001B[0m\r\n" +
          "  \u001B[1;33mkitty\u001B[0m    Kitty Graphics 0.50.0 (RGBA, PNG, z-index, U=1)\r\n" +
          "  \u001B[1;33msixel\u001B[0m    DEC Sixel raster graphics (DCS 0;1;0q)\r\n" +
          "  \u001B[1;33mcolors\u001B[0m   16 / 256 / 24-bit TrueColor palette & gradient\r\n" +
          "  \u001B[1;33mstyles\u001B[0m   SGR attributes, 4:x RGB underlines, OSC 8 link\r\n" +
          "  \u001B[1;33municode\u001B[0m  Box drawing, Braille, Powerline, UAX #29 clusters\r\n" +
          "  \u001B[1;33mshell\u001B[0m    OSC 7 CWD, OSC 133 marks, OSC 9;4 progress bar\r\n" +
          "  \u001B[1;33mhtop\u001B[0m     Alternate screen buffer (DEC 1049; 'q' to exit)\r\n" +
          "  \u001B[1;33mmatrix\u001B[0m   High-frequency cursor positioning rain\r\n" +
          "  \u001B[1;33mclear\u001B[0m    Clear viewport\r\n" +
          "  \u001B[1;33mecho\u001B[0m     Echo arguments\r\n",
        );
        writePrompt();
        break;
      case "kitty":
      case "graphics":
        runKittyDemo();
        break;
      case "sixel":
        runSixelDemo();
        break;
      case "colors":
        runColorsDemo();
        break;
      case "styles":
        runStylesDemo();
        break;
      case "unicode":
        runUnicodeDemo();
        break;
      case "shell":
      case "progress":
        runShellDemo();
        break;
      case "htop":
      case "top":
        runHtopDemo();
        break;
      case "matrix":
        runMatrixDemo();
        break;
      case "clear":
        termInstance.write("\u001B[2J\u001B[H");
        writePrompt();
        break;
      case "echo":
        termInstance.write(`${rest.join(" ")}\r\n`);
        writePrompt();
        break;
      case "":
        writePrompt();
        break;
      default:
        termInstance.write(`Unknown command: '${cmd}'. Type '\u001B[33mhelp\u001B[0m' for commands.\r\n`);
        writePrompt();
        break;
    }
  };

  const runBufferSearch = () => {
    if (!termInstance || !termInstance.search || !searchInput || !searchCount) return;
    const query = searchInput.value;
    if (!query) {
      if (termInstance.clearSearch) termInstance.clearSearch();
      lastSearchMatches = [];
      searchCount.textContent = "0/0";
      return;
    }
    lastSearchMatches = termInstance.search(query, { ignoreCase: true, useRegex: false, wholeWord: false }) || [];
    searchCount.textContent = lastSearchMatches.length ? `1/${lastSearchMatches.length}` : "0/0";
  };

  const mountTerminal = () => {
    try {
      termInstance = window.createKmpTerminal({
        containerId: "kmp-terminal-stage",
        rows: 26,
        cols: 88,
        onInput: (input) => {
          if (activeInterval || isInAltScreen) {
            if (input.includes("q") || input.includes("\x03")) {
              stopActiveAnimation();
              termInstance.write("\r\n");
              writePrompt();
            }
            return;
          }
          for (let i = 0; i < input.length; i++) {
            const ch = input[i];
            if (ch === "\r" || ch === "\n") {
              const cmd = commandBuffer;
              commandBuffer = "";
              handleShellCommand(cmd);
            } else if (ch === "\x7f" || ch === "\b") {
              if (commandBuffer.length > 0) {
                commandBuffer = commandBuffer.slice(0, -1);
                termInstance.write("\b \b");
              }
            } else if (ch === "\x03") {
              commandBuffer = "";
              termInstance.write("^C\r\n");
              writePrompt();
            } else if (ch.charCodeAt(0) >= 32 && ch.charCodeAt(0) <= 126) {
              commandBuffer += ch;
              termInstance.write(ch);
            }
          }
        },
        onTitleChange: (title) => {
          if (titleEl) titleEl.textContent = title || "kmp-wasm-shell — Compose Skia Wasm";
        },
        onWorkingDirectoryChange: (cwd) => {
          if (!pillCwd) return;
          if (cwd) {
            pillCwd.textContent = `cwd: ${cwd}`;
            pillCwd.hidden = false;
          } else {
            pillCwd.hidden = true;
          }
        },
        onResize: (rows, cols) => {
          if (pillGrid) pillGrid.textContent = `${cols}×${rows}`;
        },
        onProgress: (progress) => {
          if (!pillProgress) return;
          if (!progress) {
            pillProgress.hidden = true;
          } else {
            const pct = progress.progress != null ? ` ${progress.progress}%` : "";
            pillProgress.textContent = `OSC 9;4: ${progress.state}${pct}`;
            pillProgress.hidden = false;
          }
        },
        onAttention: (event) => {
          if (event && event.type === "notification") {
            showAttention(event.title || event.message || "Notification");
          } else {
            showAttention("BEL");
          }
        },
      });

      if (overlay) overlay.hidden = true;

      termInstance.write(
        "\u001B[1;36m╭─────────────────────────────────────────────────────────────────────────────╮\u001B[0m\r\n" +
        "\u001B[1;36m│\u001B[0m  \u001B[1;32m⚡ kmp-terminal v1.3.1 — Live WebAssembly & Compose Skia Canvas\u001B[0m          \u001B[1;36m│\u001B[0m\r\n" +
        "\u001B[1;36m│\u001B[0m  Full tgk / Kitty Graphics 0.50.0 · DEC Sixel · DEC 1016/2026/2031/2033/2048 \u001B[1;36m│\u001B[0m\r\n" +
        "\u001B[1;36m│\u001B[0m  Click a showcase button above or type '\u001B[33mhelp\u001B[0m', '\u001B[33mkitty\u001B[0m', '\u001B[33msixel\u001B[0m', '\u001B[33mhtop\u001B[0m'.       \u001B[1;36m│\u001B[0m\r\n" +
        "\u001B[1;36m╰─────────────────────────────────────────────────────────────────────────────╯\u001B[0m\r\n\r\n",
      );
      writePrompt();
    } catch (err) {
      if (overlaySpinner) overlaySpinner.hidden = true;
      if (overlayTitle) overlayTitle.textContent = "Unable to start WebAssembly terminal";
      if (overlayDesc) {
        overlayDesc.textContent =
          `Your browser may lack WasmGC support or blocked script execution (${err && err.message ? err.message : "unknown error"}).`;
      }
    }
  };

  // Poll cleanly until deferred demo-web.js registers window.createKmpTerminal
  let waitAttempts = 0;
  const maxAttempts = 150;
  const waitForBridge = () => {
    if (typeof window.createKmpTerminal === "function") {
      mountTerminal();
      return;
    }
    waitAttempts++;
    if (waitAttempts >= maxAttempts) {
      if (overlaySpinner) overlaySpinner.hidden = true;
      if (overlayTitle) overlayTitle.textContent = "WebAssembly terminal timed out";
      if (overlayDesc) {
        overlayDesc.textContent =
          "Requires a WasmGC-capable browser (Chrome 119+, Firefox 120+, Safari 18.2+). You can still browse the features and integration guides below.";
      }
      return;
    }
    setTimeout(waitForBridge, 100);
  };
  waitForBridge();

  // Bind toolbar & showcase controls
  document.getElementById("select-theme")?.addEventListener("change", (e) => {
    if (termInstance && termInstance.setTheme) termInstance.setTheme(e.target.value);
  });

  document.getElementById("select-cursor")?.addEventListener("change", (e) => {
    if (termInstance && termInstance.setCursorStyle) termInstance.setCursorStyle(e.target.value);
  });

  document.getElementById("btn-font-inc")?.addEventListener("click", () => {
    currentFontSize = Math.min(26, currentFontSize + 1);
    const lbl = document.getElementById("label-font");
    if (lbl) lbl.textContent = `${currentFontSize}px`;
    if (termInstance && termInstance.setFontSize) termInstance.setFontSize(currentFontSize);
  });

  document.getElementById("btn-font-dec")?.addEventListener("click", () => {
    currentFontSize = Math.max(10, currentFontSize - 1);
    const lbl = document.getElementById("label-font");
    if (lbl) lbl.textContent = `${currentFontSize}px`;
    if (termInstance && termInstance.setFontSize) termInstance.setFontSize(currentFontSize);
  });

  searchInput?.addEventListener("input", runBufferSearch);
  searchInput?.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && termInstance && lastSearchMatches.length) {
      const idx = e.shiftKey ? termInstance.previousSearchMatch() : termInstance.nextSearchMatch();
      if (searchCount) searchCount.textContent = `${idx + 1}/${lastSearchMatches.length}`;
    }
  });

  document.getElementById("btn-search-next")?.addEventListener("click", () => {
    if (termInstance && termInstance.nextSearchMatch && lastSearchMatches.length) {
      const idx = termInstance.nextSearchMatch();
      if (searchCount) searchCount.textContent = `${idx + 1}/${lastSearchMatches.length}`;
    }
  });

  document.getElementById("btn-search-prev")?.addEventListener("click", () => {
    if (termInstance && termInstance.previousSearchMatch && lastSearchMatches.length) {
      const idx = termInstance.previousSearchMatch();
      if (searchCount) searchCount.textContent = `${idx + 1}/${lastSearchMatches.length}`;
    }
  });

  document.getElementById("btn-kitty")?.addEventListener("click", runKittyDemo);
  document.getElementById("btn-sixel")?.addEventListener("click", runSixelDemo);
  document.getElementById("btn-colors")?.addEventListener("click", runColorsDemo);
  document.getElementById("btn-styles")?.addEventListener("click", runStylesDemo);
  document.getElementById("btn-unicode")?.addEventListener("click", runUnicodeDemo);
  document.getElementById("btn-shell")?.addEventListener("click", runShellDemo);
  document.getElementById("btn-htop")?.addEventListener("click", runHtopDemo);
  document.getElementById("btn-matrix")?.addEventListener("click", runMatrixDemo);

  document.getElementById("btn-clear")?.addEventListener("click", () => {
    stopActiveAnimation();
    if (termInstance) {
      termInstance.write("\u001B[2J\u001B[H");
      writePrompt();
    }
  });

  document.getElementById("btn-focus")?.addEventListener("click", () => {
    if (termInstance && termInstance.focus) termInstance.focus();
  });
})();
