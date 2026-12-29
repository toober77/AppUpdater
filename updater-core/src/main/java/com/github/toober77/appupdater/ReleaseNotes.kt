package com.github.toober77.appupdater

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView

/**
 * 「更新說明／新功能」視窗。說明內容打包在 app 內（字串、字串資源或 raw 資源），
 * GitHub 版與 Play 版共用同一份，離線也看得到。
 *
 * 不打擾原則：只有「從桌面圖示正常開啟」而且是更新後第一次開，才會顯示一次。
 * 點圖示就直接執行動作的 app（ScreenLock、SharpQRLauncher 類型）不要呼叫
 * [showIfLaunchedFromLauncher]，只在設定頁用 [show] 提供「查看更新說明」。
 */
object ReleaseNotes {

    private const val PREFS = "appupdater_release_notes"
    private const val KEY_SEEN_VERSION = "seen_version_code"

    /** 全域覆寫預設的更新說明視窗 */
    @JvmStatic
    var presenter: ReleaseNotesPresenter? = null

    @Volatile
    private var currentNotesLoader: ((Context) -> CharSequence)? = null

    /** 登記本版更新說明，供預設更新視窗在「目前已是最新版本」或檢查失敗時顯示 */
    @JvmStatic
    fun setCurrentNotes(notes: CharSequence) {
        currentNotesLoader = { notes }
    }

    /** 登記本版更新說明（字串資源），供預設更新視窗顯示 */
    @JvmStatic
    fun setCurrentNotes(notesRes: Int) {
        currentNotesLoader = { it.getText(notesRes) }
    }

    /** 登記本版更新說明（res/raw 文字檔），供預設更新視窗顯示 */
    @JvmStatic
    fun setCurrentNotesRaw(rawRes: Int) {
        currentNotesLoader = { readRaw(it, rawRes) }
    }

