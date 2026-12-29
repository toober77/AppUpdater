package com.github.toober77.appupdater.github

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.FileProvider
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateActionListener
import com.github.toober77.appupdater.UpdateInfo
import com.github.toober77.appupdater.UpdateLogic
import com.github.toober77.appupdater.UpdateDownloadState
import com.github.toober77.appupdater.UpdateSource
import com.github.toober77.appupdater.Updater
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean

/** 專用的 FileProvider，避免和 app 自己的 FileProvider 類別衝突 */
class AppUpdaterFileProvider : FileProvider()

/** 啟動時註冊 GitHub 版實作（由 manifest 以類別名稱載入，不需反射） */
class GithubUpdaterInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        Updater.registerFactory { GithubUpdater(it) }
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/** 設定 GitHub repo */
object GithubUpdaterConfig {
    /** manifest meta-data 名稱：`<meta-data android:name="com.github.toober77.appupdater.GITHUB_REPO" android:value="toober77/MobileBarcode" />` */
    const val META_REPO = "com.github.toober77.appupdater.GITHUB_REPO"

    @Volatile
    internal var repoOverride: String? = null

    @Volatile
    internal var assetPrefixOverride: String? = null

    /**
     * 程式內設定 repo（例如 "toober77/MobileBarcode"），優先於 manifest meta-data。
     * [apkNamePrefix] 為挑選 APK 附件時偏好的檔名前綴，預設為 repo 名稱（"MobileBarcode"）。
     */
    @JvmStatic
    @JvmOverloads
    fun configure(repo: String, apkNamePrefix: String? = null) {
        repoOverride = repo
        assetPrefixOverride = apkNamePrefix
    }
}

class DownloadCancelledException : IOException("cancelled")

/** GitHub Releases 版本的 [Updater] */
class GithubUpdater(context: Context) : Updater(context) {

    override val source: UpdateSource = UpdateSource.GITHUB

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("appupdater_github", Context.MODE_PRIVATE)

    override val currentVersion: String = try {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "?"
    } catch (e: PackageManager.NameNotFoundException) {
        "?"
    }

