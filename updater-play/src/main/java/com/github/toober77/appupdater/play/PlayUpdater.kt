package com.github.toober77.appupdater.play

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.github.toober77.appupdater.DeferredPlayInstall
import com.github.toober77.appupdater.UpdaterDialogState
import com.github.toober77.appupdater.UpdaterDialogs
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateActionListener
import com.github.toober77.appupdater.UpdateInfo
import com.github.toober77.appupdater.UpdateLogic
import com.github.toober77.appupdater.UpdateDownloadState
import com.github.toober77.appupdater.UpdateSource
import com.github.toober77.appupdater.Updater
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/** 啟動時註冊 Play 版實作（由 manifest 以類別名稱載入，不需反射） */
class PlayUpdaterInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        Updater.registerFactory { PlayUpdater(it) }
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/**
 * Google Play 版本的 [Updater]：用 Play In-App Updates 查詢是否有新版；
 * 使用者按下「更新」才叫出 Play 的更新畫面，無法使用時改開 Play 商店頁。
 * 不下載 APK，也不需要 REQUEST_INSTALL_PACKAGES。
 */
class PlayUpdater(context: Context) : Updater(context), DeferredPlayInstall {

    override val source: UpdateSource = UpdateSource.PLAY

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("appupdater_play", Context.MODE_PRIVATE)

    private val manager by lazy { AppUpdateManagerFactory.create(appContext) }

