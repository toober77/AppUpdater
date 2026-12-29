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

/** 預設更新視窗的純狀態判斷（可單元測試）。 */
internal object DefaultUpdateDialogLogic {
    enum class StatusMode { CHECKING, PLAY_DOWNLOADED, AVAILABLE, UP_TO_DATE, CHECK_FAILED }
    enum class NotesMode { NONE, LOCAL, REMOTE }

    data class RenderState(
        val statusMode: StatusMode,
        val showLatestVersion: Boolean,
        val notesMode: NotesMode,
        val notesText: String,
        val showUpdateButton: Boolean,
        val showRestartButton: Boolean,
        val showRetryButton: Boolean,
        val showReleasePageButton: Boolean,
    )

    fun resolve(
        checking: Boolean,
        checkFailed: Boolean,
        info: UpdateInfo?,
        readyToRestart: Boolean,
        localNotes: String?,
        source: UpdateSource,
    ): RenderState {
        val cleanLocal = localNotes?.trim().orEmpty()
        val remoteNotes = info?.notes?.trim().orEmpty()

        if (readyToRestart) {
            val notesMode = when {
                remoteNotes.isNotEmpty() -> NotesMode.REMOTE
                cleanLocal.isNotEmpty() -> NotesMode.LOCAL
                else -> NotesMode.NONE
            }
            return RenderState(
                statusMode = StatusMode.PLAY_DOWNLOADED,
                showLatestVersion = info != null,
                notesMode = notesMode,
                notesText = if (notesMode == NotesMode.REMOTE) remoteNotes else cleanLocal,
                showUpdateButton = false,
                showRestartButton = true,
                showRetryButton = false,
                showReleasePageButton = false,
            )
        }

        if (checking) {
            return RenderState(
                statusMode = StatusMode.CHECKING,
                showLatestVersion = false,
                notesMode = if (cleanLocal.isNotEmpty()) NotesMode.LOCAL else NotesMode.NONE,
                notesText = cleanLocal,
                showUpdateButton = false,
                showRestartButton = false,
                showRetryButton = false,
                showReleasePageButton = false,
            )
        }

        if (checkFailed) {
            return RenderState(
                statusMode = StatusMode.CHECK_FAILED,
                showLatestVersion = false,
                notesMode = if (cleanLocal.isNotEmpty()) NotesMode.LOCAL else NotesMode.NONE,
                notesText = cleanLocal,
                showUpdateButton = false,
                showRestartButton = false,
                showRetryButton = true,
                showReleasePageButton = false,
            )
        }

        if (info?.isNewer == true) {
            return RenderState(
                statusMode = StatusMode.AVAILABLE,
                showLatestVersion = true,
                notesMode = if (remoteNotes.isNotEmpty()) NotesMode.REMOTE else NotesMode.NONE,
                notesText = remoteNotes,
                showUpdateButton = true,
                showRestartButton = false,
                showRetryButton = false,
                showReleasePageButton = source == UpdateSource.GITHUB,
            )
        }

        return RenderState(
            statusMode = StatusMode.UP_TO_DATE,
            showLatestVersion = false,
            notesMode = if (cleanLocal.isNotEmpty()) NotesMode.LOCAL else NotesMode.NONE,
            notesText = cleanLocal,
            showUpdateButton = false,
            showRestartButton = false,
            showRetryButton = false,
            showReleasePageButton = false,
        )
    }
}
