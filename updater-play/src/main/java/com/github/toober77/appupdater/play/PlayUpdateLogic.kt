package com.github.toober77.appupdater.play

/** Play 下載完成後的狀態判斷，不含 Android UI。 */
internal object PlayUpdateLogic {
    enum class Action { SHOW_RESTART_BUTTON, WAIT_FOR_BACKGROUND, COMPLETE_IN_BACKGROUND }

    fun isDownloaded(downloaded: Boolean, availableCode: Long, currentCode: Long): Boolean =
        downloaded && (availableCode <= 0L || availableCode > currentCode)

    fun hasUpdate(available: Boolean, downloaded: Boolean, availableCode: Long, currentCode: Long): Boolean =
        isDownloaded(downloaded, availableCode, currentCode) || (available && availableCode > currentCode)

    fun action(foreground: Boolean, dialogOpen: Boolean): Action = when {
        !foreground -> Action.COMPLETE_IN_BACKGROUND
        dialogOpen -> Action.SHOW_RESTART_BUTTON
        else -> Action.WAIT_FOR_BACKGROUND
    }
}
