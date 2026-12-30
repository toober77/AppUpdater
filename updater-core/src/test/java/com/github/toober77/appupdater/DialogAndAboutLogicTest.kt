package com.github.toober77.appupdater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogAndAboutLogicTest {
    @Test
    fun dialogLogic_checkingShowsLocalNotesAndNoButtons() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = true,
            checkFailed = false,
            info = null,
            readyToRestart = false,
            localNotes = "• 本版改善",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.CHECKING, state.statusMode)
        assertFalse(state.showLatestVersion)
        assertEquals(DefaultUpdateDialogLogic.NotesMode.LOCAL, state.notesMode)
        assertEquals("• 本版改善", state.notesText)
        assertFalse(state.showUpdateButton)
        assertFalse(state.showRetryButton)
        assertFalse(state.showRestartButton)
    }

    @Test
    fun dialogLogic_upToDateShowsLocalNotesOnlyAndNoRetry() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = false,
            checkFailed = false,
            info = UpdateInfo(latestVersion = "v1.1.0", notes = "• 遠端不應顯示", isNewer = false),
            readyToRestart = false,
            localNotes = "• 本版說明",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.UP_TO_DATE, state.statusMode)
        assertFalse(state.showLatestVersion)
        assertEquals(DefaultUpdateDialogLogic.NotesMode.LOCAL, state.notesMode)
        assertEquals("• 本版說明", state.notesText)
        assertFalse(state.showUpdateButton)
        assertFalse(state.showRetryButton)
    }

    @Test
    fun dialogLogic_newerVersionShowsRemoteNotesAndUpdateButton() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = false,
            checkFailed = false,
            info = UpdateInfo(latestVersion = "v2.0.0", notes = "• 新版功能", isNewer = true),
            readyToRestart = false,
            localNotes = "• 舊版說明",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.AVAILABLE, state.statusMode)
        assertTrue(state.showLatestVersion)
        assertEquals(DefaultUpdateDialogLogic.NotesMode.REMOTE, state.notesMode)
        assertEquals("• 新版功能", state.notesText)
        assertTrue(state.showUpdateButton)
        assertFalse(state.showRetryButton)
    }

    @Test
    fun dialogLogic_playNewerVersionShowsUpdateButton() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = false,
            checkFailed = false,
            info = UpdateInfo(latestVersion = "版本代碼 12", notes = "", isNewer = true),
            readyToRestart = false,
            localNotes = "• 本版說明",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.AVAILABLE, state.statusMode)
        assertEquals(DefaultUpdateDialogLogic.NotesMode.NONE, state.notesMode)
        assertTrue(state.showUpdateButton)
    }

    @Test
    fun dialogLogic_checkFailedShowsLocalNotesAndRetryButton() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = false,
            checkFailed = true,
            info = null,
            readyToRestart = false,
            localNotes = "• 離線仍看得到本版說明",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.CHECK_FAILED, state.statusMode)
        assertFalse(state.showLatestVersion)
        assertEquals(DefaultUpdateDialogLogic.NotesMode.LOCAL, state.notesMode)
        assertEquals("• 離線仍看得到本版說明", state.notesText)
        assertTrue(state.showRetryButton)
        assertFalse(state.showUpdateButton)
    }

    @Test
    fun dialogLogic_playDownloadedShowsRestartButton() {
        val state = DefaultUpdateDialogLogic.resolve(
            checking = false,
            checkFailed = false,
            info = UpdateInfo(latestVersion = "版本代碼 12", notes = "", isNewer = true),
            readyToRestart = true,
            localNotes = "• 本版說明",
        )
        assertEquals(DefaultUpdateDialogLogic.StatusMode.PLAY_DOWNLOADED, state.statusMode)
        assertTrue(state.showRestartButton)
        assertFalse(state.showUpdateButton)
        assertFalse(state.showRetryButton)
    }
}
