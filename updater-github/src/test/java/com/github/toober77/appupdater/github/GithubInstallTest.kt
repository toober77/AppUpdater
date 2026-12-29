package com.github.toober77.appupdater.github

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GithubInstallTest {
    @Test
    fun installsOnlyWhenNotCancelledAndDialogStillOpen() {
        assertFalse(GithubReleaseLogic.shouldAbortInstall(cancelled = false, dialogOpen = true))
        assertTrue(GithubReleaseLogic.shouldAbortInstall(cancelled = true, dialogOpen = true))
        assertTrue(GithubReleaseLogic.shouldAbortInstall(cancelled = false, dialogOpen = false))
        assertTrue(GithubReleaseLogic.shouldAbortInstall(cancelled = true, dialogOpen = false))
    }

    @Test
    fun customUiUsesCancellationFlag() {
        assertFalse(GithubReleaseLogic.shouldAbortInstall(cancelled = false, dialogOpen = null))
        assertTrue(GithubReleaseLogic.shouldAbortInstall(cancelled = true, dialogOpen = null))
    }
}
