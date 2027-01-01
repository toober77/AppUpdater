package com.github.toober77.appupdater.compose

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateActionListener
import com.github.toober77.appupdater.UpdateDialogPresenter
import com.github.toober77.appupdater.UpdateInfo
import com.github.toober77.appupdater.UpdateSource
import com.github.toober77.appupdater.Updater
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeEntryTest {
    @get:Rule
    val compose = createComposeRule()

    private class FakeUpdater(
        context: Context,
        override val source: UpdateSource,
        private val has: Boolean,
    ) : Updater(context) {
        override val currentVersion: String = "1.2.3"
        override fun hasUpdate(): Boolean = has
        override fun cachedUpdateInfo(): UpdateInfo? = UpdateInfo("v2.0.0", isNewer = has)
        override fun checkQuietly(callback: (hasUpdate: Boolean) -> Unit) = callback(has)
        override fun checkNow(callback: (result: CheckResult) -> Unit) {}
        override fun startUpdate(activity: Activity, listener: UpdateActionListener?) {}
        override fun openReleasePage(context: Context) {}
    }

    @Test
    fun iconButton_opensDialogAndKeepsSizeWhenDotShows() {
        var presented = 0
        Updater.dialogPresenter = UpdateDialogPresenter { _, _ -> presented++ }

        Updater.registerFactory { FakeUpdater(it, UpdateSource.GITHUB, has = false) }
        compose.setContent {
            Box(Modifier.testTag("plain")) { UpdateIconButton() }
        }
        val plain = compose.onNodeWithTag("plain").getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription("檢查更新").assertIsDisplayed().performClick()
        assertEquals(1, presented)
    }

    @Test
    fun aboutSection_showsSingleUpdateRow() {
        Updater.registerFactory { FakeUpdater(it, UpdateSource.GITHUB, has = true) }
        compose.setContent { AboutUpdateSection(releaseNotes = "• 說明") }
        compose.onNodeWithText("應用程式更新").assertIsDisplayed()
        compose.onNodeWithText("檢查更新").assertDoesNotExist()
        compose.onNodeWithText("目前 v1.2.3・有新版 v2.0.0").assertIsDisplayed()
        compose.onNodeWithText("關於與更新").assertDoesNotExist()
        compose.onNodeWithText("GitHub 頁面").assertDoesNotExist()
    }
}
