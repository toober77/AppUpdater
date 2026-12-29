package com.github.toober77.appupdater

/** 下載／安裝流程的狀態 */
enum class UpdateDownloadState {
    IDLE,
    DOWNLOADING,
    AWAITING_INSTALL_PERMISSION,
    DOWNLOADED,
    INSTALL_LAUNCHED,
    CANCELLED,
    FAILED,
}

/** 同一個 [Updater] 的所有更新入口共用的最後已知狀態 */
data class UpdateState(
    /** 是否有新版（小紅點） */
    val hasUpdate: Boolean,
    /** 最後一次成功檢查到的版本資訊 */
    val latestInfo: UpdateInfo?,
    /** 下載／安裝狀態 */
    val downloadState: UpdateDownloadState = UpdateDownloadState.IDLE,
)

/** [Updater] 共用狀態變更通知，一律在主執行緒呼叫 */
fun interface UpdateStateListener {
    fun onUpdateStateChanged(state: UpdateState)
}