    private val currentVersionCode: Long = try {
        val pi = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (e: PackageManager.NameNotFoundException) {
        -1L
    }

    override val currentVersion: String = try {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "?"
    } catch (e: PackageManager.NameNotFoundException) {
        "?"
    }

    private fun cachedAvailableCode(): Long = prefs.getLong(KEY_AVAILABLE_CODE, -1L)

    private fun cachedHasUpdate(): Boolean {
        val code = cachedAvailableCode()
        return hasDownloadedPlayUpdate() || (prefs.getBoolean(KEY_HAS_UPDATE, false) && code > currentVersionCode)
    }

    override fun hasDownloadedPlayUpdate(): Boolean =
        prefs.contains(KEY_DOWNLOADED_FROM) &&
            prefs.getLong(KEY_DOWNLOADED_FROM, Long.MIN_VALUE) == currentVersionCode

    override fun hasUpdate(): Boolean {
        val has = cachedHasUpdate()
        if (hasDownloadedPlayUpdate()) runOnMain { observeProcess() }
        return has
    }

    override fun cachedUpdateInfo(): UpdateInfo? {
        if (!prefs.contains(KEY_HAS_UPDATE)) return null
        val code = cachedAvailableCode()
        return UpdateInfo(
            latestVersion = if (code > 0) "版本代碼 $code" else UpdateLogic.displayVersion(currentVersion),
            notes = "",
            pageUrl = playWebUrl(),
            isNewer = cachedHasUpdate(),
        )
    }

    private fun store(info: AppUpdateInfo) {
        val available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
            info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        val code = info.availableVersionCode().toLong()
        val downloaded = PlayUpdateLogic.isDownloaded(
            info.installStatus() == InstallStatus.DOWNLOADED, code, currentVersionCode,
        )
        val edit = prefs.edit()
            .putBoolean(KEY_HAS_UPDATE, PlayUpdateLogic.hasUpdate(available, downloaded, code, currentVersionCode))
            .putLong(KEY_AVAILABLE_CODE, code)
        if (downloaded) {
            edit.putLong(KEY_DOWNLOADED_FROM, currentVersionCode)
        } else {
            edit.remove(KEY_DOWNLOADED_FROM)
        }
        if (!downloaded && info.installStatus() in listOf(
                InstallStatus.INSTALLED, InstallStatus.FAILED, InstallStatus.CANCELED,
            )) {
            edit.putBoolean(KEY_FLEXIBLE_PENDING, false)
        }
        edit.apply()
        if (downloaded) publishUpdateState(UpdateDownloadState.DOWNLOADED) else publishUpdateState()
        runOnMain {
            if (downloaded) observeProcess()
            UpdaterDialogs.notifyPlayDownloadedChanged(this)
        }
    }

    private fun query(onDone: (AppUpdateInfo?, Exception?) -> Unit) {
        try {
            manager.appUpdateInfo
                .addOnSuccessListener { onDone(it, null) }
                .addOnFailureListener { onDone(null, it) }
        } catch (e: Exception) {
            onDone(null, e)
        }
    }

    override fun checkQuietly(callback: (hasUpdate: Boolean) -> Unit) {
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (!UpdateLogic.shouldAutoCheck(last, System.currentTimeMillis())) {
            // 下載可能在行程結束期間完成；向本機 Play 同步下載狀態，不改變每日檢查時間
            query { info, _ ->
                if (info != null && (info.installStatus() == InstallStatus.DOWNLOADED ||
                        hasDownloadedPlayUpdate() || prefs.getBoolean(KEY_FLEXIBLE_PENDING, false))) {
                    store(info)
                }
                val has = hasUpdate()
                runOnMain { callback(has) }
            }
            return
        }
        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        query { info, _ ->
            if (info != null) store(info)
            val has = hasUpdate()
            runOnMain { callback(has) }
        }
    }

    override fun checkNow(callback: (result: CheckResult) -> Unit) {
        query { info, err ->
            val result = if (info != null) {
                store(info)
                prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                CheckResult.Success(cachedUpdateInfo() ?: UpdateInfo(UpdateLogic.displayVersion(currentVersion), isNewer = false))
            } else {
                CheckResult.Failed(hasUpdate(), err)
            }
            runOnMain { callback(result) }
        }
    }

    private var installListener: InstallStateUpdatedListener? = null

    override fun startUpdate(activity: Activity, listener: UpdateActionListener?) {
        query { info, _ ->
            runOnMain {
                if (activity.isFinishing || activity.isDestroyed) return@runOnMain
                if (info == null) {
                    openReleasePage(activity)
                    listener?.onInstallLaunched()
                    return@runOnMain
                }
                store(info)
                // 先前已下載完成的彈性更新
                if (hasDownloadedPlayUpdate() && info.installStatus() == InstallStatus.DOWNLOADED) {
                    if (listener is UpdaterDialogState) {
                        // 預設視窗改顯示重新啟動按鈕，等使用者點擊
                        UpdaterDialogs.notifyPlayDownloadedChanged(this)
                    } else {
                        // 保留自訂畫面：使用者主動呼叫 startUpdate 才完成安裝
                        restartForPlayUpdate(listener)
                    }
                    return@runOnMain
                }
                val available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                if (!available) {
                    openReleasePage(activity)
                    listener?.onInstallLaunched()
                    return@runOnMain
                }
                val type = when {
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
                    info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
                    else -> null
                }
                if (type == null) {
                    openReleasePage(activity)
                    listener?.onInstallLaunched()
                    return@runOnMain
                }
                if (type == AppUpdateType.FLEXIBLE) {
                    prefs.edit().putBoolean(KEY_FLEXIBLE_PENDING, true).apply()
                    observeProcess()
                    watchFlexibleDownload(listener)
                    publishUpdateState(UpdateDownloadState.DOWNLOADING)
                }
                try {
                    val started = manager.startUpdateFlowForResult(
                        info,
                        activity,
                        AppUpdateOptions.newBuilder(type).build(),
                        REQUEST_CODE,
                    )
                    if (started) listener?.onInstallLaunched() else {
                        openReleasePage(activity)
                        listener?.onInstallLaunched()
                    }
                } catch (e: Exception) {
                    openReleasePage(activity)
                    listener?.onInstallLaunched()
                }
            }
        }
    }

    private var lifecycleObserver: DefaultLifecycleObserver? = null
    private var completionInProgress = false

    private fun isForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun observeProcess() {
        if (lifecycleObserver != null) return
        val observer = object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (hasDownloadedPlayUpdate()) {
                    complete(userInitiated = false, listener = null)
                }
            }
        }
        lifecycleObserver = observer
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
    }

    private fun handleDownloaded() {
        when (PlayUpdateLogic.action(isForeground(), UpdaterDialogs.hasOpenDialog(this))) {
            PlayUpdateLogic.Action.SHOW_RESTART_BUTTON -> UpdaterDialogs.notifyPlayDownloadedChanged(this)
            PlayUpdateLogic.Action.WAIT_FOR_BACKGROUND -> observeProcess()
            PlayUpdateLogic.Action.COMPLETE_IN_BACKGROUND -> complete(userInitiated = false, listener = null)
        }
    }

    /** 只有使用者點擊預設視窗的重新啟動按鈕時呼叫。 */
    override fun restartForPlayUpdate(listener: UpdateActionListener?) {
        runOnMain {
            if (hasDownloadedPlayUpdate()) complete(userInitiated = true, listener = listener)
        }
    }

    private fun complete(userInitiated: Boolean, listener: UpdateActionListener?) {
        if (completionInProgress || !hasDownloadedPlayUpdate()) return
        if (!userInitiated && isForeground()) return
        completionInProgress = true
        try {
            manager.completeUpdate()
                .addOnFailureListener {
                    completionInProgress = false
                    runOnMain { listener?.onFailed("無法完成更新，請稍後再試") }
                }
            listener?.onInstallLaunched()
        } catch (e: Exception) {
            completionInProgress = false
            listener?.onFailed("無法完成更新，請稍後再試")
        }
    }

    /** 彈性更新下載完成後不在前景自動重啟 app。 */
    private fun watchFlexibleDownload(listener: UpdateActionListener?) {
        installListener?.let { manager.unregisterListener(it) }
        val l = object : InstallStateUpdatedListener {
            override fun onStateUpdate(state: com.google.android.play.core.install.InstallState) {
                runOnMain {
                    when (state.installStatus()) {
                        InstallStatus.DOWNLOADING -> listener?.onDownloadProgress(state.bytesDownloaded(), state.totalBytesToDownload())
                        InstallStatus.DOWNLOADED -> {
                            manager.unregisterListener(this)
                            if (installListener === this) installListener = null
                            prefs.edit()
                                .putLong(KEY_DOWNLOADED_FROM, currentVersionCode)
                                .putBoolean(KEY_HAS_UPDATE, true)
                                .apply()
                            publishUpdateState(UpdateDownloadState.DOWNLOADED)
                            observeProcess()
                            handleDownloaded()
                        }
                        InstallStatus.FAILED, InstallStatus.CANCELED -> {
                            manager.unregisterListener(this)
                            if (installListener === this) installListener = null
                            prefs.edit()
                                .putBoolean(KEY_FLEXIBLE_PENDING, false)
                                .remove(KEY_DOWNLOADED_FROM)
                                .apply()
                            publishUpdateState(
                                if (state.installStatus() == InstallStatus.FAILED) UpdateDownloadState.FAILED
                                else UpdateDownloadState.CANCELLED,
                            )
                        }
                    }
                }
            }
        }
        installListener = l
        manager.registerListener(l)
    }

    private fun playWebUrl() = "https://play.google.com/store/apps/details?id=" + appContext.packageName

    override fun openReleasePage(context: Context) {
        val pkg = appContext.packageName
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                    .setPackage("com.android.vending")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(playWebUrl())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
                // 沒有可用的商店或瀏覽器
            }
        } catch (e: Exception) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(playWebUrl())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
            }
        }
    }

    private companion object {
        const val KEY_LAST_CHECK = "last_check_ms"
        const val KEY_HAS_UPDATE = "has_update"
        const val KEY_AVAILABLE_CODE = "available_version_code"
        const val KEY_DOWNLOADED_FROM = "downloaded_from_version_code"
        const val KEY_FLEXIBLE_PENDING = "flexible_pending"
        const val REQUEST_CODE = 0x4155
    }
}
