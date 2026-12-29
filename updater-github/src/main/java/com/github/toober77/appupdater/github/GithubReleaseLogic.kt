package com.github.toober77.appupdater.github

import org.json.JSONException
import org.json.JSONObject

/** GitHub Release 資訊 */
data class GithubRelease(
    val tagName: String,
    val notes: String,
    val htmlUrl: String?,
    /** APK 下載網址；Release 沒有 APK 附件時為 null */
    val apkUrl: String?,
    val apkName: String?,
    /** APK 大小（bytes）；未知時為 -1 */
    val apkSize: Long,
)

/** 純邏輯：版本比較與 GitHub Release JSON 解析（不依賴 Android framework） */
object GithubReleaseLogic {
    const val MAX_NOTES_CHARS = 4000

    /** dialogOpen 為 null 表示自訂畫面，只依取消旗標判斷。 */
    internal fun shouldAbortInstall(cancelled: Boolean, dialogOpen: Boolean?): Boolean =
        cancelled || dialogOpen == false

    fun latestReleaseUrl(repo: String): String = "https://api.github.com/repos/" + repo.trim().trim('/') + "/releases/latest"

    /**
     * 解析版本字串為數字段：可有前導 v/V，1～4 段數字；忽略 "-" 或 "+" 之後的預發／建置資訊。
     * 格式不正確回傳 null。
     */
    fun parseVersion(raw: String?): List<Long>? {
        if (raw == null) return null
        var s = raw.trim()
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1).trim()
        s = s.substringBefore('-').substringBefore('+').trim()
        if (s.isEmpty()) return null
        val parts = s.split('.')
        if (parts.size > 4) return null
        return parts.map { p ->
            if (p.isEmpty() || p.length > 9 || !p.all { it in '0'..'9' }) return null
            p.toLong()
        }
    }

    /**
     * 數字逐段比較；缺少的段視為 0，所以 1.2 == 1.2.0、1.10 > 1.2。
     * 任一邊無法解析時回傳 0。
     */
    fun compareVersions(a: String?, b: String?): Int {
        val pa = parseVersion(a) ?: return 0
        val pb = parseVersion(b) ?: return 0
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0L }
            val y = pb.getOrElse(i) { 0L }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    /** latest 是否比 current 新；任一邊無法解析時回傳 false（不誤報新版本） */
    fun isNewer(latest: String?, current: String?): Boolean =
        parseVersion(latest) != null && parseVersion(current) != null && compareVersions(latest, current) > 0

    /**
     * 解析 releases/latest 的 JSON。
     * 草稿或預覽版、缺少 tag_name、tag 不是數字版本、JSON 無效時回傳 null。
     * APK 附件：只考慮檔名以 .apk 結尾且網址為 https 的附件；優先選檔名以 [preferredPrefix]
     * （通常是 repo 名稱，例如 "MobileBarcode"，不分大小寫）開頭者，否則取第一個 .apk。
     * 沒有 APK 附件仍會回傳（apkUrl == null），以便顯示版本。
     */
    fun parseLatestRelease(json: String?, preferredPrefix: String?): GithubRelease? {
        if (json.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(json)
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return null
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isEmpty() || parseVersion(tag) == null) return null
            val html = obj.optString("html_url", "").trim().takeIf { it.startsWith("https://") }
            val notes = if (obj.isNull("body")) "" else obj.optString("body", "").trim().take(MAX_NOTES_CHARS)
            var preferred: Triple<String, String, Long>? = null
            var fallback: Triple<String, String, Long>? = null
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "").trim()
                    val url = a.optString("browser_download_url", "").trim()
                    if (!name.endsWith(".apk", ignoreCase = true) || !url.startsWith("https://")) continue
                    val size = a.optLong("size", -1L)
                    if (preferred == null && !preferredPrefix.isNullOrBlank() && name.startsWith(preferredPrefix, ignoreCase = true)) {
                        preferred = Triple(name, url, size)
                    }
                    if (fallback == null) fallback = Triple(name, url, size)
                }
            }
            val apk = preferred ?: fallback
            GithubRelease(tag, notes, html, apk?.second, apk?.first, apk?.third ?: -1L)
        } catch (e: JSONException) {
            null
        }
    }
}
