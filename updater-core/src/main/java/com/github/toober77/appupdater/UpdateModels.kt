package com.github.toober77.appupdater

/** 發行管道 */
enum class UpdateSource { GITHUB, PLAY }

/** 一次檢查所得到的最新版本資訊 */
data class UpdateInfo(
    /** 顯示用版本，例如 "v1.2.0"；Play 只知道 versionCode 時為 "版本代碼 12" */
    val latestVersion: String,
    /** 更新說明（GitHub Release 的 body；Play 沒有提供，通常為空字串） */
    val notes: String = "",
    /** 發佈頁／商店頁網址 */
    val pageUrl: String? = null,
    /** 這個最新版本是否比目前安裝的版本新 */
    val isNewer: Boolean = false,
)

/** 手動檢查（[Updater.checkNow]）的結果 */
sealed class CheckResult {
    /** 是否有新版（失敗時為快取的狀態） */
    abstract val hasUpdate: Boolean

    /** 檢查成功，[info] 為最新版本資訊 */
    data class Success(val info: UpdateInfo) : CheckResult() {
        override val hasUpdate: Boolean get() = info.isNewer
    }

    /** 檢查失敗（離線、HTTP 錯誤、解析失敗…）；[cachedHasUpdate] 為上次成功檢查的結果 */
    data class Failed(val cachedHasUpdate: Boolean, val cause: Throwable? = null) : CheckResult() {
        override val hasUpdate: Boolean get() = cachedHasUpdate
    }
}

/** 下載／更新流程的進度回呼（自訂 UI 用；所有回呼都在主執行緒） */
interface UpdateActionListener {
    /** 開始下載（totalBytes 未知時為 -1） */
    fun onDownloadStarted(totalBytes: Long) {}
    fun onDownloadProgress(downloadedBytes: Long, totalBytes: Long) {}
    /** 下載完成，已叫出系統安裝畫面（GitHub）或 Play 更新畫面 */
    fun onInstallLaunched() {}
    /** 需要先允許「安裝未知的應用程式」，已顯示引導（GitHub） */
    fun onAwaitingInstallPermission() {}
    fun onDownloadCancelled() {}
    fun onFailed(message: String) {}
}
