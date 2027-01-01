package com.github.toober77.appupdater

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.TextView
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
class LabelsAndCompatibilityTest {

    private fun texts(view: View): List<String> {
        val own = if (view is TextView) listOf(view.text.toString()) else emptyList()
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
    }

    @Test
    fun settingsRowAndToolbarHaveSeparateLabels_andDeprecatedSetterIsNoOp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val fake = AboutAndBadgeViewTest.FakeUpdater(activity)
        Updater.registerFactory { fake }

        val view = AboutUpdateView(activity)
        view.bindUpdaterForTest(fake)
        val before = texts(view)
        assertTrue(before.contains("應用程式更新"))
        assertFalse(before.contains("檢查更新"))

        @Suppress("DEPRECATION")
        view.setGithubRepo("toober77/Other")
        @Suppress("DEPRECATION")
        view.setGithubRepo(null)
        assertEquals(before, texts(view))
        assertEquals(1, view.rowCount())

        val menu = PopupMenu(activity, FrameLayout(activity)).menu
        val item = menu.add("unused")
        item.title = activity.getString(R.string.appupdater_check)
        UpdateMenuItem.bind(activity, item)
        val action = item.actionView!!
        assertEquals("檢查更新", action.contentDescription.toString())
        assertEquals("檢查更新", action.tooltipText.toString())
        assertEquals("檢查更新", item.title.toString())

        assertEquals("檢查更新", activity.getString(R.string.appupdater_check))
        assertEquals("應用程式更新", activity.getString(R.string.appupdater_settings_row))
    }

    @Test
    @Suppress("DEPRECATION")
    fun removedV110HelpersAndStringsRemainForCompatibility() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertEquals("https://github.com/toober77/AppUpdater", AboutUpdateLogic.githubProjectUrl("toober77/AppUpdater"))
        assertEquals("https://github.com/toober77/AppUpdater", AboutUpdateLogic.resolveGithubUrl(activity, "toober77/AppUpdater"))
        assertEquals("com.github.toober77.appupdater.GITHUB_REPO", AboutUpdateLogic.META_GITHUB_REPO)
        assertEquals("關於與更新", activity.getString(R.string.appupdater_about_title))
        assertEquals("GitHub 頁面", activity.getString(R.string.appupdater_github_page))
        assertEquals("在 GitHub 查看發佈頁", activity.getString(R.string.appupdater_open_release_page))
    }
}
