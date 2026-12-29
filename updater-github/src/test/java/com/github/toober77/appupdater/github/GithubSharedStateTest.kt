package com.github.toober77.appupdater.github

import android.content.Context
import android.os.Looper
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateDownloadState
import com.github.toober77.appupdater.UpdateState
import com.github.toober77.appupdater.UpdateStateListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.security.cert.Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GithubSharedStateTest {
    private class Handler : URLStreamHandler() {
        fun open(url: URL): java.net.HttpURLConnection = openConnection(url) as java.net.HttpURLConnection
        override fun openConnection(url: URL): URLConnection = object : HttpsURLConnection(url) {
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
            override fun getResponseCode(): Int {
                if (fail) throw IOException("offline")
                return 200
            }
            override fun getInputStream() =
                if (url.host == "api.github.com") {
                    ByteArrayInputStream(
                        ("{\"tag_name\":\"" + tag + "\",\"body\":\"notes\",\"assets\":[{\"name\":\"Repo.apk\",\"browser_download_url\":\"https://download.example/Repo.apk\",\"size\":3}]}").toByteArray(),
                    )
                } else {
                    ByteArrayInputStream(byteArrayOf(1, 2, 3))
                }
            override fun getCipherSuite() = "TLS"
            override fun getLocalCertificates(): Array<Certificate> = emptyArray()
            override fun getServerCertificates(): Array<Certificate> = emptyArray()
        }
    }

    companion object {
        @Volatile var tag = "v99.0.0"
        @Volatile var fail = false

    }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("appupdater_github", Context.MODE_PRIVATE).edit().clear().commit()
        GithubUpdaterConfig.configure("toober77/Repo")
        tag = "v99.0.0"
        fail = false
    }

    @After
    fun tearDown() {
        GithubUpdaterConfig.configure("") 
    }

    private fun await(done: AtomicBoolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!done.get() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("callback timeout", done.get())
    }

    @Test
    fun quietManualChecksAndDownload_publishSharedState() {
        val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
        pkg.versionName = "1.0.0"
        shadowOf(context.packageManager).installPackage(pkg)
        val updater = GithubUpdater(context)
        updater.openHttpConnection = { url -> Handler().open(url) }
        val events = mutableListOf<UpdateState>()
        updater.addUpdateStateListener(UpdateStateListener { events.add(it) })
        assertFalse(updater.updateState.hasUpdate)

        var done = AtomicBoolean(false)
        updater.checkQuietly { done.set(true) }
        await(done)
        assertTrue(updater.updateState.hasUpdate)
        assertEquals("v99.0.0", updater.updateState.latestInfo?.latestVersion)

        tag = "v100.0.0"
        done = AtomicBoolean(false)
        updater.checkNow { done.set(true) }
        await(done)
        assertEquals("v100.0.0", updater.updateState.latestInfo?.latestVersion)

        fail = true
        done = AtomicBoolean(false)
        var failed = false
        updater.checkNow {
            failed = it is CheckResult.Failed
            done.set(true)
        }
        await(done)
        assertTrue(failed)
        assertEquals("v100.0.0", updater.updateState.latestInfo?.latestVersion)

        val activityController = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = activityController.get()
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        fail = true
        done = AtomicBoolean(false)
        updater.startUpdate(activity, object : com.github.toober77.appupdater.UpdateActionListener {
            override fun onFailed(message: String) { done.set(true) }
        })
        await(done)
        assertEquals(UpdateDownloadState.FAILED, updater.updateState.downloadState)
        assertTrue(events.any { it.downloadState == UpdateDownloadState.DOWNLOADING })
        assertEquals(UpdateDownloadState.FAILED, events.last().downloadState)
        activityController.pause().stop().destroy()
    }
}
