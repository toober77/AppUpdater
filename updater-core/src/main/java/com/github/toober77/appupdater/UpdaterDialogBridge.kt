package com.github.toober77.appupdater

/** 僅供 AppUpdater 模組之間溝通，app 請勿使用。 */
interface UpdaterDialogState {
    val isUpdateDialogOpen: Boolean
}

/** 僅供 AppUpdater 模組之間溝通，app 請勿使用。 */
interface DeferredPlayInstall {
    fun hasDownloadedPlayUpdate(): Boolean
    fun restartForPlayUpdate(listener: UpdateActionListener?)
}

/** 僅供 AppUpdater 模組之間溝通，app 請勿使用。 */
object UpdaterDialogs {
    internal interface Observer {
        val owner: Updater
        val open: Boolean
        fun onPlayDownloadedChanged()
    }

    private val active = mutableListOf<Observer>()

    internal fun add(observer: Observer) {
        active.removeAll { !it.open }
        active.add(observer)
    }

    internal fun remove(observer: Observer) {
        active.remove(observer)
    }

    fun hasOpenDialog(updater: Updater): Boolean = active.any { it.owner === updater && it.open }

    fun notifyPlayDownloadedChanged(updater: Updater) {
        active.removeAll { !it.open }
        active.toList().forEach { if (it.owner === updater) it.onPlayDownloadedChanged() }
    }
}

/** 預設視窗的檢查與下載互斥狀態。 */
internal class UpdateDialogInteraction {
    var checking = false
        private set
    var downloading = false
        private set

    val canCheck: Boolean get() = !checking && !downloading
    val canStartUpdate: Boolean get() = !checking && !downloading

    fun beginCheck(): Boolean {
        if (!canCheck) return false
        checking = true
        return true
    }

    /** @return 是否可以將檢查結果套用到畫面 */
    fun finishCheck(): Boolean {
        checking = false
        return !downloading
    }

    fun beginDownload() {
        downloading = true
    }

    fun endDownload() {
        downloading = false
    }
}
