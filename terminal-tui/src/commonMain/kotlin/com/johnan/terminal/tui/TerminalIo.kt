package com.johnan.terminal.tui

const val ENTER_RAW_TUI_SEQUENCES =
    "\u001b[?1049h\u001b[?1000h\u001b[?1002h\u001b[?1006h\u001b[?2004h\u001b[>4;1m\u001b[>1u"
const val EXIT_RAW_TUI_SEQUENCES =
    "\u001b[<u\u001b[>4;0m\u001b[?2004l\u001b[?1006l\u001b[?1002l\u001b[?1000l\u001b[?25h\u001b[0m\u001b[?1049l"

/**
 * Terminal window dimensions in character cells.
 */
data class TerminalSize(
    val cols: Int,
    val rows: Int
)

/**
 * Platform abstraction for raw terminal I/O, window sizing, and alternate screen lifecycle.
 */
interface TerminalIo {
    /**
     * Puts terminal into raw mode and enables alternate screen, SGR/cell-motion mouse tracking,
     * bracketed paste, xterm `modifyOtherKeys`, and the Kitty keyboard protocol.
     */
    fun enterRawTuiMode()

    /**
     * Restores terminal to original cooked mode, tears down Kitty keyboard protocol, `modifyOtherKeys`,
     * bracketed paste, and cell-motion/SGR mouse tracking, shows cursor, and exits alternate screen.
     */
    fun exitRawTuiMode()

    /**
     * Queries current terminal window dimensions in columns and rows.
     */
    fun getTerminalSize(): TerminalSize

    /**
     * Reads available input bytes into [buffer] waiting up to [timeoutMs] milliseconds.
     * Returns the number of bytes read, or 0 if timeout expired without input.
     */
    fun readInput(buffer: ByteArray, timeoutMs: Int = 16): Int

    /**
     * Writes formatted output data directly to terminal stdout.
     */
    fun writeStdout(data: String)
}

/**
 * Factory creating platform-specific [TerminalIo] instance.
 */
expect fun createPlatformTerminalIo(): TerminalIo
