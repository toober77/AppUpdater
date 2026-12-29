package com.github.toober77.appupdater

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * 預設更新視窗：開啟時立即顯示目前版本與本版更新內容，同時於背景自動檢查更新。
 * - 已是最新版本：顯示「目前已是最新版本」與「本版更新內容」。
 * - 有新版本：顯示「新版 vX 更新內容」與更新／下載按鈕。
 * - 離線／檢查失敗：仍顯示「本版更新內容」與「重試」按鈕。
 * 只會在 app 呼叫 [Updater.showDialog] 時出現。
 */
object DefaultUpdateDialog : UpdateDialogPresenter {

    override fun show(activity: Activity, updater: Updater) {
        if (activity.isFinishing || activity.isDestroyed) return
        Controller(activity, updater).open()
    }

    private class Controller(activity: Activity, private val updater: Updater) :
        UpdateActionListener, UpdaterDialogState, UpdaterDialogs.Observer {
        private val activityRef = WeakReference(activity)
        private val ctx = activity
        private val density = activity.resources.displayMetrics.density
        private fun dp(v: Int) = (v * density).toInt()

        private lateinit var dialog: AlertDialog
        private lateinit var latestText: TextView
        private lateinit var statusText: TextView
        private lateinit var notesHeaderText: TextView
        private lateinit var notesScroll: ScrollView
        private lateinit var notesText: TextView
        private lateinit var progress: ProgressBar
        private lateinit var retryButton: Button
        private lateinit var updateButton: Button
        private lateinit var pageButton: Button
        private lateinit var restartButton: Button

        private val interaction = UpdateDialogInteraction()
        private val checking get() = interaction.checking
        private val downloading get() = interaction.downloading
        private var dismissed = false
        private var checkFailed = false
        private var latestInfo: UpdateInfo? = null
        private val localNotes: String? = ReleaseNotes.currentNotes(activity)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        private val deferredPlay get() = updater as? DeferredPlayInstall

        override val owner: Updater get() = updater
        override val open: Boolean get() = ::dialog.isInitialized && alive()
        override val isUpdateDialogOpen: Boolean get() = open

        fun open() {
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(8), dp(24), dp(4))
            }
            latestText = TextView(ctx).apply {
                textSize = 15f
                visibility = View.GONE
            }
            statusText = TextView(ctx).apply {
                textSize = 14f
                setPadding(0, dp(4), 0, dp(4))
            }
            notesHeaderText = TextView(ctx).apply {
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(8), 0, dp(2))
                visibility = View.GONE
            }
            notesText = TextView(ctx).apply {
                textSize = 14f
                setPadding(0, dp(2), 0, dp(4))
                setTextIsSelectable(true)
            }
            notesScroll = ScrollView(ctx).apply {
                addView(notesText)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                visibility = View.GONE
            }
            progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                visibility = View.GONE
            }
            root.addView(TextView(ctx).apply {
                textSize = 15f
                text = ctx.getString(R.string.appupdater_current_version, UpdateLogic.displayVersion(updater.currentVersion))
            })
            root.addView(latestText)
            root.addView(statusText)
            root.addView(notesHeaderText)
            root.addView(notesScroll)
            root.addView(progress)

            val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            retryButton = Button(ctx, null, android.R.attr.borderlessButtonStyle).apply {
                setText(R.string.appupdater_retry)
                visibility = View.GONE
                setOnClickListener { manualCheck() }
            }
            updateButton = Button(ctx).apply {
                setText(if (updater.source == UpdateSource.GITHUB) R.string.appupdater_download_install else R.string.appupdater_update)
                visibility = View.GONE
                setOnClickListener { startUpdate() }
            }
            buttons.addView(retryButton)
            buttons.addView(updateButton)
            root.addView(buttons)
            restartButton = Button(ctx).apply {
                setText(R.string.appupdater_restart_install)
                visibility = View.GONE
                setOnClickListener { startUpdate() }
            }
            root.addView(restartButton)
            pageButton = Button(ctx, null, android.R.attr.borderlessButtonStyle).apply {
                setText(if (updater.source == UpdateSource.GITHUB) R.string.appupdater_open_release_page else R.string.appupdater_open_play)
                visibility = View.GONE
                setOnClickListener { updater.openReleasePage(ctx) }
            }
            root.addView(pageButton)

            dialog = AlertDialog.Builder(ctx)
                .setTitle(R.string.appupdater_title)
                .setView(root)
                .setNegativeButton(R.string.appupdater_close, null)
                .create()
            dialog.setOnDismissListener {
                dismissed = true
                UpdaterDialogs.remove(this)
                if (downloading) updater.cancelUpdate()
                updater.refreshSharedState()
            }
            dialog.show()
            UpdaterDialogs.add(this)
            latestInfo = updater.cachedUpdateInfo()
            // 使用者打開視窗＝主動查看，立即顯示目前版本與本版更新內容並背景檢查
            manualCheck()
        }

        private fun alive(): Boolean {
            val a = activityRef.get() ?: return false
            return !dismissed && !a.isFinishing && !a.isDestroyed && dialog.isShowing
        }

        private fun manualCheck() {
            if (!interaction.beginCheck()) return
            checkFailed = false
            render()
            try {
                updater.checkNow { result ->
                    // 視窗已關閉也要更新共用狀態，讓所有入口同步
                    updater.refreshSharedState()
                    val applyResult = interaction.finishCheck()
                    if (!alive()) return@checkNow
                    syncButtons()
                    if (!applyResult) return@checkNow
                    when (result) {
                        is CheckResult.Success -> {
                            checkFailed = false
                            latestInfo = result.info
                        }
                        is CheckResult.Failed -> {
                            checkFailed = true
                            latestInfo = updater.cachedUpdateInfo()
                        }
                    }
                    render()
                }
            } catch (e: Exception) {
                interaction.finishCheck()
                if (alive()) syncButtons()
                throw e
            }
        }

        private fun syncButtons() {
            updateButton.isEnabled = interaction.canStartUpdate
            restartButton.isEnabled = interaction.canStartUpdate
            retryButton.isEnabled = interaction.canCheck
        }

        override fun onPlayDownloadedChanged() {
            if (!alive() || downloading) return
            latestInfo = updater.cachedUpdateInfo()
            render()
        }

        private fun render() {
            val state = DefaultUpdateDialogLogic.resolve(
                checking = checking,
                checkFailed = checkFailed,
                info = latestInfo,
                readyToRestart = deferredPlay?.hasDownloadedPlayUpdate() == true,
                localNotes = localNotes,
                source = updater.source,
            )

            if (state.showLatestVersion && latestInfo != null) {
                latestText.visibility = View.VISIBLE
                latestText.text = ctx.getString(R.string.appupdater_latest_version, latestInfo!!.latestVersion)
            } else {
                latestText.visibility = View.GONE
            }

            statusText.setText(
                when (state.statusMode) {
                    DefaultUpdateDialogLogic.StatusMode.CHECKING -> R.string.appupdater_checking
                    DefaultUpdateDialogLogic.StatusMode.PLAY_DOWNLOADED -> R.string.appupdater_play_downloaded
                    DefaultUpdateDialogLogic.StatusMode.AVAILABLE -> R.string.appupdater_available
                    DefaultUpdateDialogLogic.StatusMode.UP_TO_DATE -> R.string.appupdater_up_to_date
                    DefaultUpdateDialogLogic.StatusMode.CHECK_FAILED -> R.string.appupdater_check_failed
                },
            )

            when (state.notesMode) {
                DefaultUpdateDialogLogic.NotesMode.NONE -> {
                    notesHeaderText.visibility = View.GONE
                    notesScroll.visibility = View.GONE
                }
                DefaultUpdateDialogLogic.NotesMode.LOCAL -> {
                    notesHeaderText.visibility = View.VISIBLE
                    notesHeaderText.setText(R.string.appupdater_current_version_notes)
                    notesScroll.visibility = View.VISIBLE
                    notesText.text = state.notesText
                }
                DefaultUpdateDialogLogic.NotesMode.REMOTE -> {
                    notesHeaderText.visibility = View.VISIBLE
                    notesHeaderText.text = ctx.getString(
                        R.string.appupdater_new_version_notes,
                        latestInfo?.latestVersion ?: "",
                    )
                    notesScroll.visibility = View.VISIBLE
                    notesText.text = state.notesText
                }
            }

            updateButton.visibility = if (state.showUpdateButton) View.VISIBLE else View.GONE
            restartButton.visibility = if (state.showRestartButton) View.VISIBLE else View.GONE
            retryButton.visibility = if (state.showRetryButton) View.VISIBLE else View.GONE
            pageButton.visibility = if (state.showReleasePageButton) View.VISIBLE else View.GONE
            syncButtons()
        }

        private fun startUpdate() {
            if (!interaction.canStartUpdate || !alive()) return
            val a = activityRef.get() ?: return
            val play = deferredPlay
            if (play?.hasDownloadedPlayUpdate() == true) {
                play.restartForPlayUpdate(this)
            } else {
                updater.startUpdate(a, this)
            }
        }

        override fun onDownloadStarted(totalBytes: Long) {
            interaction.beginDownload()
            updater.refreshSharedState(UpdateDownloadState.DOWNLOADING)
            if (!alive()) return
            progress.visibility = View.VISIBLE
            progress.isIndeterminate = totalBytes <= 0
            progress.progress = 0
            syncButtons()
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setText(R.string.appupdater_cancel)
            onDownloadProgress(0, totalBytes)
        }

        override fun onDownloadProgress(downloadedBytes: Long, totalBytes: Long) {
            if (!alive() || !downloading) return
            if (totalBytes > 0) {
                progress.isIndeterminate = false
                progress.progress = ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                statusText.text = ctx.getString(
                    R.string.appupdater_downloading,
                    String.format(Locale.US, "%.1f / %.1f MB", downloadedBytes / 1048576.0, totalBytes / 1048576.0),
                )
            } else {
                progress.isIndeterminate = true
                statusText.text = ctx.getString(
                    R.string.appupdater_downloading_unknown,
                    String.format(Locale.US, "%.1f MB", downloadedBytes / 1048576.0),
                )
            }
        }

        private fun endDownload() {
            interaction.endDownload()
            if (!alive()) return
            progress.visibility = View.GONE
            syncButtons()
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setText(R.string.appupdater_close)
        }

        override fun onInstallLaunched() {
            updater.refreshSharedState(UpdateDownloadState.INSTALL_LAUNCHED)
            endDownload()
            if (alive()) dialog.dismiss()
        }

        override fun onAwaitingInstallPermission() {
            updater.refreshSharedState(UpdateDownloadState.AWAITING_INSTALL_PERMISSION)
            endDownload()
        }

        override fun onDownloadCancelled() {
            updater.refreshSharedState(UpdateDownloadState.CANCELLED)
            endDownload()
            if (alive()) statusText.setText(R.string.appupdater_download_cancelled)
        }

        override fun onFailed(message: String) {
            updater.refreshSharedState(UpdateDownloadState.FAILED)
            endDownload()
            if (alive()) statusText.text = message
        }
    }
}
