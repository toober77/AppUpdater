package com.github.toober77.appupdater.sample

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.github.toober77.appupdater.AboutUpdateView
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.UpdateBadge
import com.github.toober77.appupdater.Updater

class MainActivity : Activity() {
    private lateinit var aboutView: AboutUpdateView
    private lateinit var iconBadge: UpdateBadge.BadgeHandle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val updater = Updater.get(this)
        val sampleNotes = "• 範例：本版更新內容會直接顯示在更新視窗中\n• 支援設定頁「關於與更新」元件與工具列小紅點"

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
        }
        val title = TextView(this).apply {
            text = "AppUpdater Sample（${updater.source}）"
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val headerUpdateBtn = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = "更新"
        }
        header.addView(title)
        header.addView(headerUpdateBtn)
        // 工具列／標題列入口：自動加小紅點，點擊開啟同一個共用更新視窗
        iconBadge = UpdateBadge.bindIcon(this, headerUpdateBtn, checkQuietly = true)

        // 設定頁「關於與更新」元件：版本號 + 單一「檢查更新」（含小紅點）+ GitHub 連結（play 版自動隱藏）
        aboutView = AboutUpdateView(this).apply {
            configure(releaseNotes = sampleNotes, checkQuietlyOnAttach = true)
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(header)
            addView(aboutView)
        })

        ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, sampleNotes)
    }

    override fun onResume() {
        super.onResume()
        val has = Updater.get(this).hasUpdate()
        iconBadge.setHasUpdate(has)
        aboutView.refreshFromCache()
    }
}
