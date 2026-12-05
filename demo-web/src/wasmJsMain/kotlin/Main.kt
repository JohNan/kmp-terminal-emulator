@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlin.js.ExperimentalWasmJsInterop::class,
)

package com.johnan.terminal.demoweb

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeViewport
import com.johnan.terminal.core.AttentionEvent
import com.johnan.terminal.core.SearchOptions
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalMatch
import com.johnan.terminal.core.terminalConfig
import com.johnan.terminal.ui.TerminalCursorStyle
import com.johnan.terminal.ui.TerminalRenderer
import com.johnan.terminal.ui.executeSearchState
import com.johnan.terminal.ui.stepSearchMatchIndex
import com.johnan.terminal.ui.terminalUiConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.js.JsAny

external interface TerminalConfig : JsAny {
    val containerId: String
    val rows: Int
    val cols: Int
    val onInput: (String) -> Unit
}

@JsFun("(func) => { window.createKmpTerminal = (config) => func(config); }")
external fun registerCreateKmpTerminal(func: (TerminalConfig) -> JsAny)

@JsFun(
    "(write, resize, focus, dispose, setTheme, setCursorStyle, setFontSize) => " +
        "({ write, resize, focus, dispose, setTheme, setCursorStyle, setFontSize })",
)
external fun createTerminalInstanceJs(
    write: (String) -> Unit,
    resize: (Int, Int) -> Unit,
    focus: () -> Unit,
    dispose: () -> Unit,
    setTheme: (String) -> Unit,
    setCursorStyle: (String) -> Unit,
    setFontSize: (Float) -> Unit,
): JsAny

@JsFun(
    "(instance, search, clearSearch, nextSearchMatch, previousSearchMatch) => { " +
        "instance.search = search; " +
        "instance.clearSearch = clearSearch; " +
        "instance.nextSearchMatch = nextSearchMatch; " +
        "instance.previousSearchMatch = previousSearchMatch; " +
        "}",
)
external fun attachSearchMethodsJs(
    instance: JsAny,
    search: (String, JsAny?) -> JsAny,
    clearSearch: () -> Unit,
    nextSearchMatch: () -> Int,
    previousSearchMatch: () -> Int,
)

@JsFun(
    "(instance, clear, reset, getThemes, reportThemeChanged, getWorkingDirectory, getLastExitCode, " +
        "isCommandRunning, getPromptMarks, findPreviousPromptLine, findNextPromptLine, " +
        "extractLastCommandOutput, getProgress, getWindowTitle) => { " +
        "instance.clear = clear; " +
        "instance.reset = reset; " +
        "instance.getThemes = getThemes; " +
        "instance.reportThemeChanged = reportThemeChanged; " +
        "instance.getWorkingDirectory = getWorkingDirectory; " +
        "instance.getLastExitCode = getLastExitCode; " +
        "instance.isCommandRunning = isCommandRunning; " +
        "instance.getPromptMarks = getPromptMarks; " +
        "instance.findPreviousPromptLine = findPreviousPromptLine; " +
        "instance.findNextPromptLine = findNextPromptLine; " +
        "instance.extractLastCommandOutput = extractLastCommandOutput; " +
        "instance.getProgress = getProgress; " +
        "instance.getWindowTitle = getWindowTitle; " +
        "}",
)
external fun attachShellAndStateMethodsJs(
    instance: JsAny,
    clear: () -> Unit,
    reset: () -> Unit,
    getThemes: () -> JsAny,
    reportThemeChanged: (Boolean) -> JsAny?,
    getWorkingDirectory: () -> JsAny?,
    getLastExitCode: () -> JsAny?,
    isCommandRunning: () -> Boolean,
    getPromptMarks: () -> JsAny,
    findPreviousPromptLine: (JsAny?) -> JsAny?,
    findNextPromptLine: (JsAny?) -> JsAny?,
    extractLastCommandOutput: () -> JsAny?,
    getProgress: () -> JsAny?,
    getWindowTitle: () -> JsAny?,
)

@JsFun("(cfg) => (typeof cfg.maxScrollback === 'number' ? Math.max(0, cfg.maxScrollback | 0) : 1000)")
external fun readConfigMaxScrollback(cfg: TerminalConfig): Int

