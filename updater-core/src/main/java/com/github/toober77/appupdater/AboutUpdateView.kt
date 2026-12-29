package com.github.toober77.appupdater

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 設定頁底部的「關於與更新」區塊（View 版，零額外 UI 依賴，github／play 共用）。版面由 lib 固定：
 * - 標題「關於與更新」
 * - 第 1 列：更新圖示（有新版時右上角小紅點）＋「檢查更新」＋「目前 vX.Y.Z」／「目前 vX.Y.Z・有新版 vA.B.C」。點擊開啟共用更新視窗。
 * - 第 2 列：「GitHub 頁面」，只在 github 版且有設定 GITHUB_REPO 時顯示，play 版隱藏。
 *
 * 內容設定（不是外觀）：[setReleaseNotes]、[setReleaseNotesRes]、[setReleaseNotesRawRes]（提供給更新視窗的「本版更新內容」）、
 * [setGithubRepo]、[setAutoCheck]。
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
    private val githubRow: LinearLayout

    private var explicitGithubRepo: String? = null
    private var autoCheck = true
    private var updaterOverride: Updater? = null
    private var observedUpdater: Updater? = null
    private val stateListener = UpdateStateListener { renderState(it) }

    init {
        orientation = VERTICAL
        setPadding(0, dp(8), 0, dp(8))

        addView(TextView(context).apply {
            setText(R.string.appupdater_about_title)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(secondaryTextColor())
            setPadding(dp(16), dp(12), dp(16), dp(4))
        })

        iconView = UpdateIconView(context)
        subtitleView = TextView(context).apply {
            textSize = 14f
            setTextColor(secondaryTextColor())
        }
        val texts = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                setText(R.string.appupdater_check)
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

        githubRow = createRow(onClick = { openGithubPage() }).apply {
            addView(spacerForIcon())
            addView(TextView(context).apply {
                setText(R.string.appupdater_github_page)
                textSize = 16f
                setTextColor(primaryTextColor())
            })
        }
        addView(githubRow)

        if (isInEditMode) {
            subtitleView.text = context.getString(R.string.appupdater_version_current, "v1.0.0")
            githubRow.visibility = View.GONE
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

    /** 覆寫 GitHub repo（例如 "toober77/MobileBarcode"）；預設讀 manifest meta-data */
    fun setGithubRepo(repo: String?) {
        explicitGithubRepo = repo
        refresh()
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
        githubRow.visibility = if (githubUrl() != null) View.VISIBLE else View.GONE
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
    internal fun isGithubRowVisible(): Boolean = githubRow.visibility == View.VISIBLE
    internal fun subtitleText(): CharSequence = subtitleView.text
    internal fun performCheckClick() { checkRow.performClick() }
    internal fun performGithubClick() { githubRow.performClick() }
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

    private fun githubUrl(): String? {
        val up = resolveUpdater() ?: return null
        if (up.source != UpdateSource.GITHUB) return null
        return AboutUpdateLogic.resolveGithubUrl(context, explicitGithubRepo)
    }

    private fun openGithubPage() {
        val url = githubUrl() ?: return
        AboutUpdateLogic.openUrl(context, url)
    }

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

    /** 讓 GitHub 列文字與第 1 列標題對齊（圖示寬度＋間距） */
    private fun spacerForIcon(): View = View(context).apply {
        layoutParams = LayoutParams(dp(UpdateEntryUi.ICON_DP) + dp(16), 1)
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
