# @JohNan/kmp-terminal

Kotlin Multiplatform Terminal Emulator compiled to WebAssembly (`wasmJs`) with full TypeScript declarations.

## Installation

Configure npm to resolve `@JohNan` packages from GitHub Packages (`.npmrc`):

```ini
@JohNan:registry=https://npm.pkg.github.com
```

Then install the package:

```bash
npm install @JohNan/kmp-terminal
```

## TypeScript Usage

Load the Wasm bundle (`demo-web.js`) in your web app and initialize an instance via `window.createKmpTerminal`:

```ts
import type {
  KmpAttentionEvent,
  KmpProgress,
  KmpPromptMark,
  KmpSearchMatch,
  KmpTerminalInstance,
} from '@JohNan/kmp-terminal';

const terminal: KmpTerminalInstance | undefined = window.createKmpTerminal?.({
  containerId: 'terminal-container',
  rows: 24,
  cols: 80,
  maxScrollback: 2000,
  theme: 'nord',
  cursorStyle: 'BEAM',
  fontSize: 14,
  onInput: (data) => {
    // Forward user keystrokes / terminal DSR responses to your PTY or shell
    ptySocket.send(data);
  },
  onAttention: (event: KmpAttentionEvent) => {
    if (event.type === 'bell') {
      console.log('Bell at', event.timestamp);
    } else {
      console.log('Notification:', event.title, event.message);
    }
  },
  onProgress: (progress: KmpProgress | null) => {
    // Triggered by OSC 9;4 progress indicators
    console.log('Progress:', progress);
  },
  onWorkingDirectoryChange: (cwd: string | null) => {
    // Triggered by OSC 7 working directory updates
    console.log('CWD:', cwd);
  },
  onPromptMark: (mark: KmpPromptMark) => {
    // Triggered by OSC 133 semantic prompt marks (PROMPT_START, COMMAND_START, OUTPUT_START, COMMAND_FINISHED)
    console.log('Prompt mark:', mark);
  },
  onTitleChange: (title: string | null) => {
    if (title) document.title = title;
  },
  onResize: (rows: number, cols: number) => {
    ptySocket.resize(cols, rows);
  },
  onUrlClick: (url: string) => {
    window.open(url, '_blank', 'noopener,noreferrer');
  },
});

terminal?.write('Hello from KMP Terminal!\r\n');
```

## Search & Navigation

Programmatic search updates the Compose `TerminalSearchBar` overlay and highlights matches in the buffer:

```ts
const matches: KmpSearchMatch[] = terminal?.search('error', {
  ignoreCase: true,
  useRegex: false,
  wholeWord: false,
}) ?? [];

const nextIdx = terminal?.nextSearchMatch() ?? -1;
const prevIdx = terminal?.previousSearchMatch() ?? -1;
terminal?.clearSearch();
```

Press `Ctrl+Shift+F` (or `Cmd+Shift+F` on macOS) inside the terminal to toggle the built-in search bar interactively.

## Themes & DEC 2031 Reporting

List built-in theme IDs (`default`, `solarized_dark`, `solarized_light`, `monokai`, `nord`), switch themes, and emit DEC mode 2031 theme polarity reports when enabled by the hosted application:

```ts
const themes = terminal?.getThemes() ?? [];
terminal?.setTheme('solarized_light');
const dsrSequence = terminal?.reportThemeChanged(false); // "\u001B[?997;2n" if DEC 2031 is active
```

## Semantic Shell Inspection

Query shell integration state recorded via OSC 7 and OSC 133:

```ts
const cwd = terminal?.getWorkingDirectory();
const exitCode = terminal?.getLastExitCode();
const running = terminal?.isCommandRunning();
const marks = terminal?.getPromptMarks();
const prevPrompt = terminal?.findPreviousPromptLine();
const nextPrompt = terminal?.findNextPromptLine();
const lastOutput = terminal?.extractLastCommandOutput();
```