@JsFun("(cfg) => (typeof cfg.theme === 'string' ? cfg.theme : '')")
external fun readConfigTheme(cfg: TerminalConfig): String

@JsFun("(cfg) => (typeof cfg.cursorStyle === 'string' ? cfg.cursorStyle : '')")
external fun readConfigCursorStyle(cfg: TerminalConfig): String

@JsFun("(cfg) => (typeof cfg.fontSize === 'number' ? cfg.fontSize : -1)")
external fun readConfigFontSize(cfg: TerminalConfig): Float

@JsFun(
    "(cfg, timestamp) => { " +
        "if (typeof cfg.onAttention === 'function') cfg.onAttention({ type: 'bell', timestamp }); " +
        "}",
)
external fun dispatchAttentionBell(
    cfg: TerminalConfig,
    timestamp: Double,
)

@JsFun(
    "(cfg, title, message, timestamp) => { " +
        "if (typeof cfg.onAttention === 'function') { " +
        "cfg.onAttention({ type: 'notification', title, message, timestamp }); " +
        "} " +
        "}",
)
external fun dispatchAttentionNotification(
    cfg: TerminalConfig,
    title: String,
    message: String,
    timestamp: Double,
)

@JsFun(
    "(cfg, state, hasProgress, progress) => { " +
        "if (typeof cfg.onProgress === 'function') { " +
        "cfg.onProgress(state === '' ? null : { state, progress: hasProgress ? progress : null }); " +
        "} " +
        "}",
)
external fun dispatchProgress(
    cfg: TerminalConfig,
    state: String,
    hasProgress: Boolean,
    progress: Int,
)

@JsFun(
    "(cfg, hasValue, cwd) => { " +
        "if (typeof cfg.onWorkingDirectoryChange === 'function') { " +
        "cfg.onWorkingDirectoryChange(hasValue ? cwd : null); " +
        "} " +
        "}",
)
external fun dispatchCwd(
    cfg: TerminalConfig,
    hasValue: Boolean,
    cwd: String,
)

@JsFun(
    "(cfg, type, absLine, col, hasExitCode, exitCode) => { " +
        "if (typeof cfg.onPromptMark === 'function') { " +
        "cfg.onPromptMark({ type, absLine, col, exitCode: hasExitCode ? exitCode : null }); " +
        "} " +
        "}",
)
external fun dispatchPromptMark(
    cfg: TerminalConfig,
    type: String,
    absLine: Int,
    col: Int,
    hasExitCode: Boolean,
    exitCode: Int,
)

@JsFun(
    "(cfg, hasValue, title) => { " +
        "if (typeof cfg.onTitleChange === 'function') cfg.onTitleChange(hasValue ? title : null); " +
        "}",
)
external fun dispatchTitle(
    cfg: TerminalConfig,
    hasValue: Boolean,
    title: String,
)

@JsFun("(cfg, rows, cols) => { if (typeof cfg.onResize === 'function') cfg.onResize(rows, cols); }")
external fun dispatchResize(
    cfg: TerminalConfig,
    rows: Int,
    cols: Int,
)

@JsFun(
    "(cfg, url) => { " +
        "if (typeof cfg.onUrlClick === 'function') cfg.onUrlClick(url); " +
        "else window.open(url, '_blank', 'noopener,noreferrer'); " +
        "}",
)
external fun dispatchUrlClick(
    cfg: TerminalConfig,
    url: String,
)

@JsFun("(opts, key, fallback) => (opts && typeof opts[key] === 'boolean') ? opts[key] : fallback")
external fun readOptionBool(
    opts: JsAny?,
    key: String,
    fallback: Boolean,
): Boolean

@JsFun("() => []")
external fun jsEmptyArray(): JsAny

@JsFun("(arr, value) => { arr.push(value); }")
external fun jsPushString(
    arr: JsAny,
    value: String,
)

@JsFun(
    "(arr, startRow, startCol, endRow, endCol) => { " +
        "arr.push({ startRow, startCol, endRow, endCol }); " +
        "}",
)
external fun jsPushMatch(
    arr: JsAny,
    startRow: Int,
    startCol: Int,
    endRow: Int,
    endCol: Int,
)

