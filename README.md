# KMP Terminal Emulator

[![CI](https://github.com/JohNan/kmp-terminal-emulator/actions/workflows/ci.yml/badge.svg)](https://github.com/JohNan/kmp-terminal-emulator/actions/workflows/ci.yml)
[![GitHub Pages](https://img.shields.io/badge/GitHub_Pages-Live_Demo-brightgreen.svg?logo=github)](https://johnan.github.io/kmp-terminal-emulator/)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin_Multiplatform-2.4.21-purple.svg)](https://kotlinlang.org/docs/multiplatform.html)
[![Compose Multiplatform](https://img.shields.io/badge/Compose_Multiplatform-1.12.2-blue.svg)](https://www.jetbrains.com/lp/compose-multiplatform/)
[![Android](https://img.shields.io/badge/Target-Android-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)
[![iOS](https://img.shields.io/badge/Target-iOS-000000.svg?logo=apple&logoColor=white)](https://developer.apple.com/ios/)
[![macOS](https://img.shields.io/badge/Target-macOS-000000.svg?logo=apple&logoColor=white)](https://apple.com/macos/)
[![Linux](https://img.shields.io/badge/Target-Linux-FCC624.svg?logo=linux&logoColor=black)](https://kernel.org)
[![JVM](https://img.shields.io/badge/Target-JVM_Desktop-ED8B00.svg?logo=openjdk&logoColor=white)](https://openjdk.org)
[![WebAssembly](https://img.shields.io/badge/Target-WasmJs-654FF0.svg?logo=webassembly&logoColor=white)](https://webassembly.org/)
[![Google Play](https://img.shields.io/badge/Google_Play-Production_App-34A853?logo=google-play&logoColor=white)](https://play.google.com/store/apps/details?id=com.johnan.sshclient)

A modern Kotlin Multiplatform (KMP) terminal emulator engine, TUI differential rendering system, and Compose Multiplatform rendering library. Designed for mobile, desktop, CLI, and web applications.

👉 **[🚀 Try Live Interactive WebAssembly Demo on GitHub Pages](https://johnan.github.io/kmp-terminal-emulator/)**

---

## Interactive Demos & Showcase

The repository includes multiple demo implementations targeting different environments and runtimes:

<details>
<summary><strong>1. Live WebAssembly Demo (GitHub Pages)</strong> &mdash; In-browser REPL via Kotlin/Wasm</summary>

- **Live URL**: [https://johnan.github.io/kmp-terminal-emulator/](https://johnan.github.io/kmp-terminal-emulator/)
- **Module**: [`demo-web`](demo-web)
- An interactive in-browser terminal REPL compiled via Kotlin/Wasm (`wasmJs`) and rendered with Compose Multiplatform on a GPU-accelerated Skia canvas.
- Automatically built and deployed on pushes to `main` via [GitHub Actions](.github/workflows/deploy-pages.yml).
- Supports interactive typing, ANSI color test patterns (16 / 256 / 24-bit TrueColor), Unicode box drawing, alternate screen buffer (`htop` preview), and configurable cursor styling.

</details>

<details>
<summary><strong>2. Desktop Terminal Emulator (<code>demo-jvm</code>)</strong> &mdash; Native JVM application (macOS, Linux, Windows)</summary>

- **Module**: [`demo-jvm`](demo-jvm)
- A native desktop application running on macOS, Linux, and Windows using Compose Multiplatform for JVM.
- Features a standalone interactive REPL terminal window with real-time ANSI sequence parsing and keyboard navigation.
- Run locally:
  ```bash
  mise run run-jvm
  # or
  ./gradlew :demo-jvm:run
  ```

</details>

<details>
<summary><strong>3. Modern Web Application with Vite & TypeScript (<code>demo-vite</code>)</strong> &mdash; Frontend bundler integration</summary>

- **Directory**: [`demo-vite`](demo-vite)
- Demonstrates how to consume the compiled WebAssembly terminal emulator inside a modern TypeScript single-page application using Vite.
- Includes interactive UI controls for real-time theme switching (Default, Monokai, Nord, Solarized Dark/Light), cursor style selection (`BLOCK`, `BEAM`, `UNDERLINE`), font size scaling, and one-click ANSI stress-testing scripts (color matrices, progress bars, matrix rain, htop alt-buffer).
- Run locally:
  ```bash
  cd demo-vite
  npm install
  npm run dev
  ```

</details>

<details>
<summary><strong>4. Zero-Framework Vanilla HTML/JS Integration (<code>demo-html</code>)</strong> &mdash; Direct DOM mounting over static HTTP</summary>

- **Directory**: [`demo-html`](demo-html)
- Demonstrates how to mount, control, and receive events from the compiled Wasm terminal emulator directly in plain HTML and JavaScript without any frontend framework or bundler.
- Run locally with any static web server:
  ```bash
  npx http-server demo-html -p 8083
  # or
  python3 -m http.server -d demo-html 8083
  ```

</details>

<details>
<summary><strong>5. Web Distribution Package (<code>npm-package</code>)</strong> &mdash; Pre-packaged NPM bundle &amp; TypeScript types</summary>

- **Directory**: [`npm-package`](npm-package)
- A self-contained npm-ready package (`@JohNan/kmp-terminal` `1.3.0`) generated via `./build-npm.sh` that bundles the production WebAssembly executable, JavaScript interop loader (`demo-web.js`), Compose web resources, and first-class TypeScript definitions (`index.d.ts`) for the expanded `window.createKmpTerminal()` API (`KmpTerminalConfig` callbacks and `KmpTerminalInstance` methods).

</details>

<details>
<summary><strong>6. Mobile Android & iOS Showcase (<code>demo-mobile</code>)</strong> &mdash; Native Compose Multiplatform Mobile App</summary>

- **Module**: [`demo-mobile`](demo-mobile)
- A shared Compose Multiplatform mobile application targeting Android (APK) and iOS (`ComposeUIViewController` export).
- Features an interactive mobile REPL with a floating soft-key bar (Ctrl, Alt, Shift, Esc, Tab, Arrows), virtual keyboard toggle, touch-drag selection handles, and quick-action ANSI test chips (Colors, Styles, Unicode, Matrix rain, Htop alternate buffer).
- Run on Android:
  ```bash
  mise run assemble-android
  # or
  ./gradlew :demo-mobile:assembleDebug
  ```
- Compile for iOS Simulator:
  ```bash
  mise run compile-ios-demo
  # or
  ./gradlew :demo-mobile:compileKotlinIosSimulatorArm64
  ```

</details>

<details>
<summary><strong>7. Native C-ABI & Rust FFI Integration (<code>demo-rust</code>)</strong> &mdash; Safe Rust bindings over Kotlin/Native</summary>

- **Directory**: [`demo-rust`](demo-rust)
- Safe, idiomatic Rust RAII bindings (`kmp-terminal-rs`) interfacing with Kotlin/Native `:terminal-core` compiled as a native C-ABI dynamic (`libterminal_core.so` / `libterminal_core.dylib`) or static (`libterminal_core.a`) library.
- Demonstrates zero-allocation bulk grid rendering via `packGridToBuffer`, synchronous ANSI stream processing, selection extraction, and ANSI terminal rendering.
- Run tests:
  ```bash
  mise run test-rust
  ```
- Run CLI showcase demo:
  ```bash
  mise run run-rust
  ```

</details>

---

## Production Showcase

`kmp-terminal` powers the terminal rendering canvas and ANSI state machine in production:

### [SSH Client - Terminal & SFTP](https://play.google.com/store/apps/details?id=com.johnan.sshclient)
A secure, high-performance Android SSH & SFTP client with hardware-backed encryption, multi-session management, and custom quick key bars.

- **Engine Core**: Uses `:terminal-core` for ANSI/VT100 parsing, TrueColor support, and circular scrollback buffer management.
- **Rendering Pipeline**: Uses `:terminal-ui` for low-allocation Compose Multiplatform canvas rendering, touch gestures, and responsive IME soft-keyboard input capture.
- **Product Website**: [ssh-client.nanzen.se](https://ssh-client.nanzen.se/)
- **Google Play**: [Download on Google Play](https://play.google.com/store/apps/details?id=com.johnan.sshclient)

### [Orbit - Headless Workspace & Terminal Companion](https://github.com/JohNan/orbit)
An open-source headless workspace orchestrator and multiplatform companion suite (Web, Android, and native TUI) for autonomous AI coding agents.

- **Headless Backend Hydration**: Uses `:terminal-core` inside `orbit-server` (Kotlin/Native) to maintain live in-process screen state per workspace PTY for atomic reconnect hydration.
- **Android Companion**: Uses `:terminal-ui` for zero-allocation Jetpack Compose canvas rendering, touch-scroll wheel disambiguation, text selection, and Kitty Graphics Protocol (`U=1`) artifact rendering.
- **Native Terminal TUI**: Uses `:terminal-tui` for differential ANSI rendering and multi-workspace tab management on macOS and Linux.
- **Repository**: [github.com/JohNan/orbit](https://github.com/JohNan/orbit)
- **Documentation**: [johnan.github.io/orbit](https://johnan.github.io/orbit/)

---

## Key Features

- **Decoupled Tiered Architecture**: 
  - `:terminal-core`: Pure Kotlin multiplatform terminal state machine, screen buffer, ANSI/VT100 parser, `TerminalPalette`, `SixelDecoder`, `TerminalPointerShape`, and text selection models (`TerminalSelection`, `TerminalSelectionLogic`, `PointerMouseEvent`, `MouseButton`). Zero UI dependencies. Compiles to native C-ABI shared (`libterminal_core.so` / `libterminal_core.dylib` / `terminal_core.dll`) and static (`libterminal_core.a`) libraries on Linux (`linuxX64`, `linuxArm64`), macOS (`macosArm64`), and Windows (`mingwX64`).
  - `:terminal-ui`: Hardware-accelerated Compose Multiplatform canvas renderer, desktop mouse & touch gesture recognizers (including pinch-to-zoom via `enablePinchToZoom` / `onFontSizeChange`), platform-native input capture with inline IME composing overlay & mouse soft-keyboard suppression, selection overlays, `TerminalSearchBar` & multi-row `SearchOverlay`, `OSC 9;4` top progress bar, `DEC Mode 2031` dark/light theme reporting, `OSC 133` prompt mark gutter indicators & viewport navigation (`TerminalPromptActions`), `OSC 22` pointer shapes (`TerminalPointerShape`), hover-only URL underline & pill preview (`showUrlHoverPill`), accessibility semantics & live-region announcements (`enableAccessibilityLiveRegion`), toolbar key bars, automatic DECSCUSR dynamic cursor shape mapping, OSC 10/11/12 live color overrides, cluster-aware `TerminalGlyphCache` LRU, and Kitty Progressive Keyboard + xterm hardware modifier input dispatch.
  - `:terminal-tui`: Low-allocation differential ANSI terminal UI renderer, 24-bit TrueColor, offscreen grid surface (`TuiSurface`) with full UAX #29 grapheme cluster tracking (`extraCluster`, `getGlyphString`), Kitty `U=1` Unicode placeholder (`U+10EEEE`) passthrough, extended underline styles (`UnderlineStyle` / SGR `4:x`), 24-bit underline RGB (SGR `58;2;r;g;b`), overline (SGR `53`), OSC 8 explicit hyperlinks, and raw VT100 / SGR input parser (`TuiInputParser`).
- **Native C-ABI & Zero-Allocation FFI Interop**:
  - Direct C-ABI dynamic and static library exports from `:terminal-core` for non-JVM / non-Compose runtimes.
  - Additive synchronous execution APIs (`processOutputSync`, `resizeSync`, `clearSync`, `resetSync`, `searchSync`).
  - Zero-allocation bulk grid serializer (`packGridToBuffer`) packing cell data into contiguous integers (codepoint, fg RGB, bg RGB, attribute bitmask) for high-throughput FFI consumers (Rust, C, C++).
  - Full protocol parity across C-ABI and Rust FFI (`kmp-terminal-rs` in `demo-rust`), providing `CursorShape`, `UnderlineStyle`, response draining (`drain_response`), Kitty keyboard flags (`kitty_keyboard_flags`), key event encoding (`encode_key_event`), working directory tracking (`working_directory`), exit codes (`last_exit_code`), command execution status (`is_command_running`), semantic output extraction (`extract_last_command_output`), `OSC 9;4` task progress (`progress`), `DEC Mode 2031` dark/light theme reporting (`theme_reporting_enabled`, `report_theme_changed`), `DEC Mode 1016` SGR-Pixels mouse mode (`sgr_pixels_mouse_mode`), `DEC Mode 2048` in-band resize (`in_band_resize_enabled`), `DEC Mode 2033` visibility reporting (`visibility_reporting_enabled`, `is_visible`, `report_visibility_changed`), regex/multi-line search (`search`), grapheme cluster extraction (`cell_grapheme`, `attrs().has_extra_cluster()`), dynamic palette RGB queries (`dynamic_foreground_rgb`, `effective_palette_rgb`), and scrollback soft-wrap flags (`is_scrollback_row_wrapped`).
- **Type-Safe Configuration & Palette System**:
  - `TerminalConfig` & `terminalConfig { ... }` DSL for core engine dimensions, scrollback capacity, OSC 52 security policies, tab stops, and bell behavior.
  - `TerminalPalette`: Pure Kotlin 24-bit RGB color palette models and fast ANSI code resolution (`TerminalColor.toRgbInt`).
  - `TerminalUiConfig` & `terminalUiConfig { ... }` DSL for typography, cursor styles (`BLOCK`, `UNDERLINE`, `BEAM`), gesture controls, key bar layouts, and color themes.
  - Ambient Compose propagation via `LocalTerminalUiConfig`.
- **Reactive State & Attention Events**:
  - `screenState` StateFlow emitting immutable buffer snapshots on change.
  - Reactive shell integration & status flows: `currentWorkingDirectory` (`StateFlow<String?>`), `lastExitCode` (`StateFlow<Int?>`), `isCommandRunning` (`StateFlow<Boolean>`), and `progress` (`StateFlow<TerminalProgress?>` for `OSC 9;4`).
  - Reactive event flows: `attentionEvents` (OSC 9 / OSC 777 desktop notifications), `bellEvents` / `bellCount`, `clipboardEvents` / `clipboardWriteCount`, and `windowTitle`.
- **Semantic Shell Integration & Explicit Hyperlinks**:
  - **OSC 8 Explicit Hyperlinks**: Supports inline explicit URL hyperlinks (`\e]8;[params];<url>\e\` or `\e]8;[params];<url>\a`), populating `TerminalCell.hyperlinkUrl`. `ScreenBuffer.getUrlRanges(row)` and `ScreenBuffer.extractUrl(row, range)` return explicit URLs via `UrlRange.url` without colliding with regex-detected plain-text URLs on the same line, complete with automatic `TerminalRenderer` / `TerminalCanvas` click handling and reflow preservation.
  - **OSC 7 & OSC 9;9 Current Working Directory**: Parses shell working directory URIs (`\e]7;file://hostname/path\a`) with RFC 3986 percent-decoding (including multibyte UTF-8) and Windows Terminal / ConEmu markers (`\e]9;9;"path"\a`), updating `TerminalEmulator.currentWorkingDirectory` silently without triggering desktop notification events.
  - **OSC 133 Semantic Prompt Marks (FTCS)**: Full FinalTerm semantic shell integration (`133;A` prompt start, `133;B` command start, `133;C` output start, `133;D;[exitCode]` command finished). Tracks execution status in `isCommandRunning` and `lastExitCode`, records `PromptMark` boundaries, enables prompt navigation (`findPreviousPromptLine()`, `findNextPromptLine()`, `TerminalPromptActions`, and `Ctrl+Shift+Up`/`Down` in `TerminalRenderer`), and cleanly isolates command output via `TerminalEmulator.extractLastCommandOutput()` and `TerminalScreenState.extractLastCommandOutput()` excluding prompts and typed commands.
- **Text Selection & Clipboard Management**:
  - Multi-line text selection overlay with visual start/end handle indicators.
  - Touch drag-selection with long-press activation, plus desktop mouse direct drag-selection, double-click word selection (`TerminalSelectionLogic.findWordBounds` / `selectWord`), triple-click line selection (`TerminalSelectionLogic.selectLine`), `Shift`+drag bypass during mouse tracking, and `SelectionController.onSelectRange` range callbacks.
  - Plain-text extraction with ANSI sequence stripping and scrollback boundary support.
- **ANSI & Modern Terminal Standards**:
  - 16 standard/bright ANSI colors, 256 indexed colors, 24-bit TrueColor RGB, plus full SGR text attribute rendering (`bold`, `dim`, `italic`, `underline`, `blink`, `reverse`, `strikethrough`, `overline`, `conceal`).
  - **Unicode Grapheme Cluster Support & DEC Mode 2027 (`\e[?2027h` / `\e[?2027l`)**: Full UAX #29 grapheme cluster segmentation and display width calculation via `UnicodeWidth` (`forEachGraphemeCluster`, `clusterWidth`) supporting combining marks, ZWJ emoji sequences, Fitzpatrick skin-tone modifiers, VS15/VS16 width demotion/promotion, regional-indicator flags, and emoji tag sequences. Configurable via `TerminalConfig.graphemeClusteringDefault`, toggleable at runtime with DEC Mode 2027 (and queryable via DECRQM `\e[?2027$p`), stored per-cell in `TerminalCell.extraCluster` (`glyphString()`), cached in `TerminalGlyphCache` cluster LRU, and rendered atomically by `TuiSurface` and `TuiAnsiRenderer`.
  - Cursor movement (`CUU`/`CUD`/`CUF`/`CUB`/`CNL`/`CPL`/`HPA`/`HPR`/`VPR`/`VPB`), programmable tab stops (`HTS`/`TBC`/`CHT`/`CBT` honoring `TerminalConfig.tabStopInterval`), scrolling regions (DECSTBM), alternate screen buffer (`altBuffer` for vim/htop/less without leaking into primary scrollback), and `CSI 3 J` scrollback clearing (`ScreenBuffer.clearScrollback()`).
  - Extended Underline Styles & Colors (SGR 4:x / 21 / 58:2): ITU-T T.416 sub-parameter styled underlines (`4:0` none, `4:1` single, `4:2`/`21` double, `4:3` curly, `4:4` dotted, `4:5` dashed) with 24-bit TrueColor underline coloring (`58:2::r:g:b` / `58:5:c` and reset `59`).
  - Dynamic Cursor Shapes & Blinking (DECSCUSR `\e[ q`): Dynamic cursor shape switching (`CursorShape.BLOCK`, `CursorShape.UNDERLINE`, `CursorShape.BEAM`), configurable blink animation (`TerminalCursorConfig.blink`, `blinkRateMs`, `lockStyle`), and hollow block cursor rendering when unfocused.
  - Synchronized Output (DEC Mode 2026 `\e[?2026h` / `\e[?2026l`): Atomic screen updates eliminating tearing and flickering during high-frequency frame rendering in modern CLI and TUI apps.
  - **Regex, Whole-Word, Multi-Line Wrapped & Non-BMP/Wide Search**: `SearchOptions(ignoreCase, useRegex, wholeWord)`, `validateSearchRegex`, and `SearchState(..., options, regexError)` across `ScreenBuffer.search` and `TerminalEmulator.searchSync` / `search`, paired with `TerminalSearchBar`, `stepSearchMatchIndex`, `executeSearchState`, multi-row wrapped `SearchOverlay(..., cols)`, and `Ctrl+F` / `Cmd+F` / `Ctrl+Shift+F` shortcut interception in `TerminalRenderer`.
  - **Task Progress Reporting (`OSC 9;4`)**: Parses ConEmu / Windows Terminal `OSC 9;4` progress states (`TerminalProgressState`: `NORMAL`, `ERROR`, `INDETERMINATE`, `PAUSED`) into `TerminalProgress`, exposed via `TerminalEmulator.progress` and `TerminalScreenState.progress`, and rendered as a slim 3dp top bar when `TerminalRenderOptimizationConfig.showProgressBar = true`.
  - **Dark/Light Theme Reporting (`DEC Mode 2031` & `CSI ? 996 n`)**: Tracks mode `2031` (`CSI ? 2031 h/l` + `DECRQM`), answers `CSI ? 996 n` DSR queries (`\e[?997;1n` dark / `\e[?997;2n` light), exposes `themeReportingEnabled`, `isDarkTheme`, and `reportThemeChanged(isDark)` on `TerminalEmulator`, and wires `TerminalRenderer.onThemeChanged` to `isSystemInDarkTheme()`.
  - **Visibility Reporting (`DEC Mode 2033` & `CSI ? 998 n`) & In-Band Resize (`DEC Mode 2048`)**: Tracks mode `2033` (`CSI ? 2033 h/l` + `DECRQM`), answers `CSI ? 998 n` DSR queries (`\e[?999;1n` visible / `\e[?999;2n` hidden), exposes `visibilityReportingEnabled`, `isVisible`, `reportVisibilityChanged(visible)`, and `inBandResizeEnabled` on `TerminalEmulator`, and wires `TerminalRenderer(isVisible, onVisibilityChanged)` with automatic `onDispose` hidden notifications.
  - Focus Reporting (DEC Mode 1004 `\e[?1004h` / `\e[?1004l`): Emits `\e[I` on terminal window/input focus gain and `\e[O` on focus loss.
  - Terminal Capabilities & Query Modes: Primary & Secondary Device Attributes (DA1 / DA2 `\e[>c`), Device Status Reports (`DSR 5`/`6`), Terminal Version reporting (XTVERSION `\e[>0q` -> `TerminalEmulator.TERMINAL_VERSION`), Soft Reset (`DECSTR`), and DEC Request Mode (DECRQM `\e[?<mode>$p`).
  - SGR Mouse Tracking (`1006`), SGR-Pixels (`1016`), All-Motion Hover (`1003`), and legacy xterm mouse tracking via `PointerMouseEvent` (optional `pixelX`/`pixelY`) and `MouseButton` (`LEFT`, `MIDDLE`, `RIGHT`, `NONE`) with `encode(sgrMode, sgrPixelsMode)` supporting press, release, drag, unpressed hover motion, wheel, and Shift/Alt/Ctrl modifiers.
  - Bracketed paste sanitization (`TerminalEmulator.formatPaste`) stripping embedded paste-terminator escape sequences, plus OSC 52 clipboard integration with configurable security policies (`ASK`, `ALWAYS_ALLOW`, `ALWAYS_DENY`).
  - Independent deep state cloning (`TerminalEmulator.copy()`) for headless sessions and speculative execution (e.g. Mosh).
  - Soft-wrap row querying (`ScreenBuffer.isRowWrapped(row)`), preserved across compact Struct-of-Arrays (SoA) scrollback rows (`LazyScrollbackList`) and `packGridToBuffer` / `packViewportCells`.
  - Version-gated `ScreenBuffer.promptMarksVersion` caching and zero-allocation primitive cell storage (`IntArray` codepoints, raw colors, packed attributes, and lazy sparse side-tables for underline colors, Kitty placeholders, and OSC 8 hyperlinks).
- **OSC Dynamic Color Overrides & DCS Queries**:
  - **OSC 4 / 10 / 11 / 12 Color Queries & Overrides**: Dynamic query and override of foreground (`OSC 10`), background (`OSC 11`), cursor (`OSC 12`), and 256-color palette slots (`OSC 4 ; <idx>`) using X11 color specifications (`#RGB`, `#RRGGBB`, `#RRRRGGGGBBBB`, and `rgb:r/g/b`, `rgb:rr/gg/bb`, `rgb:rrrr/gggg/bbbb`), formatting 16-bit RGB query responses (`\e]10;rgb:rrrr/gggg/bbbb\e\`).
  - **OSC 104 / 110 / 111 / 112 Color Resets**: Restores original palette definitions dynamically for indexed colors (`OSC 104 [; <idx>]`), foreground (`OSC 110`), background (`OSC 111`), and cursor (`OSC 112`).
  - **DCS Capability Negotiation (XTGETTCAP `DCS + q`)**: Terminal capability query support returning hex-encoded key-value pairs for `TN` (`xterm-256color`), `Co` (`256`), `RGB`/`Tc` (TrueColor), `Smulx` (styled underlines), `Setulc` (underline color), `Sync` (synchronized output), and `Ms` (OSC 52 clipboard).
  - **DCS Request Status String (DECRQSS `DCS $ q`)**: Reports active terminal modes and graphic renditions (`m`), 1-indexed scrolling margins (`r`), and active cursor shape (` q`).
- **Kitty Graphics Protocol, DEC Sixel & Unicode Placeholders**:
  - Full APC control sequence handling (`\e_G...;\e\`) for inline images with hardware-accelerated canvas rendering.
  - **DEC Sixel Graphics (`DCS P1;P2;P3 q <data> ST`)**: Pure-KMP two-pass `SixelDecoder` (`DecodedSixelImage`) supporting RGB/HLS color registers, repeat counts (`!`), raster attributes (`"`), and transparent background selection (`P2 = 1`), configurable via `TerminalConfig.sixelGraphicsEnabled`.
  - Protocol formats: 24-bit RGB (`f=24`), 32-bit RGBA (`f=32`), and pure KMP zero-dependency PNG (`f=100`).
  - Compression: Pure Kotlin RFC 1950/1951 Deflate/zlib decompressor (`o=z`) supporting single-chunk and multi-chunk (`m=1`/`m=0`) transfers.
  - Control commands: Transmit (`a=t`), Transmit & Display (`a=T`), Place (`a=p`), Animation Frame (`a=f` with in-place edits), Animation Control (`a=a`), Compose (`a=c`), Delete (`a=d`, including `d=r` ID range and `d=q` quiet/range options), and Query (`a=q` including Kitty 0.50.0 feature queries `a=q,e=<action>` for full `tgk` (Terminal Graphics Kit) compatibility), with full unsigned 32-bit image ID support, `N=1` transient usage hints (`TerminalImage.isTransient`), and pixel-exact 1:1 / aspect-preserving placement rendering (`explicitCols`, `explicitRows`).
  - **Animated Images & Relative Placements**: Supports frame composition (`TerminalImageFrame`, `KittyAnimationState`: `STOPPED`, `LOADING`, `RUNNING`, loop counts) and relative parent/child cell offsets (`P=`, `Q=`, `H=`, `V=` in `TerminalImagePlacement`) with cycle detection.
  - **Unicode Placeholders & TUI `U=1` Passthrough**: `U=1`, `U+10EEEE` using the canonical 297-diacritic encoding table for seamless scrolling and reflow inside `tmux`, `zellij`, and `:terminal-tui` surfaces/renderers.
  - Layering and z-index ordering: 3-pass draw loop respecting negative, background, text, and overlay z-indices.
  - Safety & Geometry: Configurable `maxImageMemoryBytes` with automatic transient-first (`N=1`) then FIFO texture eviction, inflation bomb protection, and subpixel cell geometry via `setCellDimensionsPx`.
- **Kitty Progressive Keyboard Protocol**:
  - Full negotiation and flag stack management (`CSI > <flags> u` push, `CSI < <count> u` pop, `CSI = <flags> ; <mode> u` set, `CSI ? u` query).
  - Progressive enhancement flags: `DISAMBIGUATE_ESCAPE_CODES` (1), `REPORT_EVENT_TYPES` (2), `REPORT_ALTERNATE_KEYS` (4), `REPORT_ALL_KEYS_AS_ESCAPE_CODES` (8), and `REPORT_ASSOCIATED_TEXT` (16).
  - 16-deep LIFO flag stack with automatic oldest eviction on overflow, independent stack isolation across primary and alternate screens (`?1049h` / `?1049l`), and reset synchronization on RIS (`\ec`) and `resetSync()`.
  - Disambiguation from legacy `SCORC` (`\e[u` cursor restore).
  - Key event encoding: `KittyKeyboardProtocol.encodeKeyEvent(...)` and `TerminalEmulator.encodeKeyEvent(...)` with modifiers, event types (`PRESS`, `REPEAT`, `RELEASE`), shifted codepoints, and associated text.
  - UI input dispatch: `:terminal-ui` `applyModifierToChar` and `handleHardwareKeyEvent` accept `kittyKeyboardFlags` to transparently emit unambiguous escape codes (`\e[<code-point>;<modifiers>u`).
  - TUI integration: `:terminal-tui` `TuiInputParser` parses `CSI u` sequences and functional keys with `:<eventType>` sub-parameters, and encodes keys using `toAnsiSequence(..., kittyKeyboardFlags = flags)`.
- **Mobile & Desktop Responsive Features**:
  - Soft keyboard modifier toggle integration (Ctrl, Alt, Shift states), inline IME composing overlay at the active cursor cell, and `suppressSoftKeyboardForMouse` focus-only routing so mouse clicks focus without popping up on-screen keyboards.
  - Pinch-to-zoom font scaling via `TerminalGestureConfig.enablePinchToZoom` (multi-touch pinch and `Ctrl`+wheel) paired with `TerminalRenderer(..., onFontSizeChange = ...)`.
  - Desktop mouse ergonomics: `enableMouseDirectSelection`, `mouseWheelLinesPerStep` wheel forwarding, `Ctrl`+wheel zoom passthrough, right/middle-click parent bubbling when tracking is off, `OSC 22` pointer shape control (`TerminalPointerShape`), and hover-only URL underlines with floating pill preview (`TerminalRenderOptimizationConfig.showUrlHoverPill`) and `PointerIcon.Hand` / `PointerIcon.Text` cursor transitions.
  - Accessibility semantics: Screen-reader cell/viewport metadata and optional live-region output announcements controlled by `TerminalRenderOptimizationConfig.enableAccessibilityLiveRegion`.
  - Enhanced hardware keyboard handling: xterm modifier sequences (`computeXtermModifierParam`, `encodeModifiedArrowKey`, `encodeModifiedSpecialKey`) for Ctrl/Alt+Arrow, F1–F12, Home/End/Insert/Delete/PageUp/PageDown, `Ctrl+Space`/`Ctrl+2` (`NUL`), `Alt+A..Z`/`Alt+0..9`, `Shift+Tab` (`\e[Z`), and `Alt+Tab`.
  - Monospace cell measurement memoized across recompositions with sub-pixel precision to eliminate column drift.
  - Modular low-allocation rendering pipeline (`TerminalGlyphCache`, `TerminalStyleCache`, `TerminalBatchRenderer`, `BoxDrawingRenderer`, `KittyGraphicsRenderer`, `TerminalPointerInput`) with crisp vector rendering for Box Drawing (`U+2500–U+257F`), Block Elements (`U+2580–U+259F`), Braille Patterns (`U+2800–U+28FF`), and Powerline glyphs (`U+E0B0–U+E0B3`).
  - Touch-scroll disambiguation (`touchScrollSendsWheelOnly`) to send mouse wheel events on mobile drag gestures in tmux and vim.
- **Multiplatform Target Support**:
  - WebAssembly (`wasmJs`)
  - Desktop (`jvm`)
  - Android (`androidMain`)
  - iOS (`iosArm64`, `iosSimulatorArm64`)
  - macOS (`macosArm64`)
  - Linux (`linuxX64`, `linuxArm64`)
  - Windows (`mingwX64`)
  - Native C-ABI / FFI (`linuxX64`, `linuxArm64`, `macosArm64`, `mingwX64`) via `libterminal_core`

---

## Project Structure

```
kmp-terminal/
├── terminal-core/       # Pure Kotlin Multiplatform emulation engine & screen buffer (Zero UI dependencies)
├── terminal-ui/         # Compose Multiplatform canvas renderer & UI components
├── terminal-tui/        # Terminal User Interface (TUI) differential renderer & raw input parser
├── demo-mobile/         # Android & iOS Compose Multiplatform mobile showcase
├── demo-web/            # WebAssembly (wasmJs) interactive demo & JS bridge (deployed to GitHub Pages)
├── demo-jvm/            # JVM Desktop Compose demo (macOS, Linux, Windows)
├── demo-vite/           # Vite + TypeScript web application integrating Wasm terminal
├── demo-html/           # Vanilla HTML/JS zero-framework integration demo
├── demo-rust/           # Safe Rust FFI wrapper crate & CLI demo linking libterminal_core
└── npm-package/         # NPM package bundle (@JohNan/kmp-terminal)
```

---

## Installation

Add the dependencies to your multiplatform `build.gradle.kts`:

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            // Core ANSI engine, scrollback buffer, and text selection (zero UI dependencies)
            implementation("io.github.johnan:terminal-core:1.3.0")

            // Optional: Compose Multiplatform canvas renderer & gestures
            implementation("io.github.johnan:terminal-ui:1.3.0")

            // Optional: Terminal User Interface (TUI) differential renderer & raw input engine
            implementation("io.github.johnan:terminal-tui:1.3.0")
        }
    }
}
```

---

## Usage Guide

### 1. Core Engine Setup (`terminal-core`)

Create a `TerminalEmulator` instance with default or DSL-configured parameters:

```kotlin
import com.johnan.terminal.core.BellBehavior
import com.johnan.terminal.core.Osc52Policy
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.terminalConfig

// DSL configuration
val config = terminalConfig {
    initialRows = 24
    initialCols = 80
    maxScrollback = 2000
    osc52Policy = Osc52Policy.ALWAYS_ALLOW
    bellBehavior = BellBehavior.VISUAL
    kittyGraphicsEnabled = true
    sixelGraphicsEnabled = true
    maxImageMemoryBytes = 32 * 1024 * 1024 // 32MB LRU image cache
}

val emulator = TerminalEmulator(
    config = config,
    onTerminalResponse = { response ->
        // Send terminal response back to PTY / SSH stream (e.g. CPR, DA1, mouse events)
    }
)

// Process incoming ANSI byte streams
emulator.processOutput("Hello \u001B[32mGreen\u001B[0m World!\r\n")
```

### 2. UI Rendering with Compose Multiplatform (`terminal-ui`)

Render the terminal screen state using `TerminalRenderer`:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.ui.TerminalCursorStyle
import com.johnan.terminal.ui.TerminalRenderer
import com.johnan.terminal.ui.terminalUiConfig

@Composable
fun TerminalScreen(emulator: TerminalEmulator) {
    val terminalState by emulator.screenState.collectAsState()

    val uiConfig = terminalUiConfig {
        typography {
            fontSize = 15.sp
            letterSpacing = 0.sp
        }
        cursor {
            style = TerminalCursorStyle.BEAM // BLOCK, UNDERLINE, or BEAM
            blink = true
            overrideColor = Color(0xFF00FFCC)
        }
        gestures {
            enableTouchToFocus = true
            enableSelection = true
            wheelScrollMultiplier = 1.5f
            touchScrollSendsWheelOnly = true // Opt-in wheel-only touch scrolling for tmux/vim
            enableMouseDirectSelection = true // Immediate mouse drag, double-click word, triple-click line
            suppressSoftKeyboardForMouse = true // Focus via mouse without opening soft keyboard
            mouseWheelLinesPerStep = 3 // Lines per wheel step forwarded when mouse tracking is active
            enablePinchToZoom = true // Multi-touch pinch and Ctrl+wheel font size scaling
        }
        render {
            showPromptMarks = true // 3dp left gutter indicators for OSC 133 semantic prompts
            showProgressBar = true // 3dp top progress indicator for OSC 9;4 progress reporting
            showUrlHoverPill = true // Hover-only URL underline & floating URL preview pill
            enableAccessibilityLiveRegion = true // Announce new terminal output to screen readers
        }
    }

    TerminalRenderer(
        terminalState = terminalState,
        config = uiConfig,
        onInput = { input -> 
            // Forward user keyboard input to PTY / SSH channel
        },
        onArrowKey = { arrow, shift ->
            // Forward arrow navigation
        },
        onFontSizeChange = { newFontSize ->
            // Persist or apply updated font size from pinch-to-zoom / Ctrl+wheel
        },
        onTerminalResize = { cols, rows ->
            // Resize emulator to match measured viewport columns and rows
        },
        onCellMeasured = { widthPx, heightPx ->
            emulator.setCellDimensionsPx(widthPx.toInt(), heightPx.toInt())
        },
        onLog = { msg -> println("[TerminalLog] $msg") },
        modifier = Modifier.fillMaxSize()
    )
}
```

#### Automatic Protocol Visual Synchronization
- **Dynamic Cursor Shapes (`DECSCUSR`)**: `TerminalRenderer` automatically maps `terminalState.cursorShape` (`CursorShape.BLOCK`, `UNDERLINE`, `BEAM`) to `TerminalCursorStyle` unless explicitly overridden by `config.cursor.style`.
- **Dynamic Color Overrides (`OSC 10/11/12`)**: Live background (`terminalState.dynamicBackgroundRgb`) and cursor (`terminalState.dynamicCursorRgb`) colors emitted by shells and utilities are applied directly during canvas rendering.
- **Semantic Prompt Marks (`OSC 133`)**: When `render.showPromptMarks = true` (default), 3dp status bars appear in the left gutter next to command lines (green for `exitCode == 0`, red for non-zero exit codes, cyan while awaiting completion).
- **Task Progress Bar (`OSC 9;4`)**: When `render.showProgressBar = true` (default), `TerminalRenderer` draws a slim 3dp top progress indicator reflecting `terminalState.progress` (`NORMAL`, `ERROR`, `INDETERMINATE`, `PAUSED`).
- **Dark/Light Theme Reporting (`DEC Mode 2031` / `CSI ? 996 n`)**: `TerminalRenderer` observes `isSystemInDarkTheme()` via `onThemeChanged` (and automatically emits `\u001B[?997;1n` / `\u001B[?997;2n` when `terminalState.themeReportingEnabled` is active).

### 3. Text Selection and Copy Mode

Text selection is managed through `TerminalSelection`, `TerminalSelectionLogic`, `SelectionController`, and `SelectionState`:

```kotlin
import com.johnan.terminal.core.TerminalSelection
import com.johnan.terminal.core.TerminalSelectionLogic
import com.johnan.terminal.ui.SelectionController

// Programmatically extract text from a selection
val selection = TerminalSelection(startRow = 0, startCol = 0, endRow = 2, endCol = 40)
val selectedText = selection.extractText(screenBuffer)

// Selection containment check
val isInside = selection.contains(row = 1, col = 10)

// Word and line selection helpers for double-click / triple-click
val rowCells = screenBuffer.getRow(0)
val wordRange = TerminalSelectionLogic.findWordBounds(rowCells, col = 6)
val wordSelection = TerminalSelectionLogic.selectWord(row = 0, col = 6, rowCells = rowCells)
val lineSelection = TerminalSelectionLogic.selectLine(row = 0, cols = 80)

// SelectionController with single-step range selection callback
val selectionController = SelectionController(
    onSelectRange = { startRow, startCol, endRow, endCol ->
        // Update SelectionState.SelectionComplete directly for double/triple-click selection
    },
)
```

### 4. Forking state (`TerminalEmulator.copy()`)

`copy()` returns a fully independent deep copy, including a partially parsed escape or UTF-8 sequence. This lets you
keep one headless emulator per received state (for example Mosh) and apply a diff to a copy of the reference state.
`bellCount`, `clipboardWriteCount` and `lastClipboardWrite` let you diff event-only state between snapshots, and
`ScreenBuffer.isRowWrapped(row)` exposes the soft-wrap flag.

```kotlin
val reference = TerminalEmulator(TerminalConfig(initialRows = 24, initialCols = 80))
reference.processOutput("hello")

val next = reference.copy()           // callbacks are not inherited; pass them if needed
next.processOutput("\u001B[31m world") // diff applied to the copy only

val bellRang = next.bellCount > reference.bellCount
val clipboardChanged = next.clipboardWriteCount > reference.clipboardWriteCount
val firstRowWraps = next.getScreenBuffer().isRowWrapped(0)
```

### 5. Native C-ABI & Rust FFI Integration (`terminal-core` / `demo-rust`)

`:terminal-core` exports a flat C-ABI allowing native runtimes (Rust, C, C++) to drive the terminal emulator without JVM overhead. The `demo-rust` crate (`kmp-terminal-rs`) provides safe, idiomatic Rust RAII bindings, zero-allocation bulk grid reading, and full protocol parity:

```rust
use kmp_terminal_rs::{
    CursorShape, PackedCell, Palette, SearchOptions, Terminal,
};

fn main() {
    // Instantiate terminal emulator via C-ABI (rows, cols)
    let mut term = Terminal::new(24, 80);

    // Process ANSI byte stream synchronously
    term.process_str(
        "\x1b]133;A\x1b\\\x1b]7;file://localhost/home/user\x1b\\prompt$ \
         \x1b]133;B\x1b\\cargo build\r\n\x1b]133;C\x1b\\Compiling cafe\u{0301}...\r\n\
         \x1b]133;D;0\x1b\\\x1b]9;4;1;75\x1b\\\x1b[?2031h",
    );

    // Inspect semantic shell integration state & OSC 9;4 progress
    println!("Working directory: {:?}", term.working_directory());
    println!("Command running: {}", term.is_command_running());
    println!("Last exit code: {:?}", term.last_exit_code());
    println!("Last command output: {:?}", term.extract_last_command_output());
    println!("Task progress: {:?}", term.progress());

    // DEC Mode 2031 dark/light theme reporting & response draining
    if term.theme_reporting_enabled() {
        let _ = term.report_theme_changed(false);
    }
    if let Some(resp) = term.drain_response() {
        println!("Terminal response: {:?}", resp);
    }

    // Query active cursor shape, Kitty keyboard flags, and dynamic/effective RGB colors
    let _cursor_shape: CursorShape = term.cursor_shape();
    let _kitty_flags = term.kitty_keyboard_flags();
    let _dyn_fg = term.dynamic_foreground_rgb();
    let _eff_red = term.effective_palette_rgb(1, Palette::Default);
    let _wrapped = term.is_scrollback_row_wrapped(0);

    // Regex & multi-line search across scrollback and viewport
    let matches = term.search(
        "Compiling.*",
        SearchOptions {
            ignore_case: false,
            use_regex: true,
            whole_word: false,
        },
    );
    println!("Search matches: {:?}", matches);

    // Encode key events using Kitty progressive keyboard protocol
    let _encoded_key = term.encode_key_event(b'a' as i32, 0, 1);

    // Zero-allocation bulk grid reading into pre-allocated buffer
    let total = (term.rows() * term.cols()) as usize;
    let mut cells = vec![PackedCell::default(); total];
    let count = term.read_grid_into(&mut cells, Palette::Default);

    let cols = term.cols().max(1);
    for (idx, cell) in cells[..count].iter().enumerate() {
        if cell.codepoint != 0 && cell.codepoint != 32 {
            let row = idx as i32 / cols;
            let col = idx as i32 % cols;
            let glyph = if cell.attrs().has_extra_cluster() {
                term.cell_grapheme(row, col)
            } else {
                cell.glyph()
            };
            println!(
                "Cell ({},{}): glyph='{}', fg={:06x}, bg={:06x}, underline={:?}, overline={}",
                row,
                col,
                glyph,
                cell.fg_rgb,
                cell.bg_rgb,
                cell.attrs().underline_style(),
                cell.attrs().overline()
            );
        }
    }
}
```

### 6. TUI Differential Rendering & Raw Input (`terminal-tui`)

Build native command-line interfaces and terminal applications using `TuiSurface` and `TuiAnsiRenderer`:

```kotlin
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.tui.TuiAnsiRenderer
import com.johnan.terminal.tui.TuiCellStyle
import com.johnan.terminal.tui.TuiInputParser
import com.johnan.terminal.tui.TuiSurface
import com.johnan.terminal.tui.createPlatformTerminalIo

val io = createPlatformTerminalIo()
io.enterRawTuiMode()
try {
    val size = io.getTerminalSize()
    val surface = TuiSurface(rows = size.rows, cols = size.cols)
    val renderer = TuiAnsiRenderer()
    val parser = TuiInputParser()

    // Draw borders, titles, and text
    surface.drawBox(row = 0, col = 0, height = size.rows, width = size.cols, title = "Console", borderFgRgb = 0x88C0D0, bgRgb = 0x2E3440)
    surface.drawText(row = 2, col = 4, text = "Ready.", fgRgb = 0xECEFF4, bgRgb = 0x2E3440)

    // Set cell with styled underline (SGR 4:3), RGB underline color (SGR 58;2;r;g;b), overline (SGR 53), and OSC 8 hyperlink
    val styledAttr = TuiCellStyle.withUnderlineStyle(
        TuiCellStyle.BOLD or TuiCellStyle.OVERLINE,
        UnderlineStyle.CURLY,
    )
    surface.setCell(
        row = 3,
        col = 4,
        char = '🔗',
        fgRgb = 0x88C0D0,
        bgRgb = 0x2E3440,
        style = styledAttr,
        underlineRgb = 0xBF616A,
        hyperlinkUrl = "https://github.com/JohNan/kmp-terminal-emulator",
    )

    // Atomically render differential updates to stdout
    io.writeStdout(renderer.render(surface))
} finally {
    io.exitRawTuiMode()
}
```

### 7. Semantic Shell Integration & Hyperlinks

Inspect current working directory, command execution status, prompt marks, and OSC 8 hyperlinks:

```kotlin
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.johnan.terminal.core.PromptMarkType
import com.johnan.terminal.core.ScreenBuffer

// Reactive shell state flows
val cwd by emulator.currentWorkingDirectory.collectAsState()
val isRunning by emulator.isCommandRunning.collectAsState()
val exitCode by emulator.lastExitCode.collectAsState()

// Navigate between semantic prompt marks (FTCS OSC 133;A)
val prevPromptLine = emulator.findPreviousPromptLine()
val nextPromptLine = emulator.findNextPromptLine()

// Cleanly copy output of the last executed command (without prompt or command line)
val lastCommandOutput = emulator.extractLastCommandOutput()

// Query explicit hyperlinks (OSC 8) and plain-text URLs on any terminal row
val row = emulator.screenState.value.rows[0]
val urlRanges = ScreenBuffer.getUrlRanges(row)
for (range in urlRanges) {
    val resolvedUrl = ScreenBuffer.extractUrl(row, range)
    val isExplicitOsc8 = range.url != null // true for OSC 8 hyperlinks, null for regex matches
}
```

### 8. Kitty Progressive Keyboard Protocol (`terminal-core`, `terminal-tui` & `terminal-ui`)

Applications query or configure enhanced keyboard modes using Kitty protocol CSI sequences. Active flags are published in `kittyKeyboardFlags`, and key events can be encoded, parsed, or dispatched through Compose with full fidelity:

```kotlin
import com.johnan.terminal.core.KeyEventType
import com.johnan.terminal.core.KittyKeyboardProtocol
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.tui.TuiEvent
import com.johnan.terminal.tui.TuiInputParser
import com.johnan.terminal.tui.TuiKey
import com.johnan.terminal.ui.applyModifierToChar
import com.johnan.terminal.ui.handleHardwareKeyEvent

// Inspect active keyboard enhancement flags
val activeFlags = emulator.kittyKeyboardFlags
val screenFlags = emulator.screenState.value.kittyKeyboardFlags

// Encode key events using active emulator flags
val escSeq = emulator.encodeKeyEvent(codepoint = 27) // "\u001B[27u" when DISAMBIGUATE_ESCAPE_CODES is active
val ctrlASeq = emulator.encodeKeyEvent(
    codepoint = 'a'.code,
    modifiers = KittyKeyboardProtocol.MODIFIER_CTRL,
    eventType = KeyEventType.REPEAT,
) // "\u001B[97;5:2u" with REPORT_EVENT_TYPES

// Parse CSI u sequences and functional keys in TUI apps (:terminal-tui)
val parser = TuiInputParser()
val events = parser.parse("\u001b[97;5u".encodeToByteArray())
// -> TuiEvent.Key(key = TuiKey.CHAR, char = 'a', ctrl = true, eventType = 1)

// Encode TuiEvent keys to ANSI sequences matching active flags
val outSeq = parser.toAnsiSequence(
    event = TuiEvent.Key(key = TuiKey.ESCAPE),
    kittyKeyboardFlags = activeFlags,
)

// Compose UI soft-modifier and hardware key integration (:terminal-ui)
val modifiedChar = applyModifierToChar('a', modifierState, kittyKeyboardFlags = activeFlags)
// -> "\u001B[97;5u" under DISAMBIGUATE_ESCAPE_CODES

handleHardwareKeyEvent(
    keyEvent = hardwareKeyEvent,
    onInput = { input -> /* send to PTY */ },
    onArrowKey = { arrow, shift -> /* handle arrow */ },
    kittyKeyboardFlags = activeFlags,
)
```

### 9. Dynamic Color Queries & DCS Capability Negotiation

Applications query terminal capabilities via XTGETTCAP / DECRQSS and dynamically query or override theme colors via OSC sequences:

```kotlin
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalPalette

val emulator = TerminalEmulator()

// Inspect dynamic color overrides (null if default palette is in use)
val fgOverride = emulator.dynamicForegroundRgb
val bgOverride = emulator.dynamicBackgroundRgb
val cursorOverride = emulator.dynamicCursorRgb
val paletteColor1 = emulator.getDynamicPaletteColor(1)

// Query effective colors (resolving dynamic override or falling back to palette)
val effectiveFg = emulator.getEffectiveForegroundRgb(TerminalPalette.DEFAULT)
val effectiveBg = emulator.getEffectiveBackgroundRgb(TerminalPalette.DEFAULT)
val effectiveCursor = emulator.getEffectiveCursorRgb(TerminalPalette.DEFAULT)
val effectiveRed = emulator.getEffectivePaletteRgb(1, TerminalPalette.DEFAULT)

// Reactive updates published to screenState
val state = emulator.screenState.value
val screenFg = state.dynamicForegroundRgb
val screenBg = state.dynamicBackgroundRgb
val screenCursor = state.dynamicCursorRgb
```

### 10. Desktop Mouse Tracking & Hardware Keyboard Input

`TerminalRenderer` and `TerminalCanvas` provide native desktop mouse ergonomics alongside multi-button SGR/X10 pointer tracking and xterm-compatible hardware keyboard encoding:

```kotlin
import com.johnan.terminal.core.ArrowDirection
import com.johnan.terminal.core.MouseButton
import com.johnan.terminal.core.MouseEvent
import com.johnan.terminal.core.PointerMouseEvent
import com.johnan.terminal.ui.TerminalRenderer
import com.johnan.terminal.ui.computeXtermModifierParam
import com.johnan.terminal.ui.encodeModifiedArrowKey
import com.johnan.terminal.ui.encodeModifiedSpecialKey

// Encode multi-button / modified mouse events
val rightClickSeq = PointerMouseEvent(
    type = MouseEvent.Press,
    button = MouseButton.RIGHT,
    row = 4,
    col = 12,
    ctrlPressed = true,
).encode(sgrMode = true) // "\u001B[<18;13;5M"

// Receive full-fidelity mouse events in TerminalRenderer (defaults to SGR/X10 encoding -> onInput)
TerminalRenderer(
    terminalState = terminalState,
    onInput = { seq -> /* send to PTY */ },
    onArrowKey = { dir, shift -> /* DECCKM arrow key */ },
    onLog = {},
    onPointerMouseEvent = { event ->
        event.encode(terminalState.sgrMouseModeEnabled)?.let(::sendToPty)
    },
)

// Hardware keyboard xterm modifier encoding
val modParam = computeXtermModifierParam(isShift = true, isAlt = false, isCtrl = true) // 6
val ctrlShiftRight = encodeModifiedArrowKey(ArrowDirection.RIGHT, isShift = true, isAlt = false, isCtrl = true)
// -> "\u001B[1;6C"
val ctrlHome = encodeModifiedSpecialKey(baseEscapeCode = "H", isTildeSequence = false, modifierParam = 5)
// -> "\u001B[1;5H"
```

### 11. Unicode Grapheme Clusters & DEC Mode 2027

Configure default grapheme clustering in `TerminalConfig`, toggle at runtime via DEC Mode 2027, measure clusters with `UnicodeWidth`, and render multi-codepoint glyphs seamlessly in both `:terminal-core` and `:terminal-tui`:

```kotlin
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.UnicodeWidth
import com.johnan.terminal.core.terminalConfig
import com.johnan.terminal.tui.TuiAnsiRenderer
import com.johnan.terminal.tui.TuiSurface

val emulator = TerminalEmulator(
    config = terminalConfig {
        initialRows = 24
        initialCols = 80
        graphemeClusteringDefault = true
    },
)

// Combining accents, ZWJ emoji, skin-tone modifiers, VS15/VS16, regional flags, and tag sequences
emulator.processOutputSync("cafe\u0301 \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66 \uD83C\uDDF8\uD83C\uDDEA")
val state = emulator.screenState.value
val accentedCell = state.rows[0][3] // extraCluster = "\u0301", glyphString() = "e\u0301"

// Runtime toggling via DEC Mode 2027 (queryable via DECRQM \u001B[?2027$p)
emulator.processOutputSync("\u001B[?2027l") // Disable grapheme clustering
val clusteringActive = emulator.graphemeClusteringEnabled // false

// Measure cluster column width directly
val cols = UnicodeWidth.clusterWidth("\uD83D\uDC4D\uD83C\uDFFD") // 2

// Render & extract grapheme clusters in TuiSurface / TuiAnsiRenderer
val surface = TuiSurface(rows = 2, cols = 16)
surface.drawText(0, 0, "cafe\u0301 \u26A0\uFE0F", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
val glyph = surface.getGlyphString(0, 3) // "e\u0301"
val ansiFrame = TuiAnsiRenderer().render(surface)
```

### 12. Regex, Whole-Word & Multi-Line Search (`terminal-core` & `terminal-ui`)

Search visible rows and scrollback across soft-wrapped lines and non-BMP/wide glyphs with `SearchOptions`, validate regex patterns with `validateSearchRegex`, and wire `TerminalSearchBar` + `SearchOverlay` into `TerminalRenderer` (with built-in `Ctrl+F` / `Cmd+F` / `Ctrl+Shift+F` shortcut interception):

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.johnan.terminal.core.SearchOptions
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.validateSearchRegex
import com.johnan.terminal.ui.SearchOverlay
import com.johnan.terminal.ui.TerminalRenderer
import com.johnan.terminal.ui.TerminalSearchBar
import com.johnan.terminal.ui.executeSearchState
import com.johnan.terminal.ui.stepSearchMatchIndex

@Composable
fun SearchableTerminal(emulator: TerminalEmulator) {
    val terminalState by emulator.screenState.collectAsState()
    var searchState by remember { mutableStateOf(SearchState()) }

    val options = SearchOptions(ignoreCase = true, useRegex = true, wholeWord = false)
    val syntaxError = validateSearchRegex("error:\\s+\\d+") // null when valid

    Column(modifier = Modifier.fillMaxSize()) {
        if (searchState.isVisible) {
            TerminalSearchBar(
                searchState = searchState,
                onQueryChange = { query ->
                    searchState = executeSearchState(
                        current = searchState,
                        query = query,
                        options = searchState.options,
                        search = { q, opts -> emulator.searchSync(q, opts) },
                    )
                },
                onOptionsChange = { newOptions ->
                    searchState = executeSearchState(
                        current = searchState,
                        query = searchState.query,
                        options = newOptions,
                        search = { q, opts -> emulator.searchSync(q, opts) },
                    )
                },
                onNextMatch = {
                    searchState = searchState.copy(
                        currentMatchIndex = stepSearchMatchIndex(
                            currentIndex = searchState.currentMatchIndex,
                            matchCount = searchState.matches.size,
                            forward = true,
                        ),
                    )
                },
                onPreviousMatch = {
                    searchState = searchState.copy(
                        currentMatchIndex = stepSearchMatchIndex(
                            currentIndex = searchState.currentMatchIndex,
                            matchCount = searchState.matches.size,
                            forward = false,
                        ),
                    )
                },
                onClose = { searchState = searchState.copy(isVisible = false) },
            )
        }

        TerminalRenderer(
            terminalState = terminalState,
            searchState = searchState,
            onSearch = { query, opts -> emulator.searchSync(query, opts) },
            onSearchStateChange = { searchState = it },
            onSearchOpen = { searchState = searchState.copy(isVisible = true) },
            onInput = { /* send to PTY */ },
            onArrowKey = { _, _ -> },
            onLog = {},
            modifier = Modifier.weight(1f).fillMaxSize(),
        )
    }
}
```

> [!NOTE]
> `SearchOverlay(..., cols = terminalState.cols)` splits multi-row wrapped matches across line boundaries automatically. `emulator.search(query, options)` is also available as a `suspend` companion to `searchSync(query, options)`.

### 13. Task Progress Reporting (`OSC 9;4`)

Applications and build tools emit `OSC 9;4;<state>;<progress>` sequences to report task progress (`NORMAL`, `ERROR`, `INDETERMINATE`, `PAUSED`). `TerminalEmulator.progress` and `TerminalScreenState.progress` publish `TerminalProgress?`, and `TerminalRenderer` displays a slim 3dp top progress indicator when `showProgressBar = true` (default):

```kotlin
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.johnan.terminal.core.TerminalProgressState
import com.johnan.terminal.ui.terminalUiConfig

// Observe progress reactively in Compose or Kotlin
val progress by emulator.progress.collectAsState()
when (progress?.state) {
    TerminalProgressState.NORMAL -> println("Progress: ${progress?.progress}%")
    TerminalProgressState.ERROR -> println("Error at ${progress?.progress}%")
    TerminalProgressState.INDETERMINATE -> println("Working...")
    TerminalProgressState.PAUSED -> println("Paused at ${progress?.progress}%")
    null -> println("No active progress bar")
}

// Configure the built-in 3dp top indicator in TerminalRenderer
val uiConfig = terminalUiConfig {
    render {
        showProgressBar = true // Set false to hide the built-in top indicator
    }
}
```

### 14. Dark/Light Theme Reporting (`DEC Mode 2031` & `CSI ? 996 n`)

Modern CLI tools (`neovim`, `fish`, `delta`) query and subscribe to OS color scheme changes via `CSI ? 996 n` and DEC Mode `2031` (`\u001B[?2031h` / `\u001B[?2031l`, queryable via DECRQM):

```kotlin
// Core emulator theme state and notification helper
emulator.processOutputSync("\u001B[?2031h") // Enable runtime theme change reporting
val enabled = emulator.themeReportingEnabled // true (also in terminalState.themeReportingEnabled)
val isDark = emulator.isDarkTheme

// Returns "\u001B[?997;1n" (dark) or "\u001B[?997;2n" (light) when themeReportingEnabled is true
val notification = emulator.reportThemeChanged(isDark = true)
notification?.let { response -> /* forward to PTY */ }

// Compose integration: TerminalRenderer tracks isSystemInDarkTheme()
TerminalRenderer(
    terminalState = terminalState,
    onThemeChanged = { systemIsDark ->
        emulator.reportThemeChanged(systemIsDark)?.let { /* forward to PTY */ }
    }, // When omitted and terminalState.themeReportingEnabled is true, emits \e[?997;1n / 2n via onInput
    onInput = { /* send to PTY */ },
    onArrowKey = { _, _ -> },
    onLog = {},
)
```

### 15. OSC 133 Viewport Prompt Navigation & Copy Last Output

Navigate between `OSC 133` prompt marks in the Compose viewport with `Ctrl+Shift+Up` / `Ctrl+Shift+Down` or programmatic `TerminalPromptActions`, and copy the most recent command output directly from `TerminalScreenState`:

```kotlin
import com.johnan.terminal.ui.TerminalPromptActions
import com.johnan.terminal.ui.TerminalRenderer

var promptActions: TerminalPromptActions? = null

// Extract last command output directly from any immutable TerminalScreenState snapshot
val lastOutput: String? = terminalState.extractLastCommandOutput()

TerminalRenderer(
    terminalState = terminalState,
    onCopyLastCommandOutput = { outputText ->
        // Copy extracted command output to platform clipboard
    },
    onPromptActionsAvailable = { actions ->
        promptActions = actions
        // actions.jumpToPreviousPrompt()
        // actions.jumpToNextPrompt()
        // actions.copyLastCommandOutput()
    },
    onInput = { /* send to PTY */ },
    onArrowKey = { _, _ -> },
    onLog = {},
)
```

Lower-level helpers (`findPreviousPromptLine`, `findNextPromptLine`, `currentViewportTopLine`, `calculatePromptScrollTargetPx`, `resolveTerminalShortcut`, and `TerminalShortcut`) are also exposed in `:terminal-ui` for custom keybindings and toolbars.

### 16. DEC Sixel Graphics, Kitty Animations & Relative Placements, and TUI `U=1` Passthrough

`:terminal-core`, `:terminal-ui`, and `:terminal-tui` support inline DEC Sixel raster images, animated Kitty graphics frames, relative parent/child placements, and TUI `U=1` Unicode placeholder passthrough:

```kotlin
import com.johnan.terminal.core.KittyAnimationState
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.terminalConfig

val emulator = TerminalEmulator(
    config = terminalConfig {
        initialRows = 24
        initialCols = 80
        kittyGraphicsEnabled = true
        sixelGraphicsEnabled = true
    },
)

// Render an inline DEC Sixel raster image (DCS 0;1;0q ... ST)
emulator.processOutputSync("\u001BP0;1;0q\"1;1;24;12#1;2;20;85;45!24~-!24~\u001B\\")

// Inspect Kitty animation playback state & relative placement offsets
val state = emulator.screenState.value
val animatedImg = state.images.values.firstOrNull { it.animationState == KittyAnimationState.RUNNING }
val childPlacement = state.imagePlacements.firstOrNull { it.parentImageId != 0 }
```

In `:terminal-tui`, `TuiSurface` and `TuiAnsiRenderer` preserve `U=1` Kitty Unicode placeholders (`U+10EEEE`) and combining-diacritic cell metadata across differential frame updates.

### 17. OSC 22 Pointer Shapes, Pinch-to-Zoom, Hover-Only URL Pill, IME Composing & Accessibility

- **OSC 22 Pointer Shapes (`TerminalPointerShape`)**: Shells and TUI apps can emit `\u001B]22;pointer\u001B\\` (set), `\u001B]22;>wait\u001B\\` (push), `\u001B]22;<\u001B\\` (pop), `\u001B]22;?pointer\u001B\\` (query), or `\u001B]22;default\u001B\\` (reset). Active shape is published in `TerminalEmulator.pointerShape` and `TerminalScreenState.pointerShape` and mapped to Compose `PointerIcon` in `TerminalCanvas`.
- **Hover-Only URL Underlines & Pill (`showUrlHoverPill`)**: When `TerminalRenderOptimizationConfig.showUrlHoverPill = true` (default), URLs are underlined only while hovered and accompanied by a floating URL preview pill, keeping resting terminal text uncluttered.
- **Pinch-to-Zoom (`enablePinchToZoom` / `onFontSizeChange`)**: Multi-touch pinch gestures and `Ctrl`+wheel invoke `onFontSizeChange(newFontSize)` on `TerminalRenderer` when `TerminalGestureConfig.enablePinchToZoom = true`.
- **Inline IME Composing Overlay & Accessibility (`enableAccessibilityLiveRegion`)**: Active IME pre-edit/composing text is rendered inline at the cursor position, and `TerminalRenderOptimizationConfig.enableAccessibilityLiveRegion` exposes live-region screen-reader updates for newly appended output.

### 18. Web / TypeScript Integration (`@JohNan/kmp-terminal`)

Consume the WebAssembly terminal in TypeScript or vanilla JS with full type definitions from [`npm-package/index.d.ts`](npm-package/index.d.ts), subscribing to reactive protocol events and invoking semantic shell / search helpers on `KmpTerminalInstance`:

```ts
import type { KmpTerminalConfig, KmpTerminalInstance } from "@JohNan/kmp-terminal";

const config: KmpTerminalConfig = {
  containerId: "terminal-container",
  rows: 24,
  cols: 80,
  onInput: (data) => socket.send(data),
  onAttention: (event) => {
    if (event.type === "notification") console.log(event.title, event.message);
  },
  onProgress: (progress) => {
    // OSC 9;4 task progress (NORMAL, ERROR, INDETERMINATE, PAUSED) or null
    console.log("Progress:", progress);
  },
  onWorkingDirectoryChange: (cwd) => console.log("CWD:", cwd),
  onPromptMark: (mark) => console.log("OSC 133 mark:", mark.type, mark.exitCode),
};

const term: KmpTerminalInstance = window.createKmpTerminal!(config);
term.setTheme("nord");
const matches = term.search("error", { ignoreCase: true, useRegex: false, wholeWord: false });
const marks = term.getPromptMarks();
const lastOutput = term.extractLastCommandOutput();
```

---

## Tooling & Verification

This project uses `mise` for reproducible toolchain management (JDK 21, Android SDK, Gradle, Node 20).

```bash
# Compile WebAssembly target
mise run compile-wasm

# Type-check and build Vite + TypeScript web demo
mise run typecheck-web

# Run local WebAssembly browser demo
mise run run-demo

# Run native JVM Desktop demo
mise run run-jvm

# Assemble Android debug APK (demo-mobile)
mise run assemble-android

# Compile iOS simulator target (demo-mobile)
mise run compile-ios-demo

# Execute Rust FFI unit & integration tests
mise run test-rust

# Run Rust CLI showcase demo
mise run run-rust

# Run JVM microbenchmark suite (:terminal-core & :terminal-ui)
mise run bench

# Build all targets
mise run build

# Execute all multiplatform unit tests
mise exec -- ./gradlew allTests

# Run fast unit test suite
mise exec -- ./gradlew test

# Verify Kotlin code formatting and linting
mise exec -- ./gradlew ktlintCheck
```

`mise run bench` executes [`CoreBenchmarkRunner.kt`](terminal-core/src/jvmTest/kotlin/com/johnan/terminal/core/bench/CoreBenchmarkRunner.kt) and [`UiBenchmarkRunner.kt`](terminal-ui/src/jvmTest/kotlin/com/johnan/terminal/ui/bench/UiBenchmarkRunner.kt) (both support `--quick` and `--json`), reporting:
- **`vtebench/ascii-dense`**, **`vtebench/sgr-truecolor`**, **`vtebench/unicode-grapheme`**, **`vtebench/scrolling-fullscreen`**: headless parser throughput (**MB/s**) and latency (**median / p95 ms**).
- **`core/resize-reflow-5k`**: 5,000-line `40x120 <-> 40x80` resize reflow round-trip (**median / p95 ms/round-trip**).
- **`core/pack-grid-48x160`**: zero-allocation `packGridToBuffer` serialization (**us/frame** and **FPS**).
- **`core/scrollback-memory-10k`**: 10,000 colored 80-col scrollback rows (**JVM heap delta MB / B/row** and deterministic **SoA payload MB / B/row**).
- **`ui/batching-syntax-48x160`**, **`ui/batching-grapheme-48x160`**: `calculateBatches` + `resolveBatchColors` (**us/frame**, **p95**, **FPS**).
- **`ui/glyph-cache-steady-48x160`**, **`ui/glyph-cache-cluster-style-48x160`**: `TerminalGlyphCache` & `TerminalStyleCache` lookups (**ns/op** and **us/frame**).

---

## Contributing & Community

Contributions are welcome! Please read through our community guides:
- [Contributing Guidelines](CONTRIBUTING.md) — Toolchain setup, testing, and architecture invariants.
- [Code of Conduct](CODE_OF_CONDUCT.md) — Contributor pledge and standards.
- [Security Policy](SECURITY.md) — Responsible vulnerability reporting.
- [Migration Guide](MIGRATION.md) — Before/after recipes and upgrade paths.

---

## License

Distributed under the [Apache License, Version 2.0](LICENSE). Free for commercial and private use with attribution required and express patent grant.
