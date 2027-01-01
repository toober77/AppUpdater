package com.github.toober77.appupdater

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 設定頁底部的「應用程式更新」列（View 版，零額外 UI 依賴，github／play 共用）。版面由 lib 固定：
 * 更新圖示（有新版時右上角小紅點）＋「應用程式更新」＋「目前 vX.Y.Z」／「目前 vX.Y.Z・有新版 vA.B.C」。
 * 點擊開啟共用更新視窗；GitHub／Google Play 連結在視窗左下角，不在設定頁。
 *
 * 內容設定（不是外觀）：[setReleaseNotes]、[setReleaseNotesRes]、[setReleaseNotesRawRes]（提供給更新視窗的「本版更新內容」）、
 * [setAutoCheck]。
 * 絕不自動跳出更新視窗。
 */
class AboutUpdateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val checkRow: LinearLayout
    private val iconView: UpdateIconView
    private val subtitleView: TextView

    private var autoCheck = true
    private var updaterOverride: Updater? = null
    private var observedUpdater: Updater? = null
    private val stateListener = UpdateStateListener { renderState(it) }

    init {
        orientation = VERTICAL
        setPadding(0, dp(8), 0, dp(8))

        iconView = UpdateIconView(context)
        subtitleView = TextView(context).apply {
            textSize = 14f
            setTextColor(secondaryTextColor())
        }
        val texts = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                setText(R.string.appupdater_settings_row)
                textSize = 16f
                setTextColor(primaryTextColor())
            })
            addView(subtitleView)
        }
        checkRow = createRow(onClick = { openUpdateDialog() }).apply {
            addView(iconView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(16)
            })
            addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        addView(checkRow)

        if (isInEditMode) {
            subtitleView.text = context.getString(R.string.appupdater_version_current, "v1.0.0")
        } else {
            refresh()
        }
    }

    /** 本版更新說明，提供給更新視窗的「本版更新內容」 */
    fun setReleaseNotes(notes: CharSequence) {
        ReleaseNotes.setCurrentNotes(notes)
    }

    fun setReleaseNotesRes(notesRes: Int) {
        ReleaseNotes.setCurrentNotes(notesRes)
    }

    fun setReleaseNotesRawRes(rawRes: Int) {
        ReleaseNotes.setCurrentNotesRaw(rawRes)
    }

    @Deprecated("GitHub 連結已移到更新視窗左下角，這個方法不再有作用")
    @Suppress("UNUSED_PARAMETER")
    fun setGithubRepo(repo: String?) {
        // 僅保留給 v1.1.0 的 app 編譯，不再有作用
    }

    /** 是否在加入畫面時安靜檢查一次（預設 true）。 */
    fun setAutoCheck(enabled: Boolean) {
        autoCheck = enabled
    }

    internal fun bindUpdaterForTest(updater: Updater) {
        updaterOverride = updater
        if (isAttachedToWindow) observe()
        refresh()
    }

    /** 依快取更新小紅點與版本副標題（不連網） */
    fun refresh() {
        val up = resolveUpdater()
        up?.refreshSharedState()
        renderState(up?.updateState)
    }

    private fun renderState(state: UpdateState?) {
        val up = resolveUpdater()
        val has = state?.hasUpdate == true
        iconView.setHasUpdate(has)
        val current = up?.currentVersion ?: readVersionName()
        val latest = if (has) state?.latestInfo?.latestVersion else null
        subtitleView.text = UpdateEntryUi.versionSubtitle(context, current, latest, has)
    }

    private fun observe() {
        val up = resolveUpdater()
        if (observedUpdater !== up) {
            observedUpdater?.removeUpdateStateListener(stateListener)
            observedUpdater = up
            up?.addUpdateStateListener(stateListener)
        }
    }

    internal fun isDotVisible(): Boolean = iconView.isDotVisible()
    internal fun subtitleText(): CharSequence = subtitleView.text
    internal fun performCheckClick() { checkRow.performClick() }
    internal fun rowCount(): Int = (0 until childCount).count { getChildAt(it).visibility == View.VISIBLE }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isInEditMode) return
        observe()
        refresh()
        if (autoCheck) {
            resolveUpdater()?.checkQuietly { if (isAttachedToWindow) refresh() }
        }
    }

    override fun onDetachedFromWindow() {
        observedUpdater?.removeUpdateStateListener(stateListener)
        observedUpdater = null
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && !isInEditMode) refresh()
    }

    private fun openUpdateDialog() = UpdateEntryUi.openDialog(context, resolveUpdater())

    private fun resolveUpdater(): Updater? = updaterOverride ?: UpdateEntryUi.resolveUpdater(context)

    private fun readVersionName(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun createRow(onClick: () -> Unit): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        minimumHeight = dp(56)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        val out = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
            setBackgroundResource(out.resourceId)
        }
        setOnClickListener { onClick() }
    }

    private fun primaryTextColor(): Int = themeColor(android.R.attr.textColorPrimary, 0xFF212121.toInt())
    private fun secondaryTextColor(): Int = themeColor(android.R.attr.textColorSecondary, 0xFF616161.toInt())

    private fun themeColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        if (!context.theme.resolveAttribute(attr, tv, true)) return fallback
        if (tv.resourceId != 0) {
            return context.getColorStateList(tv.resourceId)?.defaultColor ?: fallback
        }
        return if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) tv.data else fallback
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
