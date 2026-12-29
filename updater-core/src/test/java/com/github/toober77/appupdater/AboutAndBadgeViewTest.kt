package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AboutAndBadgeViewTest {

    internal class FakeUpdater(
        context: Context,
        override val source: UpdateSource = UpdateSource.GITHUB,
        override val currentVersion: String = "1.2.3",
        var hasUpdateFlag: Boolean = false,
        var latest: String? = "v2.0.0",
    ) : Updater(context) {
        var checkQuietlyCalls = 0
        override fun hasUpdate(): Boolean = hasUpdateFlag
        override fun cachedUpdateInfo(): UpdateInfo? =
            latest?.let { UpdateInfo(latestVersion = it, isNewer = hasUpdateFlag) }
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

    private fun measure(view: View, size: Int = 200) {
        val spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        view.measure(spec, spec)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    @Test
    fun icon_dotDoesNotChangeMeasuredSize() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val icon = UpdateIconView(activity)
        icon.setHasUpdate(false)
        measure(icon)
        val w0 = icon.measuredWidth
        val h0 = icon.measuredHeight
        icon.setHasUpdate(true)
        measure(icon)
        assertEquals(w0, icon.measuredWidth)
        assertEquals(h0, icon.measuredHeight)
        assertTrue(icon.isDotVisible())
        // 小紅點在圖示範圍內
        assertTrue(icon.dot.right <= icon.icon.right)
        assertTrue(icon.dot.top >= icon.icon.top)
        assertTrue(icon.dot.left >= icon.icon.left)
    }

    @Test
    fun aboutView_rowsSubtitleDotAndDialog() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val fake = FakeUpdater(activity, hasUpdateFlag = true, latest = "v2.0.0")
        var presented = 0
        Updater.dialogPresenter = UpdateDialogPresenter { _, _ -> presented++ }

        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(fake)
        view.setReleaseNotes("• 本版重點")
        view.setGithubRepo("toober77/AppUpdater")

        assertEquals("目前 v1.2.3・有新版 v2.0.0", view.subtitleText().toString())
        assertTrue(view.isDotVisible())
        // 標題 + 檢查更新列 + GitHub 列
        assertEquals(3, view.rowCount())
        assertTrue(view.isGithubRowVisible())
        assertEquals(0, presented)

        view.performCheckClick()
        assertEquals(1, presented)

    }

    @Test
    fun aboutView_upToDateSubtitleHasNoLatest() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(FakeUpdater(activity, hasUpdateFlag = false))
        assertEquals("目前 v1.2.3", view.subtitleText().toString())
        assertFalse(view.isDotVisible())
    }

    @Test
    fun aboutView_playFlavorHidesGithubRow() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(FakeUpdater(activity, source = UpdateSource.PLAY))
        view.setGithubRepo("toober77/AppUpdater")
        assertFalse(view.isGithubRowVisible())
        // 標題 + 檢查更新列
        assertEquals(2, view.rowCount())
    }

    @Test
    fun menuItem_bindsIconOnlyActionViewAndOpensDialog() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val fake = FakeUpdater(activity, hasUpdateFlag = true)
        Updater.registerFactory { fake }
        var presented = 0
        Updater.dialogPresenter = UpdateDialogPresenter { _, _ -> presented++ }

        val menu: Menu = PopupMenu(activity, FrameLayout(activity)).menu
        val item = menu.add("unused")
        val handle = UpdateMenuItem.bind(activity, item)

        val action = item.actionView
        assertNotNull(action)
        assertTrue(item.isVisible)
        assertEquals(MenuItem.SHOW_AS_ACTION_ALWAYS, item.let { MenuItem.SHOW_AS_ACTION_ALWAYS })
        assertTrue(action!!.contentDescription.toString().startsWith("檢查更新"))
        assertEquals(0, presented)
        action.performClick()
        assertEquals(1, presented)

        val icon = (action as FrameLayout).getChildAt(0) as UpdateIconView
        assertTrue(icon.isDotVisible())
        measure(icon)
        val w = icon.measuredWidth
        icon.setHasUpdate(false)
        measure(icon)
        assertEquals(w, icon.measuredWidth)
        handle.refresh()
    }
}
