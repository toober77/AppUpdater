package com.github.toober77.appupdater.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayUpdateLogicTest {
    @Test
    fun downloadedUpdateShowsIndicatorEvenIfAvailabilityChanged() {
        assertTrue(PlayUpdateLogic.hasUpdate(available = false, downloaded = true, availableCode = 8, currentCode = 7))
        assertTrue(PlayUpdateLogic.hasUpdate(available = false, downloaded = true, availableCode = 0, currentCode = 7))
        assertTrue(PlayUpdateLogic.hasUpdate(available = true, downloaded = false, availableCode = 8, currentCode = 7))
        assertFalse(PlayUpdateLogic.hasUpdate(available = false, downloaded = false, availableCode = 8, currentCode = 7))
        assertFalse(PlayUpdateLogic.hasUpdate(available = false, downloaded = true, availableCode = 7, currentCode = 7))
    }

    @Test
    fun foregroundNeverCompletesAutomatically() {
        assertEquals(PlayUpdateLogic.Action.SHOW_RESTART_BUTTON, PlayUpdateLogic.action(foreground = true, dialogOpen = true))
        assertEquals(PlayUpdateLogic.Action.WAIT_FOR_BACKGROUND, PlayUpdateLogic.action(foreground = true, dialogOpen = false))
    }

    @Test
    fun backgroundCompletesDownloadedUpdate() {
        assertEquals(PlayUpdateLogic.Action.COMPLETE_IN_BACKGROUND, PlayUpdateLogic.action(foreground = false, dialogOpen = false))
        assertEquals(PlayUpdateLogic.Action.COMPLETE_IN_BACKGROUND, PlayUpdateLogic.action(foreground = false, dialogOpen = true))
    }
}