@JsFun(
    "(arr, type, absLine, col, hasExitCode, exitCode) => { " +
        "arr.push({ type, absLine, col, exitCode: hasExitCode ? exitCode : null }); " +
        "}",
)
external fun jsPushPromptMark(
    arr: JsAny,
    type: String,
    absLine: Int,
    col: Int,
    hasExitCode: Boolean,
    exitCode: Int,
)

@JsFun(
    "(state, hasProgress, progress) => " +
        "state === '' ? null : { state, progress: hasProgress ? progress : null }",
)
external fun jsMakeProgress(
    state: String,
    hasProgress: Boolean,
    progress: Int,
): JsAny?

@JsFun("(hasValue, value) => hasValue ? value : null")
external fun jsOptionalString(
    hasValue: Boolean,
    value: String,
): JsAny?

@JsFun("(hasValue, value) => hasValue ? value : null")
external fun jsOptionalInt(
    hasValue: Boolean,
    value: Int,
): JsAny?

@JsFun("(v) => typeof v === 'number'")
external fun isJsNumber(v: JsAny?): Boolean

@JsFun("(v) => (typeof v === 'number' ? (v | 0) : -1)")
external fun jsNumberToInt(v: JsAny?): Int

@JsFun("(width, height) => { if (window.onTerminalCellMeasured) window.onTerminalCellMeasured(width, height); }")
external fun notifyCellMeasured(
    width: Double,
    height: Double,
)

@JsFun("(containerId) => { const el = document.getElementById(containerId); if (el) el.innerHTML = ''; }")
external fun clearContainer(containerId: String)

@JsFun("() => { return document.getElementById('compose-receiver') !== null; }")
external fun hasDefaultContainer(): Boolean

@JsFun(
    "() => { " +
        "return {" +
        "  containerId: 'compose-receiver'," +
        "  rows: 24," +
        "  cols: 80," +
        "  onInput: (input) => { " +
        "    if (typeof window.onTerminalInput === 'function') window.onTerminalInput(input); " +
        "  }" +
        "};" +
        "}",
)
external fun createDefaultConfig(): TerminalConfig

@JsFun(
    "(instance) => { " +
        "window.writeToTerminal = (text) => instance.write(text);" +
        "window.resizeTerminal = (r, c) => instance.resize(r, c);" +
        "window.focusTerminal = () => instance.focus();" +
        "window.setTerminalTheme = (name) => instance.setTheme(name);" +
        "window.setTerminalCursorStyle = (style) => instance.setCursorStyle(style);" +
        "window.setTerminalFontSize = (size) => instance.setFontSize(size);" +
        "}",
)
external fun registerGlobalFunctions(instance: JsAny)

private fun resolveTheme(name: String): TerminalColorScheme =
    TerminalColorScheme.getById(name.lowercase())
        ?: TerminalColorScheme.PRESETS.find { it.name.equals(name, ignoreCase = true) }
        ?: TerminalColorScheme.DEFAULT

private fun resolveCursorStyle(styleName: String): TerminalCursorStyle =
    when (styleName.uppercase()) {
        "BLOCK" -> TerminalCursorStyle.BLOCK
        "BEAM", "BAR" -> TerminalCursorStyle.BEAM
        "UNDERLINE", "LINE" -> TerminalCursorStyle.UNDERLINE
        else -> TerminalCursorStyle.BLOCK
    }

