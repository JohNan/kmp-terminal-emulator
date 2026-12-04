package com.johnan.terminal.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OscProgressAndThemeTest {
    @Test
    fun testOsc94ProgressStatesWithBelAndSt() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 40))

        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)

        // State 1: Normal (BEL)
        emulator.processOutputSync("\u001B]9;4;1;45\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 45), emulator.progress.value)
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 45), emulator.screenState.value.progress)

        // State 2: Error (ST)
        emulator.processOutputSync("\u001B]9;4;2;80\u001B\\")
        assertEquals(TerminalProgress(TerminalProgressState.ERROR, 80), emulator.progress.value)
        assertEquals(TerminalProgress(TerminalProgressState.ERROR, 80), emulator.screenState.value.progress)

        // State 3: Indeterminate (progress cleared to null)
        emulator.processOutputSync("\u001B]9;4;3;50\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.INDETERMINATE, null), emulator.progress.value)
        assertEquals(TerminalProgress(TerminalProgressState.INDETERMINATE, null), emulator.screenState.value.progress)

        // State 4: Paused (ST)
        emulator.processOutputSync("\u001B]9;4;4;33\u001B\\")
        assertEquals(TerminalProgress(TerminalProgressState.PAUSED, 33), emulator.progress.value)
        assertEquals(TerminalProgress(TerminalProgressState.PAUSED, 33), emulator.screenState.value.progress)

        // State 0: Clear
        emulator.processOutputSync("\u001B]9;4;0\u0007")
        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)

        // Bare OSC 9;4 clears as well
        emulator.processOutputSync("\u001B]9;4;1;10\u0007")
        assertNotNull(emulator.progress.value)
        emulator.processOutputSync("\u001B]9;4\u001B\\")
        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)
    }

    @Test
    fun testOsc94ClampingAndValidation() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 40))

        emulator.processOutputSync("\u001B]9;4;1;-15\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 0), emulator.progress.value)

        emulator.processOutputSync("\u001B]9;4;1;180\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 100), emulator.progress.value)

        assertFailsWith<IllegalArgumentException> {
            TerminalProgress(TerminalProgressState.NORMAL, -1)
        }
        assertFailsWith<IllegalArgumentException> {
            TerminalProgress(TerminalProgressState.NORMAL, 101)
        }
    }

    @Test
    fun testOsc94OmittedProgressPreservationAndDefaults() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 40))

        // Error/Paused when no prior progress exists -> null progress
        emulator.processOutputSync("\u001B]9;4;2\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.ERROR, null), emulator.progress.value)
        emulator.processOutputSync("\u001B]9;4;4\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.PAUSED, null), emulator.progress.value)

        // Normal with omitted progress -> 0
        emulator.processOutputSync("\u001B]9;4;1\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 0), emulator.progress.value)

        // Establish progress 64, then omit on error and paused -> preserves 64
        emulator.processOutputSync("\u001B]9;4;1;64\u0007")
        emulator.processOutputSync("\u001B]9;4;2\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.ERROR, 64), emulator.progress.value)
        emulator.processOutputSync("\u001B]9;4;4\u0007")
        assertEquals(TerminalProgress(TerminalProgressState.PAUSED, 64), emulator.progress.value)
    }

    @Test
    fun testOsc94UnknownStateAndOsc9Regressions() = runTest {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 40))
        val events = mutableListOf<AttentionEvent>()
        val job = launch(Dispatchers.Unconfined) {
            emulator.attentionEvents.collect { events.add(it) }
        }

        emulator.processOutputSync("\u001B]9;4;1;55\u0007")
        // Unknown state under 9;4 must not emit notification or overwrite valid progress
        emulator.processOutputSync("\u001B]9;4;99;10\u0007")
        assertTrue(events.isEmpty())
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 55), emulator.progress.value)

        // OSC 9;9;/cwd still works without notification or changing progress
        emulator.processOutputSync("\u001B]9;9;/workspace/project\u0007")
        assertEquals("/workspace/project", emulator.currentWorkingDirectory.value)
        assertTrue(events.isEmpty())
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 55), emulator.progress.value)

        // Standard OSC 9;msg still triggers notification without changing progress
        emulator.processOutputSync("\u001B]9;Task finished\u0007")
        assertEquals(1, events.size)
        val notification = events[0] as AttentionEvent.Notification
        assertEquals("Task finished", notification.message)
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 55), emulator.progress.value)

        job.cancel()
    }

    @Test
    fun testDecMode2031AndThemeReporting() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 5, initialCols = 40),
            onTerminalResponse = { responses.add(it) },
        )

        assertFalse(emulator.themeReportingEnabled)
        assertFalse(emulator.screenState.value.themeReportingEnabled)
        assertTrue(emulator.isDarkTheme)

        // DECRQM initially disabled (2)
        emulator.processOutputSync("\u001B[?2031\$p")
        assertEquals("\u001B[?2031;2\$y", responses.removeLast())

        // DSR ?996n reports dark (1) initially
        emulator.processOutputSync("\u001B[?996n")
        assertEquals("\u001B[?997;1n", responses.removeLast())

        // reportThemeChanged when mode 2031 disabled updates isDarkTheme but emits nothing
        assertNull(emulator.reportThemeChanged(false))
        assertFalse(emulator.isDarkTheme)
        assertTrue(responses.isEmpty())

        // DSR ?996n now reports light (2)
        emulator.processOutputSync("\u001B[?996n")
        assertEquals("\u001B[?997;2n", responses.removeLast())

        // Enable mode 2031
        emulator.processOutputSync("\u001B[?2031h")
        assertTrue(emulator.themeReportingEnabled)
        assertTrue(emulator.screenState.value.themeReportingEnabled)
        emulator.processOutputSync("\u001B[?2031\$p")
        assertEquals("\u001B[?2031;1\$y", responses.removeLast())

        // reportThemeChanged emits unsolicited notifications when mode 2031 is active
        assertEquals("\u001B[?997;1n", emulator.reportThemeChanged(true))
        assertEquals("\u001B[?997;1n", responses.removeLast())
        assertEquals("\u001B[?997;2n", emulator.reportThemeChanged(false))
        assertEquals("\u001B[?997;2n", responses.removeLast())

        // Disable mode 2031
        emulator.processOutputSync("\u001B[?2031l")
        assertFalse(emulator.themeReportingEnabled)
        assertFalse(emulator.screenState.value.themeReportingEnabled)
        emulator.processOutputSync("\u001B[?2031\$p")
        assertEquals("\u001B[?2031;2\$y", responses.removeLast())
        assertNull(emulator.reportThemeChanged(true))
        assertTrue(responses.isEmpty())
    }

    @Test
    fun testCopyAndResetsForProgressAndThemeReporting() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 40))
        emulator.processOutputSync("\u001B]9;4;1;70\u0007\u001B[?2031h")
        emulator.reportThemeChanged(false)

        val clone = emulator.copy()
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 70), clone.progress.value)
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 70), clone.screenState.value.progress)
        assertTrue(clone.themeReportingEnabled)
        assertTrue(clone.screenState.value.themeReportingEnabled)
        assertFalse(clone.isDarkTheme)

        // Mutating clone does not affect original
        clone.processOutputSync("\u001B]9;4;0\u0007\u001B[?2031l")
        assertNull(clone.progress.value)
        assertFalse(clone.themeReportingEnabled)
        assertEquals(TerminalProgress(TerminalProgressState.NORMAL, 70), emulator.progress.value)
        assertTrue(emulator.themeReportingEnabled)

        // DECSTR clears progress and themeReportingEnabled, preserves isDarkTheme
        emulator.processOutputSync("\u001B[!p")
        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)
        assertFalse(emulator.themeReportingEnabled)
        assertFalse(emulator.screenState.value.themeReportingEnabled)
        assertFalse(emulator.isDarkTheme)

        // RIS clears progress and themeReportingEnabled, preserves isDarkTheme
        emulator.processOutputSync("\u001B]9;4;2;40\u0007\u001B[?2031h")
        emulator.processOutputSync("\u001Bc")
        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)
        assertFalse(emulator.themeReportingEnabled)
        assertFalse(emulator.screenState.value.themeReportingEnabled)
        assertFalse(emulator.isDarkTheme)

        // resetSync clears progress and themeReportingEnabled, preserves isDarkTheme
        emulator.processOutputSync("\u001B]9;4;4;25\u0007\u001B[?2031h")
        emulator.resetSync()
        assertNull(emulator.progress.value)
        assertNull(emulator.screenState.value.progress)
        assertFalse(emulator.themeReportingEnabled)
        assertFalse(emulator.screenState.value.themeReportingEnabled)
        assertFalse(emulator.isDarkTheme)
    }

    @Test
    fun testScreenStateExtractLastCommandOutputParity() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 30, maxScrollback = 10))
        assertNull(emulator.screenState.value.extractLastCommandOutput())
        assertEquals(emulator.extractLastCommandOutput(), emulator.screenState.value.extractLastCommandOutput())

        // Completed command with wide chars and scrollback
        emulator.processOutputSync(
            "\u001B]133;A\u0007$ \u001B]133;B\u0007echo hi\r\n" +
                "\u001B]133;C\u0007line1 中文\r\nline2 😀\r\nline3\r\nline4\r\n" +
                "\u001B]133;D;0\u0007",
        )
        val expectedCompleted = emulator.extractLastCommandOutput()
        assertEquals("line1 中文\nline2 😀\nline3\nline4", expectedCompleted)
        assertEquals(expectedCompleted, emulator.screenState.value.extractLastCommandOutput())

        // Active running command (no D mark yet)
        emulator.processOutputSync(
            "\u001B]133;A\u0007$ \u001B]133;B\u0007tail\r\n" +
                "\u001B]133;C\u0007partial output",
        )
        val expectedRunning = emulator.extractLastCommandOutput()
        assertEquals("partial output", expectedRunning)
        assertEquals(expectedRunning, emulator.screenState.value.extractLastCommandOutput())
    }
}
