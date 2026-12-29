package com.github.toober77.appupdater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    private val day = UpdateLogic.DAY_MS

    @Test
    fun throttle_neverChecked_checks() {
        assertTrue(UpdateLogic.shouldAutoCheck(0L, 1_000_000L))
    }

    @Test
    fun throttle_withinDay_skips() {
        val last = 10 * day
        assertFalse(UpdateLogic.shouldAutoCheck(last, last + day - 1))
        assertFalse(UpdateLogic.shouldAutoCheck(last, last + 60_000))
    }

    @Test
    fun throttle_afterDay_checks() {
        val last = 10 * day
        assertTrue(UpdateLogic.shouldAutoCheck(last, last + day))
        assertTrue(UpdateLogic.shouldAutoCheck(last, last + 3 * day))
    }

    @Test
    fun throttle_clockMovedBack_checks() {
        val last = 10 * day
        assertTrue(UpdateLogic.shouldAutoCheck(last, last - 5 * day))
    }

    @Test
    fun launcherDetection() {
        val main = ReleaseNotesLogic.ACTION_MAIN
        val launcher = setOf(ReleaseNotesLogic.CATEGORY_LAUNCHER)
        assertTrue(ReleaseNotesLogic.isLauncherLaunch(main, launcher))
        assertFalse(ReleaseNotesLogic.isLauncherLaunch(main, emptySet()))
        assertFalse(ReleaseNotesLogic.isLauncherLaunch(main, null))
        assertFalse(ReleaseNotesLogic.isLauncherLaunch("android.intent.action.SEND", launcher))
        assertFalse(ReleaseNotesLogic.isLauncherLaunch("android.intent.action.VIEW", null))
        assertFalse(ReleaseNotesLogic.isLauncherLaunch(null, launcher))
    }

    @Test
    fun notes_firstInstall_recordsOnly() {
        val d = ReleaseNotesLogic.decide(isLauncherLaunch = true, freshCreate = true, seenVersionCode = null, currentVersionCode = 3)
        assertFalse(d.show)
        assertTrue(d.recordVersion)
    }

    @Test
    fun notes_afterUpgrade_showsOnce() {
        val d = ReleaseNotesLogic.decide(true, true, seenVersionCode = 3, currentVersionCode = 4)
        assertTrue(d.show)
        assertTrue(d.recordVersion)
        val again = ReleaseNotesLogic.decide(true, true, seenVersionCode = 4, currentVersionCode = 4)
        assertFalse(again.show)
    }

    @Test
    fun notes_notFromLauncher_neverShowsNorRecords() {
        val d = ReleaseNotesLogic.decide(isLauncherLaunch = false, freshCreate = true, seenVersionCode = 3, currentVersionCode = 4)
        assertEquals(ReleaseNotesLogic.Decision(show = false, recordVersion = false), d)
        val first = ReleaseNotesLogic.decide(isLauncherLaunch = false, freshCreate = true, seenVersionCode = null, currentVersionCode = 4)
        assertEquals(ReleaseNotesLogic.Decision(show = false, recordVersion = false), first)
    }

    @Test
    fun notes_recreated_doesNotShow() {
        val d = ReleaseNotesLogic.decide(isLauncherLaunch = true, freshCreate = false, seenVersionCode = 3, currentVersionCode = 4)
        assertFalse(d.show)
        assertFalse(d.recordVersion)
    }

    @Test
    fun notes_downgrade_recordsWithoutShowing() {
        val d = ReleaseNotesLogic.decide(true, true, seenVersionCode = 5, currentVersionCode = 4)
        assertFalse(d.show)
        assertTrue(d.recordVersion)
    }
}
