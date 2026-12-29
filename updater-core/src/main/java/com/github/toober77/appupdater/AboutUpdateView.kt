package com.github.toober77.appupdater

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 設定頁「關於與更新」自訂 View（零額外 UI 依賴，支援 XML 與程式建構，github／play 兩版共用）：
 * - 顯示目前版本名稱
 * - 單一「檢查更新」列（含小紅點；點了才開啟共用更新視窗，絕不自動跳出）
 * - 「GitHub 專案頁面」列（讀取 manifest meta-data GITHUB_REPO 或手動設定；play 版無設定時自動隱藏）
 * - 不另設「查看更新說明」列：本版更新內容整合在更新視窗內顯示
 */
class AboutUpdateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val titleView: TextView
    private val versionView: TextView
    private val checkRow: LinearLayout
    private val redDotView: View
    private val githubRow: LinearLayout

    private var explicitGithubRepo: String? = null
    private var checkQuietlyOnAttach: Boolean = true
    private var updaterOverride: Updater? = null

    init {
        orientation = VERTICAL
        val pad = dp(16)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0x0D000000)
        }

        titleView = TextView(context).apply {
            setText(R.string.appupdater_about_title)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        }
        addView(titleView)

        versionView = TextView(context).apply {
            textSize = 14f
            setPadding(0, 0, 0, dp(8))
        }
        addView(versionView)

        redDotView = UpdateBadge.createDotView(context, sizeDp = 8)
        checkRow = createActionRow(
            labelRes = R.string.appupdater_check,
            trailingView = redDotView,
            onClick = { openUpdateDialog() },
        )
        addView(checkRow)

        githubRow = createActionRow(
            labelRes = R.string.appupdater_github_page,
            trailingView = null,
            onClick = { openGithubPage() },
        )
        addView(githubRow)

        if (!isInEditMode) {
            refreshStaticViews()
        } else {
            versionView.text = context.getString(R.string.appupdater_current_version, "v1.0.0")
        }
    }

    /**
     * 設定本版更新說明（供更新視窗顯示）、GitHub repo 覆寫，以及是否於畫面附加時自動靜默檢查。
     */
    @JvmOverloads
    fun configure(
        releaseNotes: CharSequence? = null,
        releaseNotesRes: Int? = null,
        releaseNotesRawRes: Int? = null,
        githubRepo: String? = null,
        checkQuietlyOnAttach: Boolean = true,
    ) {
        when {
            releaseNotes != null -> ReleaseNotes.setCurrentNotes(releaseNotes)
            releaseNotesRes != null -> ReleaseNotes.setCurrentNotes(releaseNotesRes)
            releaseNotesRawRes != null -> ReleaseNotes.setCurrentNotesRaw(releaseNotesRawRes)
        }
        if (githubRepo != null) {
            explicitGithubRepo = githubRepo
        }
        this.checkQuietlyOnAttach = checkQuietlyOnAttach
        refreshStaticViews()
        refreshFromCache()
    }

    /** 供測試注入假 Updater */
    internal fun bindUpdaterForTest(updater: Updater) {
        updaterOverride = updater
        refreshStaticViews()
        refreshFromCache()
    }

    /** 依快取更新小紅點（不連網） */
    fun refreshFromCache() {
        val up = resolveUpdater() ?: return
        setHasUpdate(up.hasUpdate())
    }

    /** 主動執行一次靜默檢查（受每日節流限制）並更新小紅點 */
    fun checkQuietly() {
        val up = resolveUpdater() ?: return
        up.checkQuietly { hasUpdate -> setHasUpdate(hasUpdate) }
    }

    internal fun setHasUpdate(hasUpdate: Boolean) {
        redDotView.visibility = if (hasUpdate) View.VISIBLE else View.GONE
    }

    internal fun isRedDotVisible(): Boolean = redDotView.visibility == View.VISIBLE
    internal fun isGithubRowVisible(): Boolean = githubRow.visibility == View.VISIBLE
    internal fun versionText(): CharSequence = versionView.text
    internal fun performCheckUpdateClick() { checkRow.performClick() }
    internal fun performGithubClick() { githubRow.performClick() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isInEditMode) return
        refreshStaticViews()
        refreshFromCache()
        if (checkQuietlyOnAttach) {
            checkQuietly()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && !isInEditMode) {
            refreshFromCache()
        }
    }

    private fun refreshStaticViews() {
        val version = resolveUpdater()?.currentVersion ?: readVersionName()
        versionView.text = context.getString(
            R.string.appupdater_current_version,
            UpdateLogic.displayVersion(version),
        )
        val url = AboutUpdateLogic.resolveGithubUrl(context, explicitGithubRepo)
        githubRow.visibility = if (url != null) View.VISIBLE else View.GONE
    }

    private fun openUpdateDialog() {
        val activity = AboutUpdateLogic.findActivity(context) ?: return
        val up = resolveUpdater() ?: return
        up.showDialog(activity)
    }

    private fun openGithubPage() {
        val url = AboutUpdateLogic.resolveGithubUrl(context, explicitGithubRepo) ?: return
        AboutUpdateLogic.openUrl(context, url)
    }

    private fun resolveUpdater(): Updater? {
        updaterOverride?.let { return it }
        return try {
            Updater.get(context)
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun readVersionName(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun createActionRow(
        labelRes: Int,
        trailingView: View?,
        onClick: () -> Unit,
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            minimumHeight = dp(44)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            val out = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
                setBackgroundResource(out.resourceId)
            }
            setOnClickListener { onClick() }
        }
        val label = TextView(context).apply {
            setText(labelRes)
            textSize = 15f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(label)
        if (trailingView != null) {
            row.addView(trailingView)
        }
        return row
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
