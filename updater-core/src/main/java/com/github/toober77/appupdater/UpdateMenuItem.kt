package com.github.toober77.appupdater

import android.app.Activity
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout

/**
 * 主畫面工具列的更新入口（只給沒有設定頁的 app）：只有圖示、沒有文字、永遠顯示。
 * 有新版時在圖示右上角疊上小紅點（不改變大小）；點擊開啟共用更新視窗，不會自動跳出。
 *
 * 在 menu XML 將該項目設為 `app:showAsAction="always"`（或 `android:showAsAction="always"`），
 * 並在 `onCreateOptionsMenu` 呼叫 [bind]。
 */
object UpdateMenuItem {
    class Handle internal constructor(
        private val activity: Activity,
        private val iconView: UpdateIconView,
        private val updater: Updater?,
    ) {
        private val action: View get() = iconView.parent as View
        private var observing = false
        private val stateListener = UpdateStateListener { state -> render(state) }

        internal fun attachObservation(view: View) {
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    observe()
                    refresh()
                }

                override fun onViewDetachedFromWindow(v: View) {
                    stopObserving()
                }
            })
            if (view.isAttachedToWindow) observe()
        }

        private fun observe() {
            val up = updater ?: return
            if (!observing) {
                observing = true
                up.addUpdateStateListener(stateListener)
            }
        }

        internal fun stopObserving() {
            if (observing) {
                updater?.removeUpdateStateListener(stateListener)
                observing = false
            }
        }

        /** 依快取更新小紅點（不連網） */
        fun refresh() {
            val up = updater
            up?.refreshSharedState()
            render(up?.updateState)
        }

        private fun render(state: UpdateState?) {
            if (activity.isDestroyed) {
                stopObserving()
                return
            }
            val has = state?.hasUpdate == true
            iconView.setHasUpdate(has)
            action.contentDescription = description(has)
        }

        /** 安靜檢查一次（每天最多連網一次）並更新小紅點 */
        fun checkQuietly() {
            val up = updater ?: return
            up.checkQuietly {
                if (!activity.isDestroyed) refresh()
            }
        }

        private fun description(has: Boolean): String {
            val base = activity.getString(R.string.appupdater_check)
            return if (has) base + "，" + activity.getString(R.string.appupdater_update_available_badge) else base
        }
    }

    /** 綁定工具列選單項目：設定圖示 ActionView、點擊開啟更新視窗，並安靜檢查一次 */
    @JvmStatic
    fun bind(activity: Activity, item: MenuItem): Handle {
        (item.actionView?.getTag(R.id.appupdater_update_menu_handle) as? Handle)?.stopObserving()
        val updater = UpdateEntryUi.resolveUpdater(activity)
        val icon = UpdateIconView(activity)
        val touch = UpdateEntryUi.dp(activity, 48)
        val action = FrameLayout(activity).apply {
            minimumWidth = touch
            minimumHeight = touch
            isClickable = true
            isFocusable = true
            contentDescription = activity.getString(R.string.appupdater_check)
            tooltipText = activity.getString(R.string.appupdater_check)
            addView(
                icon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER,
                ),
            )
            setOnClickListener { UpdateEntryUi.openDialog(activity, updater) }
        }
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        item.actionView = action
        item.isVisible = true
        val handle = Handle(activity, icon, updater)
        action.setTag(R.id.appupdater_update_menu_handle, handle)
        handle.attachObservation(action)
        handle.refresh()
        handle.checkQuietly()
        return handle
    }
}
