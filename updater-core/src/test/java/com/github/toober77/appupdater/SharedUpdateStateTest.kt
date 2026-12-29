package com.github.toober77.appupdater

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.FrameLayout
import android.widget.PopupMenu
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedUpdateStateTest {

    private class FakeUpdater(context: Context) : Updater(context) {
        var info: UpdateInfo? = UpdateInfo("v1.2.3", isNewer = false)
        var pending: ((CheckResult) -> Unit)? = null
        var quiet: ((Boolean) -> Unit)? = null
        var action: UpdateActionListener? = null
        override val source = UpdateSource.GITHUB
        override val currentVersion = "1.2.3"
        override fun hasUpdate() = info?.isNewer == true
        override fun cachedUpdateInfo() = info
        override fun checkQuietly(callback: (Boolean) -> Unit) { quiet = callback }
        override fun checkNow(callback: (CheckResult) -> Unit) { pending = callback }
        override fun startUpdate(activity: Activity, listener: UpdateActionListener?) { action = listener }
        override fun openReleasePage(context: Context) {}
        fun publish(download: UpdateDownloadState? = null) {
            if (download == null) publishUpdateState() else publishUpdateState(download)
        }
        fun completeCheck(version: String, newer: Boolean) {
            val next = UpdateInfo(version, isNewer = newer)
            info = next
            pending!!.invoke(CheckResult.Success(next))
        }
    }

    private val activityController = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = activityController.get()

    @After
    fun tearDown() {
        ReleaseNotes.clearCurrentNotesForTest()
        Updater.dialogPresenter = null
        activityController.pause().stop().destroy()
    }

    private class Entries(
        val about: AboutUpdateView,
        val menuIcon: UpdateIconView,
        val action: FrameLayout,
    )

    private fun entries(fake: FakeUpdater): Entries {
        Updater.registerFactory { fake }
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val about = AboutUpdateView(activity)
        root.addView(about)
        val menu = PopupMenu(activity, root).menu
        val item = menu.add("unused")
        UpdateMenuItem.bind(activity, item)
        val action = item.actionView as FrameLayout
        root.addView(action)
        return Entries(about, action.getChildAt(0) as UpdateIconView, action)
    }

    private fun idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun dialogCheck_updatesAllViewEntriesWithoutLeavingScreen() {
        val fake = FakeUpdater(activity)
        val e = entries(fake)
        assertFalse(e.about.isDotVisible())
        assertFalse(e.menuIcon.isDotVisible())

        fake.showDialog(activity)
        val dialog = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        fake.completeCheck("v2.0.0", true)
        dialog.dismiss()
        idle()

        assertTrue(e.about.isDotVisible())
        assertTrue(e.menuIcon.isDotVisible())
        assertEquals("目前 v1.2.3・有新版 v2.0.0", e.about.subtitleText().toString())
        assertTrue(e.action.contentDescription.toString().contains("有新版本可用"))
        assertFalse(dialog.isShowing)

        fake.showDialog(activity)
        fake.completeCheck("v1.2.3", false)
        ShadowAlertDialog.getLatestAlertDialog().dismiss()
        idle()
        assertFalse(e.about.isDotVisible())
        assertFalse(e.menuIcon.isDotVisible())
        assertEquals("目前 v1.2.3", e.about.subtitleText().toString())
    }

    @Test
    fun dialogResultAfterDismiss_stillUpdatesEntries() {
        val fake = FakeUpdater(activity)
        val e = entries(fake)
        fake.showDialog(activity)
        ShadowAlertDialog.getLatestAlertDialog().dismiss()
        idle()
        fake.completeCheck("v3.0.0", true)
        assertTrue(e.about.isDotVisible())
        assertTrue(e.menuIcon.isDotVisible())
        assertEquals("v3.0.0", fake.updateState.latestInfo?.latestVersion)
    }

    @Test
    fun publishedAndDownloadChanges_notifyOnlySameUpdater_andDetachUnsubscribes() {
        val fake = FakeUpdater(activity)
        val other = FakeUpdater(activity)
        val e = entries(fake)
        val events = mutableListOf<UpdateState>()
        val listener = UpdateStateListener { events.add(it) }
        fake.addUpdateStateListener(listener)

        other.info = UpdateInfo("v9.0.0", isNewer = true)
        other.publish()
        assertFalse(e.about.isDotVisible())

        fake.info = UpdateInfo("v2.1.0", isNewer = true)
        fake.publish()
        fake.publish()
        assertEquals(1, events.size)
        assertTrue(e.menuIcon.isDotVisible())

        fake.publish(UpdateDownloadState.DOWNLOADING)
        assertEquals(UpdateDownloadState.DOWNLOADING, fake.updateState.downloadState)
        assertEquals(2, events.size)

        val root = activity.findViewById<FrameLayout>(android.R.id.content).getChildAt(0) as FrameLayout
        root.removeView(e.about)
        root.removeView(e.action)
        fake.info = UpdateInfo("v1.2.3", isNewer = false)
        fake.publish()

        // 離開畫面後不再更新；重新加入時讀取最新共用狀態
        assertTrue(e.about.isDotVisible())
        root.addView(e.about)
        root.addView(e.action)
        assertFalse(e.about.isDotVisible())
        assertFalse(e.menuIcon.isDotVisible())

        fake.removeUpdateStateListener(listener)
        val count = events.size
        fake.info = UpdateInfo("v2.2.0", isNewer = true)
        fake.publish()
        assertEquals(count, events.size)
        assertTrue(e.about.isDotVisible())
    }
}
