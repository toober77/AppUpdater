package com.github.toober77.appupdater.play

import android.content.Context
import android.os.Looper
import com.github.toober77.appupdater.UpdateDownloadState
import com.github.toober77.appupdater.UpdateState
import com.github.toober77.appupdater.UpdateStateListener
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaySharedStateTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun checksAndFlexibleDownload_publishSharedState() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("appupdater_play", Context.MODE_PRIVATE).edit().clear().commit()
        val updater = PlayUpdater(context)
        val fake = FakeAppUpdateManager(context)
        val field = PlayUpdater::class.java.getDeclaredField("manager" + "\u0024" + "delegate")
        field.isAccessible = true
        field.set(updater, lazyOf(fake))

        val events = mutableListOf<UpdateState>()
        updater.addUpdateStateListener(UpdateStateListener { events.add(it) })
        assertFalse(updater.updateState.hasUpdate)

        fake.setUpdateNotAvailable()
        updater.checkQuietly {}
        idle()
        assertFalse(updater.updateState.hasUpdate)

        fake.setUpdateAvailable(100, com.google.android.play.core.install.model.AppUpdateType.FLEXIBLE)
        updater.checkNow {}
        idle()
        assertTrue(updater.updateState.hasUpdate)
        assertEquals("版本代碼 100", updater.updateState.latestInfo?.latestVersion)

        val controller = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        updater.startUpdate(controller.get())
        idle()
        fake.userAcceptsUpdate()
        fake.downloadStarts()
        idle()
        fake.downloadCompletes()
        idle()

        assertTrue(updater.hasDownloadedPlayUpdate())
        assertEquals(UpdateDownloadState.DOWNLOADED, updater.updateState.downloadState)
        assertTrue(events.any { it.downloadState == UpdateDownloadState.DOWNLOADED })
        controller.pause().stop().destroy()
    }
}
