package com.github.toober77.appupdater

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * 設定頁「關於與更新」與 GitHub 連結解析的共用邏輯（不依賴任何 UI 套件）。
 */
object AboutUpdateLogic {
    /** 與 updater-github 相同的 manifest meta-data 名稱 */
    const val META_GITHUB_REPO = "com.github.toober77.appupdater.GITHUB_REPO"

    /**
     * 將 "owner/repo" 轉為 https://github.com/owner/repo；
     * 格式不正確或為空時回傳 null。
     */
    @JvmStatic
    fun githubProjectUrl(repo: String?): String? {
        val clean = repo?.trim()?.trim('/') ?: return null
        if (clean.isEmpty() || clean.contains("://") || clean.any { it.isWhitespace() }) return null
        val parts = clean.split('/')
        if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null
        return "https://github.com/${parts[0]}/${parts[1]}"
    }

    /** 從 manifest meta-data 讀取 GITHUB_REPO；未設定（例如 play 版）時回傳 null */
    @JvmStatic
    fun readManifestGithubRepo(context: Context): String? = try {
        val ai = context.applicationContext.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA,
        )
        ai.metaData?.getString(META_GITHUB_REPO)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    /** 優先使用明確傳入的 repo，否則讀 manifest meta-data */
    @JvmStatic
    fun resolveGithubUrl(context: Context, explicitRepo: String? = null): String? =
        githubProjectUrl(explicitRepo ?: readManifestGithubRepo(context))

    /** 向上拆解 ContextWrapper 找出所屬 Activity */
    @JvmStatic
    tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    /** 開啟外部網址，沒有瀏覽器時安靜略過 */
    @JvmStatic
    fun openUrl(context: Context, url: String): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}