fun main() {
    val createFunc: (TerminalConfig) -> JsAny = { config ->
        val containerId = config.containerId
        val rows = config.rows
        val cols = config.cols
        val onInput = config.onInput
        val initialMaxScrollback = readConfigMaxScrollback(config)
        val initialThemeName = readConfigTheme(config)
        val initialCursorStyleName = readConfigCursorStyle(config)
        val initialFontSizeRaw = readConfigFontSize(config)

        val emulator = TerminalEmulator(
            config = terminalConfig {
                initialRows = rows
                initialCols = cols
                maxScrollback = initialMaxScrollback
            },
            onTerminalResponse = { response ->
                onInput(response)
            },
        )
        val focusRequester = FocusRequester()
        var isFocusRequesterInitialized = false
        val scope = CoroutineScope(Dispatchers.Main)

        val initialScheme = if (initialThemeName.isNotEmpty()) {
            resolveTheme(initialThemeName)
        } else {
            TerminalColorScheme.DEFAULT
        }
        emulator.reportThemeChanged(initialScheme.id != "solarized_light")
        val initialCursorStyle = if (initialCursorStyleName.isNotEmpty()) {
            resolveCursorStyle(initialCursorStyleName)
        } else {
            TerminalCursorStyle.BLOCK
        }
        val initialFontSize = if (initialFontSizeRaw > 0f) {
            initialFontSizeRaw.coerceIn(10f, 28f)
        } else {
            14f
        }

        val isDisposedState = mutableStateOf(false)
        val currentColorSchemeState = mutableStateOf(initialScheme)
        val currentCursorStyleState = mutableStateOf(initialCursorStyle)
        val currentFontSizeState = mutableFloatStateOf(initialFontSize)
        val searchStateHolder = mutableStateOf(SearchState())

        val runSearch: (String, SearchOptions) -> List<TerminalMatch> = { query, options ->
            emulator.searchSync(query, options)
        }

        scope.launch {
            emulator.attentionEvents.collect { event ->
                when (event) {
                    is AttentionEvent.Bell -> {
                        dispatchAttentionBell(config, event.timestamp.toDouble())
                    }
                    is AttentionEvent.Notification -> {
                        dispatchAttentionNotification(
                            cfg = config,
                            title = event.title,
                            message = event.message,
                            timestamp = event.timestamp.toDouble(),
                        )
                    }
                }
            }
        }

        scope.launch {
            emulator.progress.collect { progress ->
                dispatchProgress(
                    cfg = config,
                    state = progress?.state?.name ?: "",
                    hasProgress = progress?.progress != null,
                    progress = progress?.progress ?: 0,
                )
            }
        }

        scope.launch {
            emulator.currentWorkingDirectory.collect { cwd ->
                dispatchCwd(config, cwd != null, cwd ?: "")
            }
        }

        scope.launch {
            emulator.windowTitle.collect { title ->
                dispatchTitle(config, title != null, title ?: "")
            }
        }

        var lastEmittedMarksCount = 0
        scope.launch {
            emulator.screenState.collect { state ->
                val marks = state.promptMarks
                if (marks.size < lastEmittedMarksCount) {
                    lastEmittedMarksCount = 0
                }
                while (lastEmittedMarksCount < marks.size) {
                    val mark = marks[lastEmittedMarksCount]
                    dispatchPromptMark(
                        cfg = config,
                        type = mark.type.name,
                        absLine = mark.absLine,
                        col = mark.col,
                        hasExitCode = mark.exitCode != null,
                        exitCode = mark.exitCode ?: 0,
                    )
                    lastEmittedMarksCount++
                }
            }
        }

        ComposeViewport(viewportContainerId = containerId) {
            val isDisposed by remember { isDisposedState }
            val colorScheme by remember { currentColorSchemeState }
            val cursorStyle by remember { currentCursorStyleState }
            val fontSize by remember { currentFontSizeState }
            val searchState by remember { searchStateHolder }

            if (!isDisposed) {
                val uiConfig = remember(colorScheme, cursorStyle, fontSize) {
                    terminalUiConfig {
                        this.colorScheme = colorScheme
                        typography {
                            this.fontSize = fontSize.sp
                        }
                        cursor {
                            this.style = cursorStyle
                            this.blink = true
                        }
                        gestures {
                            enableTouchToFocus = true
                            enableSelection = true
                            wheelScrollMultiplier = 1.2f
                            enablePinchToZoom = true
                        }
                        render {
                            showPromptMarks = true
                            showProgressBar = true
                            showUrlHoverPill = true
                        }
                    }
                }

                MaterialTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
                        val terminalState by emulator.screenState.collectAsState()

                        Box(modifier = Modifier.fillMaxSize()) {
                            TerminalRenderer(
                                modifier = Modifier.fillMaxSize(),
                                terminalState = terminalState,
                                config = uiConfig,
                                onInput = { input ->
                                    if (!isDisposed) {
                                        onInput(input)
                                    }
                                },
                                onArrowKey = { _, _ -> },
                                onLog = {},
                                focusRequester = focusRequester,
                                searchState = searchState,
                                onSearch = runSearch,
                                onSearchStateChange = { next ->
                                    searchStateHolder.value = next
                                },
                                onSearchOpen = {
                                    val opened = searchStateHolder.value.copy(isVisible = true)
                                    searchStateHolder.value = if (opened.query.isNotEmpty()) {
                                        executeSearchState(opened, opened.query, opened.options, runSearch)
                                    } else {
                                        opened
                                    }
                                },
                                onFontSizeChange = { nextSize ->
                                    currentFontSizeState.floatValue = nextSize.coerceIn(10f, 28f)
                                },
                                onThemeChanged = { isDark ->
                                    emulator.reportThemeChanged(isDark)
                                },
                                onUrlClick = { url ->
                                    dispatchUrlClick(config, url)
                                },
                                onCellMeasured = { width, height ->
                                    val w = width.toInt().coerceAtLeast(1)
                                    val h = height.toInt().coerceAtLeast(1)
                                    emulator.setCellDimensionsPx(w, h)
                                    notifyCellMeasured(width.toDouble(), height.toDouble())
                                },
                                onResize = { r, c ->
                                    if (!isDisposedState.value) {
                                        scope.launch {
                                            emulator.resize(r, c)
                                        }
                                        dispatchResize(config, r, c)
                                    }
                                },
                            )
                        }

                        LaunchedEffect(Unit) {
                            isFocusRequesterInitialized = true
                            try {
                                focusRequester.requestFocus()
                            } catch (_: Exception) {
                                // ignore
                            }
                        }
                    }
                }
            }
        }

        val write: (String) -> Unit = { text ->
            if (!isDisposedState.value) {
                scope.launch {
                    emulator.processOutput(text)
                }
            }
        }

        val resize: (Int, Int) -> Unit = { r, c ->
            if (!isDisposedState.value) {
                scope.launch {
                    emulator.resize(r, c)
                }
            }
        }

        val focus: () -> Unit = {
            if (!isDisposedState.value && isFocusRequesterInitialized) {
                try {
                    focusRequester.requestFocus()
                } catch (_: Exception) {
                    // ignore
                }
            }
        }

        val dispose: () -> Unit = {
            isDisposedState.value = true
            scope.cancel()
            clearContainer(containerId)
        }

        val setTheme: (String) -> Unit = { name ->
            val match = resolveTheme(name)
            currentColorSchemeState.value = match
            emulator.reportThemeChanged(match.id != "solarized_light")
        }

        val setCursorStyle: (String) -> Unit = { styleName ->
            currentCursorStyleState.value = resolveCursorStyle(styleName)
        }

        val setFontSize: (Float) -> Unit = { size ->
            currentFontSizeState.floatValue = size.coerceIn(10f, 28f)
        }

        val search: (String, JsAny?) -> JsAny = { query, options ->
            val searchOptions = SearchOptions(
                ignoreCase = readOptionBool(options, "ignoreCase", true),
                useRegex = readOptionBool(options, "useRegex", false),
                wholeWord = readOptionBool(options, "wholeWord", false),
            )
            val nextState = executeSearchState(
                current = searchStateHolder.value.copy(isVisible = query.isNotEmpty()),
                query = query,
                options = searchOptions,
                search = runSearch,
            )
            searchStateHolder.value = nextState
            val arr = jsEmptyArray()
            for (match in nextState.matches) {
                jsPushMatch(arr, match.startRow, match.startCol, match.endRow, match.endCol)
            }
            arr
        }

        val clearSearch: () -> Unit = {
            searchStateHolder.value = SearchState()
        }

        val nextSearchMatch: () -> Int = {
            val current = searchStateHolder.value
            val nextIndex = stepSearchMatchIndex(
                currentIndex = current.currentMatchIndex,
                matchCount = current.matches.size,
                forward = true,
            )
            searchStateHolder.value = current.copy(currentMatchIndex = nextIndex)
            nextIndex
        }

        val previousSearchMatch: () -> Int = {
            val current = searchStateHolder.value
            val prevIndex = stepSearchMatchIndex(
                currentIndex = current.currentMatchIndex,
                matchCount = current.matches.size,
                forward = false,
            )
            searchStateHolder.value = current.copy(currentMatchIndex = prevIndex)
            prevIndex
        }

        val clear: () -> Unit = {
            if (!isDisposedState.value) {
                scope.launch {
                    emulator.clear()
                }
            }
        }

        val reset: () -> Unit = {
            if (!isDisposedState.value) {
                searchStateHolder.value = SearchState()
                scope.launch {
                    emulator.reset()
                }
            }
        }

        val getThemes: () -> JsAny = {
            val arr = jsEmptyArray()
            for (preset in TerminalColorScheme.PRESETS) {
                jsPushString(arr, preset.id)
            }
            arr
        }

        val reportThemeChanged: (Boolean) -> JsAny? = { isDark ->
            val seq = emulator.reportThemeChanged(isDark)
            jsOptionalString(seq != null, seq ?: "")
        }

        val getWorkingDirectory: () -> JsAny? = {
            val cwd = emulator.currentWorkingDirectory.value
            jsOptionalString(cwd != null, cwd ?: "")
        }

        val getLastExitCode: () -> JsAny? = {
            val code = emulator.lastExitCode.value
            jsOptionalInt(code != null, code ?: 0)
        }

        val isCommandRunning: () -> Boolean = {
            emulator.isCommandRunning.value
        }

        val getPromptMarks: () -> JsAny = {
            val arr = jsEmptyArray()
            for (mark in emulator.getPromptMarks()) {
                jsPushPromptMark(
                    arr = arr,
                    type = mark.type.name,
                    absLine = mark.absLine,
                    col = mark.col,
                    hasExitCode = mark.exitCode != null,
                    exitCode = mark.exitCode ?: 0,
                )
            }
            arr
        }

        val findPreviousPromptLine: (JsAny?) -> JsAny? = { fromAbsLine ->
            val line = if (isJsNumber(fromAbsLine)) {
                emulator.findPreviousPromptLine(jsNumberToInt(fromAbsLine))
            } else {
                emulator.findPreviousPromptLine()
            }
            jsOptionalInt(line != null, line ?: 0)
        }

        val findNextPromptLine: (JsAny?) -> JsAny? = { fromAbsLine ->
            val line = if (isJsNumber(fromAbsLine)) {
                emulator.findNextPromptLine(jsNumberToInt(fromAbsLine))
            } else {
                emulator.findNextPromptLine()
            }
            jsOptionalInt(line != null, line ?: 0)
        }

        val extractLastCommandOutput: () -> JsAny? = {
            val output = emulator.extractLastCommandOutput()
            jsOptionalString(output != null, output ?: "")
        }

        val getProgress: () -> JsAny? = {
            val progress = emulator.progress.value
            jsMakeProgress(
                state = progress?.state?.name ?: "",
                hasProgress = progress?.progress != null,
                progress = progress?.progress ?: 0,
            )
        }

        val getWindowTitle: () -> JsAny? = {
            val title = emulator.windowTitle.value
            jsOptionalString(title != null, title ?: "")
        }

        val instance = createTerminalInstanceJs(
            write = write,
            resize = resize,
            focus = focus,
            dispose = dispose,
            setTheme = setTheme,
            setCursorStyle = setCursorStyle,
            setFontSize = setFontSize,
        )
        attachSearchMethodsJs(
            instance = instance,
            search = search,
            clearSearch = clearSearch,
            nextSearchMatch = nextSearchMatch,
            previousSearchMatch = previousSearchMatch,
        )
        attachShellAndStateMethodsJs(
            instance = instance,
            clear = clear,
            reset = reset,
            getThemes = getThemes,
            reportThemeChanged = reportThemeChanged,
            getWorkingDirectory = getWorkingDirectory,
            getLastExitCode = getLastExitCode,
            isCommandRunning = isCommandRunning,
            getPromptMarks = getPromptMarks,
            findPreviousPromptLine = findPreviousPromptLine,
            findNextPromptLine = findNextPromptLine,
            extractLastCommandOutput = extractLastCommandOutput,
            getProgress = getProgress,
            getWindowTitle = getWindowTitle,
        )
        instance
    }

    registerCreateKmpTerminal(createFunc)

    // Backward compatibility: automatically create instance if #compose-receiver exists
    if (hasDefaultContainer()) {
        val config = createDefaultConfig()
        val instance = createFunc(config)
        registerGlobalFunctions(instance)
    }
}
