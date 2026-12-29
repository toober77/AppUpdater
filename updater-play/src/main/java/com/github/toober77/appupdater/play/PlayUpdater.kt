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
import com.github.toober77.appupdater.CheckResult
import com.github.toober77.appupdater.UpdateActionListener
import com.github.toober77.appupdater.UpdateInfo
import com.github.toober77.appupdater.UpdateLogic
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
class PlayUpdater(context: Context) : Updater(context) {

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
        return prefs.getBoolean(KEY_HAS_UPDATE, false) && code > currentVersionCode
    }

    override fun hasUpdate(): Boolean = cachedHasUpdate()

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
        prefs.edit()
            .putBoolean(KEY_HAS_UPDATE, available && code > currentVersionCode)
            .putLong(KEY_AVAILABLE_CODE, code)
            .apply()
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
            val has = hasUpdate()
            runOnMain { callback(has) }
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
                // 先前已下載完成的彈性更新：直接完成安裝
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    manager.completeUpdate()
                    listener?.onInstallLaunched()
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
                if (type == AppUpdateType.FLEXIBLE) watchFlexibleDownload(listener)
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

    /** 彈性更新下載完成後，請 Play 完成安裝（重新啟動 app） */
    private fun watchFlexibleDownload(listener: UpdateActionListener?) {
        installListener?.let { manager.unregisterListener(it) }
        val l = object : InstallStateUpdatedListener {
            override fun onStateUpdate(state: com.google.android.play.core.install.InstallState) {
                when (state.installStatus()) {
                    InstallStatus.DOWNLOADING -> listener?.onDownloadProgress(state.bytesDownloaded(), state.totalBytesToDownload())
                    InstallStatus.DOWNLOADED -> {
                        manager.unregisterListener(this)
                        installListener = null
                        manager.completeUpdate()
                    }
                    InstallStatus.FAILED, InstallStatus.CANCELED -> {
                        manager.unregisterListener(this)
                        installListener = null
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
        const val REQUEST_CODE = 0x4155
    }
}
