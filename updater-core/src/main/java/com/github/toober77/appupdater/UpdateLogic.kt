package com.github.toober77.appupdater

/** 純邏輯（不依賴 Android），可直接單元測試 */
object UpdateLogic {
    const val DAY_MS: Long = 24L * 60 * 60 * 1000

    /**
     * 自動檢查是否該執行：從未檢查過、距離上次已滿 24 小時，
     * 或上次時間在未來（系統時間被往回調）時執行。
     */
    fun shouldAutoCheck(lastCheckMs: Long, nowMs: Long, intervalMs: Long = DAY_MS): Boolean {
        if (lastCheckMs <= 0L) return true
        if (lastCheckMs > nowMs) return true
        return nowMs - lastCheckMs >= intervalMs
    }

    fun stripV(s: String): String = s.trim().let {
        if (it.startsWith("v") || it.startsWith("V")) it.substring(1).trim() else it
    }

    /** 顯示用：一律加上小寫 v，例如 "V1.6.0" → "v1.6.0" */
    fun displayVersion(raw: String): String = "v" + stripV(raw)
}
