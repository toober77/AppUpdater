package com.github.toober77.appupdater

import android.app.Activity
import android.app.AlertDialog

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * 預設更新視窗：目前版本、最新版本、狀態、更新說明、「檢查更新」、「下載並安裝」／「更新」、進度條。
 * 只會在 app 呼叫 [Updater.showDialog] 時出現。
 */
object DefaultUpdateDialog : UpdateDialogPresenter {

    override fun show(activity: Activity, updater: Updater) {
        if (activity.isFinishing || activity.isDestroyed) return
        Controller(activity, updater).open()
    }

    private class Controller(activity: Activity, private val updater: Updater) : UpdateActionListener, UpdaterDialogState, UpdaterDialogs.Observer {
        private val activityRef = WeakReference(activity)
        private val ctx = activity
        private val density = activity.resources.displayMetrics.density
        private fun dp(v: Int) = (v * density).toInt()

        private lateinit var dialog: AlertDialog
        private lateinit var latestText: TextView
        private lateinit var statusText: TextView
        private lateinit var notesText: TextView
        private lateinit var progress: ProgressBar
        private lateinit var checkButton: Button
        private lateinit var updateButton: Button
        private lateinit var pageButton: Button
        private lateinit var restartButton: Button

        private val interaction = UpdateDialogInteraction()
        private val checking get() = interaction.checking
        private val downloading get() = interaction.downloading
        private var dismissed = false
        private val deferredPlay get() = updater as? DeferredPlayInstall

        override val owner: Updater get() = updater
        override val open: Boolean get() = ::dialog.isInitialized && alive()
        override val isUpdateDialogOpen: Boolean get() = open
        private var statusOverride: String? = null

        fun open() {
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(8), dp(24), dp(4))
            }
            latestText = TextView(ctx).apply { textSize = 15f }
            statusText = TextView(ctx).apply { textSize = 14f; setPadding(0, dp(4), 0, dp(4)) }
            notesText = TextView(ctx).apply { textSize = 14f; setPadding(0, dp(4), 0, dp(4)) }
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
            root.addView(ScrollView(ctx).apply {
                addView(notesText)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            root.addView(progress)

            val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            checkButton = Button(ctx, null, android.R.attr.borderlessButtonStyle).apply {
                setText(R.string.appupdater_check)
                setOnClickListener { manualCheck() }
            }
            updateButton = Button(ctx).apply {
                setText(if (updater.source == UpdateSource.GITHUB) R.string.appupdater_download_install else R.string.appupdater_update)
                setOnClickListener { startUpdate() }
            }
            buttons.addView(checkButton)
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
            }
            dialog.show()
            UpdaterDialogs.add(this)
            render(updater.cachedUpdateInfo())
            // 使用者打開視窗＝主動查看，順便手動檢查一次以取得最新狀態
            manualCheck()
        }

        private fun alive(): Boolean {
            val a = activityRef.get() ?: return false
            return !dismissed && !a.isFinishing && !a.isDestroyed && dialog.isShowing
        }

        private fun manualCheck() {
            if (!interaction.beginCheck()) return
            statusOverride = null
            statusText.setText(R.string.appupdater_checking)
            syncButtons()
            try {
                updater.checkNow { result ->
                    val applyResult = interaction.finishCheck()
                    if (!alive()) return@checkNow
                    syncButtons()
                    if (!applyResult) return@checkNow
                    when (result) {
                        is CheckResult.Success -> render(result.info)
                        is CheckResult.Failed -> {
                            render(updater.cachedUpdateInfo())
                            if (deferredPlay?.hasDownloadedPlayUpdate() != true) {
                                statusText.setText(R.string.appupdater_check_failed)
                            }
                        }
                    }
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
            checkButton.isEnabled = interaction.canCheck
        }

        override fun onPlayDownloadedChanged() {
            if (!alive() || downloading) return
            render(updater.cachedUpdateInfo())
            if (checking && deferredPlay?.hasDownloadedPlayUpdate() != true) {
                statusText.setText(R.string.appupdater_checking)
            }
        }

        private fun render(info: UpdateInfo?) {
            if (info == null) {
                latestText.visibility = View.GONE
                statusText.setText(R.string.appupdater_not_checked)
                notesText.visibility = View.GONE
            } else {
                latestText.visibility = View.VISIBLE
                latestText.text = ctx.getString(R.string.appupdater_latest_version, info.latestVersion)
                statusText.setText(if (info.isNewer) R.string.appupdater_available else R.string.appupdater_up_to_date)
                if (info.notes.isNotBlank()) {
                    notesText.visibility = View.VISIBLE
                    notesText.text = info.notes
                } else {
                    notesText.visibility = View.GONE
                }
            }
            statusOverride?.let { statusText.text = it }
            val readyToRestart = deferredPlay?.hasDownloadedPlayUpdate() == true
            val has = info?.isNewer == true || readyToRestart
            updateButton.visibility = if (has && !readyToRestart) View.VISIBLE else View.GONE
            restartButton.visibility = if (readyToRestart) View.VISIBLE else View.GONE
            pageButton.visibility = if (has && updater.source == UpdateSource.GITHUB) View.VISIBLE else View.GONE
            if (readyToRestart) statusText.setText(R.string.appupdater_play_downloaded)
            syncButtons()
        }

        private fun startUpdate() {
            if (!interaction.canStartUpdate || !alive()) return
            val a = activityRef.get() ?: return
            statusOverride = null
            val play = deferredPlay
            if (play?.hasDownloadedPlayUpdate() == true) {
                play.restartForPlayUpdate(this)
            } else {
                updater.startUpdate(a, this)
            }
        }

        override fun onDownloadStarted(totalBytes: Long) {
            interaction.beginDownload()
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
            endDownload()
            if (alive()) dialog.dismiss()
        }

        override fun onAwaitingInstallPermission() {
            endDownload()
        }

        override fun onDownloadCancelled() {
            endDownload()
            if (alive()) statusText.setText(R.string.appupdater_download_cancelled)
        }

        override fun onFailed(message: String) {
            endDownload()
            if (alive()) statusText.text = message
        }
    }
}
