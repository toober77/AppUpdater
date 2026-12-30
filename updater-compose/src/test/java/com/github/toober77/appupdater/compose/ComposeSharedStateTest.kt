package com.github.toober77.appupdater.compose

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateActionListener
import com.github.toober77.appupdater.UpdateInfo
import com.github.toober77.appupdater.UpdateSource
import com.github.toober77.appupdater.Updater
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeSharedStateTest {
    @get:Rule
    val compose = createComposeRule()

    private class FakeUpdater(context: Context) : Updater(context) {
        var info: UpdateInfo? = null
        var pending: ((CheckResult) -> Unit)? = null
        override val source = UpdateSource.GITHUB
        override val currentVersion = "1.2.3"
        override fun hasUpdate() = info?.isNewer == true
        override fun cachedUpdateInfo() = info
        override fun checkQuietly(callback: (Boolean) -> Unit) = callback(hasUpdate())
        override fun checkNow(callback: (CheckResult) -> Unit) { pending = callback }
        override fun startUpdate(activity: Activity, listener: UpdateActionListener?) {}
        override fun openReleasePage(context: Context) {}
        fun publish() = publishUpdateState()
    }

    @Test
    fun dialogCheck_updatesComposeEntriesOnSameScreen() {
        lateinit var fake: FakeUpdater
        Updater.dialogPresenter = null
        Updater.registerFactory { context -> FakeUpdater(context).also { fake = it } }
        val visible = mutableStateOf(true)
        compose.setContent {
            Updater.get(LocalContext.current)
            if (visible.value) {
                Column {
                    UpdateIconButton()
                    AboutUpdateSection()
                }
            }
        }
        compose.onNodeWithContentDescription("應用程式更新").assertIsDisplayed()
        compose.onNodeWithText("目前 v1.2.3").assertIsDisplayed()

        compose.onNodeWithContentDescription("應用程式更新").performClick()
        compose.runOnIdle {
            fake.info = UpdateInfo("v2.0.0", isNewer = true)
            fake.pending!!.invoke(CheckResult.Success(fake.info!!))
            ShadowAlertDialog.getLatestAlertDialog().dismiss()
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("應用程式更新，有新版本可用").assertIsDisplayed()
        compose.onNodeWithText("目前 v1.2.3・有新版 v2.0.0").assertIsDisplayed()

        compose.runOnIdle {
            fake.info = UpdateInfo("v2.1.0", isNewer = true)
            fake.publish()
        }
        compose.onNodeWithText("目前 v1.2.3・有新版 v2.1.0").assertIsDisplayed()

        compose.runOnIdle {
            fake.info = UpdateInfo("v1.2.3", isNewer = false)
            fake.publish()
        }
        compose.onNodeWithContentDescription("應用程式更新").assertIsDisplayed()
        compose.onNodeWithText("目前 v1.2.3").assertIsDisplayed()

        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle {
            fake.info = UpdateInfo("v3.0.0", isNewer = true)
            fake.publish()
        }
        assertEquals("v3.0.0", fake.updateState.latestInfo?.latestVersion)
    }
}
