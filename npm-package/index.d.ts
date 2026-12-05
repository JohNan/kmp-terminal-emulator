export type KmpTerminalTheme =
  | 'default'
  | 'solarized_dark'
  | 'solarized_light'
  | 'monokai'
  | 'nord'
  | (string & {});

export type KmpCursorStyle =
  | 'BLOCK'
  | 'BEAM'
  | 'UNDERLINE'
  | 'BAR'
  | 'LINE'
  | (string & {});

export type KmpProgressState = 'NORMAL' | 'ERROR' | 'INDETERMINATE' | 'PAUSED';

export interface KmpProgress {
  state: KmpProgressState;
  progress: number | null;
}

export type KmpPromptMarkType =
  | 'PROMPT_START'
  | 'COMMAND_START'
  | 'OUTPUT_START'
  | 'COMMAND_FINISHED';

export interface KmpPromptMark {
  type: KmpPromptMarkType;
  absLine: number;
  col: number;
  exitCode: number | null;
}

export type KmpAttentionEvent =
  | { type: 'bell'; timestamp: number }
  | { type: 'notification'; title: string; message: string; timestamp: number };

export interface KmpSearchOptions {
  ignoreCase?: boolean;
  useRegex?: boolean;
  wholeWord?: boolean;
}

export interface KmpSearchMatch {
  startRow: number;
  startCol: number;
  endRow: number;
  endCol: number;
}

export interface KmpTerminalConfig {
  containerId: string;
  rows: number;
  cols: number;
  onInput: (input: string) => void;
  maxScrollback?: number;
  theme?: KmpTerminalTheme;
  cursorStyle?: KmpCursorStyle;
  fontSize?: number;
  onAttention?: (event: KmpAttentionEvent) => void;
  onProgress?: (progress: KmpProgress | null) => void;
  onWorkingDirectoryChange?: (cwd: string | null) => void;
  onPromptMark?: (mark: KmpPromptMark) => void;
  onTitleChange?: (title: string | null) => void;
  onResize?: (rows: number, cols: number) => void;
  onUrlClick?: (url: string) => void;
}

export interface KmpTerminalInstance {
  write: (text: string) => void;
  resize: (rows: number, cols: number) => void;
  focus: () => void;
  dispose: () => void;
  setTheme: (theme: KmpTerminalTheme) => void;
  setCursorStyle: (style: KmpCursorStyle) => void;
  setFontSize: (size: number) => void;
  clear: () => void;
  reset: () => void;
  getThemes: () => KmpTerminalTheme[];
  reportThemeChanged: (isDark: boolean) => string | null;
  search: (query: string, options?: KmpSearchOptions) => KmpSearchMatch[];
  clearSearch: () => void;
  nextSearchMatch: () => number;
  previousSearchMatch: () => number;
  getWorkingDirectory: () => string | null;
  getLastExitCode: () => number | null;
  isCommandRunning: () => boolean;
  getPromptMarks: () => KmpPromptMark[];
  findPreviousPromptLine: (fromAbsLine?: number) => number | null;
  findNextPromptLine: (fromAbsLine?: number) => number | null;
  extractLastCommandOutput: () => string | null;
  getProgress: () => KmpProgress | null;
  getWindowTitle: () => string | null;
}

declare global {
  interface Window {
    createKmpTerminal?: (config: KmpTerminalConfig) => KmpTerminalInstance;
    writeToTerminal?: (text: string) => void;
    resizeTerminal?: (rows: number, cols: number) => void;
    focusTerminal?: () => void;
    setTerminalTheme?: (themeName: KmpTerminalTheme) => void;
    setTerminalCursorStyle?: (cursorStyle: KmpCursorStyle) => void;
    setTerminalFontSize?: (size: number) => void;
    onTerminalInput?: (input: string) => void;
    onTerminalCellMeasured?: (width: number, height: number) => void;
  }
}
