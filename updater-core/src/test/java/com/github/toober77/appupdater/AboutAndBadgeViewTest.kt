package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AboutAndBadgeViewTest {

    private class FakeUpdater(
        context: Context,
        override val source: UpdateSource = UpdateSource.GITHUB,
        override val currentVersion: String = "1.2.3",
        var hasUpdateFlag: Boolean = false,
    ) : Updater(context) {
        var checkQuietlyCalls = 0
        var showDialogCalls = 0
        override fun hasUpdate(): Boolean = hasUpdateFlag
        override fun cachedUpdateInfo(): UpdateInfo? = null
        override fun checkQuietly(callback: (hasUpdate: Boolean) -> Unit) {
            checkQuietlyCalls++
            callback(hasUpdateFlag)
        }
        override fun checkNow(callback: (result: CheckResult) -> Unit) {
            callback(CheckResult.Success(UpdateInfo(currentVersion, isNewer = hasUpdateFlag)))
        }
        override fun startUpdate(activity: Activity, listener: UpdateActionListener?) {}
        override fun openReleasePage(context: Context) {}
    }

    @After
    fun tearDown() {
        ReleaseNotes.clearCurrentNotesForTest()
        Updater.dialogPresenter = null
    }

    @Test
    fun aboutView_showsVersionAndRedDotAndOpensDialogOnTap() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val fake = FakeUpdater(activity, hasUpdateFlag = true)
        var presented = 0
        Updater.dialogPresenter = UpdateDialogPresenter { _, _ -> presented++ }

        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(fake)
        view.configure(
            releaseNotes = "• 本版重點",
            githubRepo = "toober77/AppUpdater",
            checkQuietlyOnAttach = true,
        )

        assertTrue(view.versionText().toString().contains("v1.2.3"))
        assertTrue(view.isRedDotVisible())
        assertTrue(view.isGithubRowVisible())
        assertEquals("• 本版重點", ReleaseNotes.currentNotes(activity).toString())
        // 絕不自動跳出更新視窗
        assertEquals(0, presented)

        // 點擊「檢查更新」才開啟更新視窗
        view.performCheckUpdateClick()
        assertEquals(1, presented)
    }

    @Test
    fun aboutView_playFlavorWithoutRepoHidesGithubRow() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val fake = FakeUpdater(activity, source = UpdateSource.PLAY, hasUpdateFlag = false)

        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(fake)
        view.configure(checkQuietlyOnAttach = false)

        assertFalse(view.isRedDotVisible())
        assertFalse(view.isGithubRowVisible())
    }

    @Test
    fun updateBadge_wrapWithBadgeReplacesInParentAndTogglesDot() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = LinearLayout(activity)
        val icon = ImageButton(activity)
        parent.addView(icon)

        val handle = UpdateBadge.wrapWithBadge(icon)
        assertEquals(1, parent.childCount)
        assertEquals(handle.container, parent.getChildAt(0))
        assertEquals(View.GONE, handle.dotView.visibility)

        handle.setHasUpdate(true)
        assertEquals(View.VISIBLE, handle.dotView.visibility)

        handle.setHasUpdate(false)
        assertEquals(View.GONE, handle.dotView.visibility)
    }
}
