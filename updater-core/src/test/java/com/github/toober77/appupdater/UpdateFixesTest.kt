package com.github.toober77.appupdater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateFixesTest {
    @Test
    fun upgradeFromVersionWithoutLibrary_showsNotesOnce() {
        val upgraded = ReleaseNotesLogic.wasUpgraded(firstInstallTime = 100L, lastUpdateTime = 200L)
        assertTrue(upgraded)
        val first = ReleaseNotesLogic.decideWithInstallHistory(true, true, null, 7L, upgraded)
        assertEquals(ReleaseNotesLogic.Decision(show = true, recordVersion = true), first)
        val again = ReleaseNotesLogic.decideWithInstallHistory(true, true, 7L, 7L, false)
        assertEquals(ReleaseNotesLogic.Decision(show = false, recordVersion = false), again)
    }

    @Test
    fun freshInstallOrUnknownInstallTime_doesNotShowNotes() {
        for ((first, last) in listOf(100L to 100L, 0L to 200L, 100L to 0L)) {
            val upgraded = ReleaseNotesLogic.wasUpgraded(first, last)
            assertFalse(upgraded)
            assertEquals(
                ReleaseNotesLogic.Decision(show = false, recordVersion = true),
                ReleaseNotesLogic.decideWithInstallHistory(true, true, null, 7L, upgraded),
            )
        }
    }

    @Test
    fun migrationUpgrade_stillRequiresFreshLauncherLaunch() {
        val none = ReleaseNotesLogic.Decision(show = false, recordVersion = false)
        assertEquals(none, ReleaseNotesLogic.decideWithInstallHistory(false, true, null, 7L, true))
        assertEquals(none, ReleaseNotesLogic.decideWithInstallHistory(true, false, null, 7L, true))
        assertEquals(none, ReleaseNotesLogic.decideWithInstallHistory(true, true, 7L, 7L, true))
    }

    @Test
    fun checkingDisablesUpdateAndRestoresItAfterwards() {
        val state = UpdateDialogInteraction()
        assertTrue(state.canStartUpdate)
        assertTrue(state.beginCheck())
        assertFalse(state.canStartUpdate)
        assertFalse(state.canCheck)
        assertFalse(state.beginCheck())
        assertTrue(state.finishCheck())
        assertTrue(state.canStartUpdate)
        assertTrue(state.canCheck)
    }

    @Test
    fun checkCompletionDoesNotOverwriteDownload() {
        val state = UpdateDialogInteraction()
        assertTrue(state.beginCheck())
        state.beginDownload()
        assertFalse(state.finishCheck())
        assertTrue(state.downloading)
        assertFalse(state.canCheck)
        assertFalse(state.canStartUpdate)
        state.endDownload()
        assertTrue(state.canCheck)
        assertTrue(state.canStartUpdate)
    }
}