    private val checkLock = Any()
    internal var openHttpConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }

    /** repo，例如 "toober77/MobileBarcode"；未設定時為 null */
    val repo: String?
        get() = GithubUpdaterConfig.repoOverride ?: readManifestRepo()

    private fun readManifestRepo(): String? = try {
        val ai = appContext.packageManager.getApplicationInfo(appContext.packageName, PackageManager.GET_META_DATA)
        ai.metaData?.getString(GithubUpdaterConfig.META_REPO)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    private val assetPrefix: String?
        get() = GithubUpdaterConfig.assetPrefixOverride ?: repo?.substringAfterLast('/')

    // ---------------- cache ----------------

    private fun cached(): GithubRelease? {
        val tag = prefs.getString(KEY_TAG, null) ?: return null
        return GithubRelease(
            tagName = tag,
            notes = prefs.getString(KEY_NOTES, "").orEmpty(),
            htmlUrl = prefs.getString(KEY_PAGE, null),
            apkUrl = prefs.getString(KEY_APK_URL, null),
            apkName = prefs.getString(KEY_APK_NAME, null),
            apkSize = prefs.getLong(KEY_APK_SIZE, -1L),
        )
    }

    private fun cache(r: GithubRelease) {
        prefs.edit().apply {
            putString(KEY_TAG, r.tagName)
            putString(KEY_NOTES, r.notes)
            if (r.htmlUrl != null) putString(KEY_PAGE, r.htmlUrl) else remove(KEY_PAGE)
            if (r.apkUrl != null) putString(KEY_APK_URL, r.apkUrl) else remove(KEY_APK_URL)
            if (r.apkName != null) putString(KEY_APK_NAME, r.apkName) else remove(KEY_APK_NAME)
            putLong(KEY_APK_SIZE, r.apkSize)
        }.apply()
    }

    private fun GithubRelease.toInfo() = UpdateInfo(
        latestVersion = UpdateLogic.displayVersion(tagName),
        notes = notes,
        pageUrl = htmlUrl ?: repo?.let { "https://github.com/$it/releases" },
        isNewer = GithubReleaseLogic.isNewer(tagName, currentVersion),
    )

    override fun hasUpdate(): Boolean = cached()?.let { GithubReleaseLogic.isNewer(it.tagName, currentVersion) } == true

    override fun cachedUpdateInfo(): UpdateInfo? = cached()?.toInfo()

    // ---------------- check ----------------

    override fun checkQuietly(callback: (hasUpdate: Boolean) -> Unit) {
        executor.execute {
            synchronized(checkLock) {
                val last = prefs.getLong(KEY_LAST_CHECK, 0L)
                if (UpdateLogic.shouldAutoCheck(last, System.currentTimeMillis())) {
                    // 不論成功失敗都記錄時間，避免離線時每次開啟都重試
                    prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                    try {
                        cache(fetchLatest())
                    } catch (e: Exception) {
                        // 安靜略過
                    }
                }
            }
            val has = hasUpdate()
            publishUpdateState()
            runOnMain { callback(has) }
        }
    }

    override fun checkNow(callback: (result: CheckResult) -> Unit) {
        executor.execute {
            val result: CheckResult = try {
                val r = synchronized(checkLock) {
                    fetchLatest().also {
                        cache(it)
                        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                    }
                }
                CheckResult.Success(r.toInfo())
            } catch (e: Exception) {
                CheckResult.Failed(hasUpdate(), e)
            }
            publishUpdateState()
            runOnMain { callback(result) }
        }
    }

    private fun fetchLatest(): GithubRelease {
        val r = repo ?: throw IOException("尚未設定 GitHub repo（manifest meta-data ${GithubUpdaterConfig.META_REPO} 或 GithubUpdaterConfig.configure）")
        val c = openHttpConnection(URL(GithubReleaseLogic.latestReleaseUrl(r)))
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", userAgent())
            val code = c.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > MAX_JSON_CHARS) throw IOException("response too large")
                }
                sb.toString()
            }
            return GithubReleaseLogic.parseLatestRelease(text, assetPrefix) ?: throw IOException("無法解析 Release 資訊")
        } finally {
            c.disconnect()
        }
    }

    private fun userAgent() = "AppUpdater-" + appContext.packageName

    // ---------------- download & install ----------------

    private val cancelled = AtomicBoolean(false)
    @Volatile
    private var downloadCancelled = AtomicBoolean(false)
    private val downloading = AtomicBoolean(false)

    @Volatile
    private var activeConn: HttpURLConnection? = null

    private var pendingPermission: PendingInstall? = null
    private var lifecycleRegistered = false

    private class PendingInstall(
        val activity: WeakReference<Activity>,
        val listener: UpdateActionListener?,
        val downloaded: File?,
        val token: AtomicBoolean? = null,
    )

    override fun startUpdate(activity: Activity, listener: UpdateActionListener?) {
        val release = cached()
        if (release == null || !GithubReleaseLogic.isNewer(release.tagName, currentVersion)) {
            listener?.onFailed("目前沒有可安裝的新版本")
            return
        }
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            askInstallPermission(activity, listener, downloaded = null)
            return
        }
        downloadAndInstall(activity, release, listener)
    }

    override fun cancelUpdate() {
        cancelled.set(true)
        downloadCancelled.set(true)
        try { activeConn?.disconnect() } catch (_: Exception) {}
    }

    private fun dialogOpen(listener: UpdateActionListener?): Boolean? =
        (listener as? com.github.toober77.appupdater.UpdaterDialogState)?.isUpdateDialogOpen

    private fun abortInstall(file: File, listener: UpdateActionListener?) {
        downloading.set(false)
        file.delete()
        publishUpdateState(UpdateDownloadState.CANCELLED)
        listener?.onDownloadCancelled()
    }

    private fun askInstallPermission(
        activity: Activity,
        listener: UpdateActionListener?,
        downloaded: File?,
        token: AtomicBoolean? = null,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val label = appContext.applicationInfo.loadLabel(appContext.packageManager).toString()
        AlertDialog.Builder(activity)
            .setTitle(com.github.toober77.appupdater.R.string.appupdater_unknown_sources_title)
            .setMessage(activity.getString(com.github.toober77.appupdater.R.string.appupdater_unknown_sources_message, label))
            .setPositiveButton(com.github.toober77.appupdater.R.string.appupdater_go_settings) { _, _ ->
                pendingPermission = PendingInstall(WeakReference(activity), listener, downloaded, token)
                registerResumeCallback()
                try {
                    activity.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + appContext.packageName)),
                    )
                } catch (e: Exception) {
                    pendingPermission = null
                    listener?.onFailed(activity.getString(com.github.toober77.appupdater.R.string.appupdater_unknown_sources_unavailable))
                }
            }
            .setNegativeButton(com.github.toober77.appupdater.R.string.appupdater_cancel, null)
            .show()
        publishUpdateState(UpdateDownloadState.AWAITING_INSTALL_PERMISSION)
        listener?.onAwaitingInstallPermission()
    }

    private fun registerResumeCallback() {
        if (lifecycleRegistered) return
        val app = appContext as? Application ?: return
        lifecycleRegistered = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                val p = pendingPermission ?: return
                val origin = p.activity.get()
                // 從設定頁回來時可能是重建後的新實例，所以用類別比對
                if (origin != null && origin !== a && origin.javaClass != a.javaClass) return
                pendingPermission = null
                if (!appContext.packageManager.canRequestPackageInstalls()) return
                val target = a
                val file = p.downloaded
                if (file != null && file.isFile) {
                    val token = p.token
                    if (token?.get() == true) {
                        abortInstall(file, p.listener)
                        return
                    }
                    if (origin != null && origin === a) {
                        launchInstaller(target, file, p.listener, token, checkDialog = true)
                    } else {
                        // 前往設定後 Activity 已重建：保留原本繼續安裝的行為
                        launchInstaller(target, file, p.listener, token, checkDialog = false)
                    }
                } else {
                    val release = cached() ?: return
                    val originalListener = p.listener
                    // 從權限設定返回且 Activity 已重建時，舊視窗已消失；保留原本繼續更新的行為
                    val resumedListener =
                        if (origin !== a && originalListener is com.github.toober77.appupdater.UpdaterDialogState) {
                            object : UpdateActionListener by originalListener {}
                        } else {
                            originalListener
                        }
                    if (GithubReleaseLogic.isNewer(release.tagName, currentVersion)) downloadAndInstall(target, release, resumedListener)
                }
            }

            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun downloadAndInstall(activity: Activity, release: GithubRelease, listener: UpdateActionListener?) {
        val url = release.apkUrl
        if (url == null) {
            listener?.onFailed("這個版本沒有提供 APK 檔，請到 GitHub 發佈頁查看")
            return
        }
        if (!downloading.compareAndSet(false, true)) return
        val token = AtomicBoolean(false)
        downloadCancelled = token
        cancelled.set(false)
        publishUpdateState(UpdateDownloadState.DOWNLOADING)
        val activityRef = WeakReference(activity)
        listener?.onDownloadStarted(release.apkSize)
        executor.execute {
            val dir = File(appContext.cacheDir, "updates")
            var target: File? = null
            try {
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val name = (release.apkName ?: ("update-" + UpdateLogic.displayVersion(release.tagName) + ".apk"))
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val dest = File(dir, name)
                target = dest
                download(url, dest, release.apkSize) { d, t ->
                    runOnMain { listener?.onDownloadProgress(d, t) }
                }
                runOnMain {
                    if (GithubReleaseLogic.shouldAbortInstall(token.get(), dialogOpen(listener))) {
                        abortInstall(dest, listener)
                        return@runOnMain
                    }
                    downloading.set(false)
                    val a = activityRef.get()
                    if (a == null || a.isFinishing || a.isDestroyed) {
                        publishUpdateState(UpdateDownloadState.DOWNLOADED)
                        listener?.onFailed("畫面已關閉，請重新操作")
                        return@runOnMain
                    }
                    val canInstall = appContext.packageManager.canRequestPackageInstalls()
                    if (GithubReleaseLogic.shouldAbortInstall(token.get(), dialogOpen(listener))) {
                        abortInstall(dest, listener)
                        return@runOnMain
                    }
                    if (!canInstall) {
                        askInstallPermission(a, listener, downloaded = dest, token = token)
                    } else {
                        launchInstaller(a, dest, listener, token)
                    }
                }
            } catch (e: Throwable) {
                target?.delete()
                File(dir, (target?.name ?: "") + ".part").delete()
                val wasCancelled = cancelled.get() || e is DownloadCancelledException
                downloading.set(false)
                runOnMain {
                    publishUpdateState(if (wasCancelled) UpdateDownloadState.CANCELLED else UpdateDownloadState.FAILED)
                    if (wasCancelled) listener?.onDownloadCancelled() else listener?.onFailed(errorMessage(e))
                }
            }
        }
    }

    private fun download(url: String, dest: File, expectedSize: Long, onProgress: (Long, Long) -> Unit) {
        if (!url.startsWith("https://")) throw IOException("只允許 https 下載")
        val part = File(dest.parentFile, dest.name + ".part")
        var u = url
        var hops = 0
        try {
            while (true) {
                if (cancelled.get()) throw DownloadCancelledException()
                val c = openHttpConnection(URL(u))
                activeConn = c
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", userAgent())
                val code = c.responseCode
                if (code in 300..399 && hops < 6) {
                    val loc = c.getHeaderField("Location") ?: throw IOException("轉址缺少 Location")
                    c.disconnect()
                    val next = URL(URL(u), loc)
                    if (next.protocol != "https") throw IOException("不允許非 https 轉址")
                    u = next.toString()
                    hops++
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
                val total = c.contentLengthLong
                var read = 0L
                onProgress(0, total)
                c.inputStream.use { inp ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var lastReport = 0L
                        while (true) {
                            if (cancelled.get()) throw DownloadCancelledException()
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            read += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 120) {
                                lastReport = now
                                onProgress(read, total)
                            }
                        }
                    }
                }
                c.disconnect()
                if (cancelled.get()) throw DownloadCancelledException()
                if (total > 0 && read != total) throw IOException("下載不完整")
                if (expectedSize > 0 && read != expectedSize) throw IOException("下載大小不符")
                if (read <= 0) throw IOException("下載內容是空的")
                if (!part.renameTo(dest)) throw IOException("無法儲存下載檔")
                onProgress(read, total)
                return
            }
        } catch (e: Throwable) {
            part.delete()
            if (cancelled.get()) throw DownloadCancelledException()
            throw e
        } finally {
            activeConn = null
        }
    }

    private fun launchInstaller(
        activity: Activity,
        file: File,
        listener: UpdateActionListener?,
        token: AtomicBoolean? = null,
        checkDialog: Boolean = true,
    ) {
        try {
            val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".appupdater.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (GithubReleaseLogic.shouldAbortInstall(
                    token?.get() == true,
                    if (checkDialog) dialogOpen(listener) else null,
                )) {
                abortInstall(file, listener)
                return
            }
            activity.startActivity(intent)
            publishUpdateState(UpdateDownloadState.INSTALL_LAUNCHED)
            listener?.onInstallLaunched()
        } catch (e: ActivityNotFoundException) {
            listener?.onFailed("無法開啟系統安裝畫面")
        } catch (e: Exception) {
            listener?.onFailed("無法開啟系統安裝畫面")
        }
    }

    override fun openReleasePage(context: Context) {
        val url = cached()?.htmlUrl ?: repo?.let { "https://github.com/$it/releases" } ?: return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            // 沒有瀏覽器時略過
        }
    }

    private fun errorMessage(e: Throwable): String = when (e) {
        is UnknownHostException -> "下載失敗：無法連上網路"
        is IOException -> when {
            e.message?.contains("ENOSPC") == true -> "下載失敗：儲存空間不足"
            e.message?.startsWith("HTTP ") == true -> "下載失敗（" + e.message + "）"
            e.message == "下載大小不符" || e.message == "下載不完整" -> "下載失敗：檔案不完整，請再試一次"
            else -> "下載失敗，請稍後再試"
        }
        else -> "下載失敗，請稍後再試"
    }

    private companion object {
        const val KEY_LAST_CHECK = "last_check_ms"
        const val KEY_TAG = "latest_tag"
        const val KEY_NOTES = "latest_notes"
        const val KEY_PAGE = "latest_page"
        const val KEY_APK_URL = "latest_apk_url"
        const val KEY_APK_NAME = "latest_apk_name"
        const val KEY_APK_SIZE = "latest_apk_size"
        const val MAX_JSON_CHARS = 512 * 1024
    }
}