    /** 讀取已登記的本版更新說明；未設定或空白時回傳 null */
    @JvmStatic
    fun currentNotes(context: Context): CharSequence? = try {
        currentNotesLoader?.invoke(context.applicationContext)?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    internal fun clearCurrentNotesForTest() {
        currentNotesLoader = null
    }

    /**
     * 只在下列條件全部成立時顯示更新說明：
     * - Activity 的 intent 是 ACTION_MAIN 且含 CATEGORY_LAUNCHER（從桌面圖示開啟）；
     * - [savedInstanceState] 為 null（不是旋轉螢幕等重建）；
     * - 這是 versionCode 變大之後第一次開啟。
     * 第一次安裝只默默記下版本，不顯示；
     * 從尚未使用本 lib 的舊版升級時，會依 App 的安裝與更新時間判斷並顯示。
     * 從分享選單、捷徑、小工具、通知開啟時不顯示，也不記錄版本，之後從桌面開啟仍會顯示。
     *
     * 建議在主畫面 Activity 的 onCreate 最後呼叫。
     * @return 是否顯示了視窗
     */
    @JvmStatic
    fun showIfLaunchedFromLauncher(activity: Activity, savedInstanceState: Bundle?, notes: CharSequence): Boolean {
        setCurrentNotes(notes)
        return maybeShow(activity, savedInstanceState) { notes }
    }

    @JvmStatic
    fun showIfLaunchedFromLauncher(activity: Activity, savedInstanceState: Bundle?, notesRes: Int): Boolean {
        setCurrentNotes(notesRes)
        return maybeShow(activity, savedInstanceState) { activity.getText(notesRes) }
    }

    /** 從 res/raw 的文字檔讀取說明（UTF-8） */
    @JvmStatic
    fun showIfLaunchedFromLauncherRaw(activity: Activity, savedInstanceState: Bundle?, rawRes: Int): Boolean {
        setCurrentNotesRaw(rawRes)
        return maybeShow(activity, savedInstanceState) { readRaw(activity, rawRes) }
    }

    /** 手動顯示更新說明（例如設定頁的「查看更新說明」），不受啟動方式與版本限制 */
    @JvmStatic
    fun show(activity: Activity, notes: CharSequence) {
        (presenter ?: DefaultReleaseNotesDialog).show(activity, currentVersionName(activity), notes)
    }

    @JvmStatic
    fun show(activity: Activity, notesRes: Int) = show(activity, activity.getText(notesRes))

    @JvmStatic
    fun showRaw(activity: Activity, rawRes: Int) = show(activity, readRaw(activity, rawRes))

    /** 手動顯示自訂的更新說明視窗 */
    @JvmStatic
    fun show(activity: Activity, notes: CharSequence, presenter: ReleaseNotesPresenter) {
        presenter.show(activity, currentVersionName(activity), notes)
    }

    /** 純判斷：這次是否從桌面圖示（啟動器）開啟 */
    @JvmStatic
    fun isLauncherLaunch(intent: Intent?): Boolean =
        intent != null && ReleaseNotesLogic.isLauncherLaunch(intent.action, intent.categories)

    private fun maybeShow(activity: Activity, savedInstanceState: Bundle?, notes: () -> CharSequence): Boolean {
        val prefs = activity.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen: Long? = if (prefs.contains(KEY_SEEN_VERSION)) prefs.getLong(KEY_SEEN_VERSION, -1L) else null
        val current = currentVersionCode(activity)
        val decision = ReleaseNotesLogic.decideWithInstallHistory(
            isLauncherLaunch = isLauncherLaunch(activity.intent),
            freshCreate = savedInstanceState == null,
            seenVersionCode = seen,
            currentVersionCode = current,
            upgradedWithoutRecord = seen == null && wasUpgraded(activity),
        )
        if (decision.recordVersion) {
            prefs.edit().putLong(KEY_SEEN_VERSION, current).apply()
        }
        if (!decision.show) return false
        if (activity.isFinishing || activity.isDestroyed) return false
        show(activity, notes())
        return true
    }

    private fun wasUpgraded(context: Context): Boolean = try {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        ReleaseNotesLogic.wasUpgraded(pi.firstInstallTime, pi.lastUpdateTime)
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    internal fun currentVersionCode(context: Context): Long = try {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (e: PackageManager.NameNotFoundException) {
        -1L
    }

    internal fun currentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: PackageManager.NameNotFoundException) {
        ""
    }

    private fun readRaw(context: Context, rawRes: Int): String =
        context.resources.openRawResource(rawRes).bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
}

/** 更新說明視窗的呈現方式；app 可自行實作 */
fun interface ReleaseNotesPresenter {
    fun show(activity: Activity, versionName: String, notes: CharSequence)
}

/** 純邏輯：啟動方式判斷與是否顯示更新說明（可單元測試） */
object ReleaseNotesLogic {
    const val ACTION_MAIN = "android.intent.action.MAIN"
    const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"

    fun isLauncherLaunch(action: String?, categories: Set<String>?): Boolean =
        action == ACTION_MAIN && categories != null && CATEGORY_LAUNCHER in categories

    data class Decision(val show: Boolean, val recordVersion: Boolean)

    internal fun wasUpgraded(firstInstallTime: Long, lastUpdateTime: Long): Boolean =
        firstInstallTime > 0L && lastUpdateTime > 0L && firstInstallTime != lastUpdateTime

    internal fun decideWithInstallHistory(
        isLauncherLaunch: Boolean,
        freshCreate: Boolean,
        seenVersionCode: Long?,
        currentVersionCode: Long,
        upgradedWithoutRecord: Boolean,
    ): Decision {
        val decision = decide(isLauncherLaunch, freshCreate, seenVersionCode, currentVersionCode)
        if (isLauncherLaunch && freshCreate && seenVersionCode == null && currentVersionCode >= 0L && upgradedWithoutRecord) {
            return Decision(show = true, recordVersion = true)
        }
        return decision
    }

    /**
     * @param seenVersionCode 上次記錄的 versionCode；null 表示從未記錄（第一次安裝後第一次從桌面開啟）
     */
    fun decide(
        isLauncherLaunch: Boolean,
        freshCreate: Boolean,
        seenVersionCode: Long?,
        currentVersionCode: Long,
    ): Decision {
        if (!isLauncherLaunch || !freshCreate) return Decision(show = false, recordVersion = false)
        if (seenVersionCode == null) return Decision(show = false, recordVersion = true)
        if (currentVersionCode > seenVersionCode) return Decision(show = true, recordVersion = true)
        // 相同或降版：不顯示；降版時把記錄更新為目前版本
        return Decision(show = false, recordVersion = currentVersionCode != seenVersionCode)
    }
}

internal object DefaultReleaseNotesDialog : ReleaseNotesPresenter {
    override fun show(activity: Activity, versionName: String, notes: CharSequence) {
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val text = TextView(activity).apply {
            this.text = notes
            textSize = 15f
            setPadding(pad, pad / 2, pad, pad / 2)
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(activity).apply { addView(text) }
        val title = activity.getString(R.string.appupdater_notes_title) +
            if (versionName.isNotBlank()) " " + UpdateLogic.displayVersion(versionName) else ""
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton(R.string.appupdater_notes_ok, null)
            .show()
    }
}
