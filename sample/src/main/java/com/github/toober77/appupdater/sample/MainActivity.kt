package com.github.toober77.appupdater.sample

import android.app.Activity
import android.os.Bundle
import android.view.Menu
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.github.toober77.appupdater.AboutUpdateView
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.UpdateMenuItem
import com.github.toober77.appupdater.Updater

/** View 版範例：工具列更新圖示（UpdateMenuItem）＋設定頁底部「應用程式更新」列（AboutUpdateView） */
class MainActivity : Activity() {
    private lateinit var aboutView: AboutUpdateView
    private var toolbarEntry: UpdateMenuItem.Handle? = null
    private val sampleNotes = "• 範例：本版更新內容會直接顯示在更新視窗中\n• 工具列圖示與設定頁「應用程式更新」都會開啟同一個更新視窗"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val updater = Updater.get(this)
        actionBar?.title = "AppUpdater Sample（${updater.source}）"

        aboutView = AboutUpdateView(this).apply {
            setReleaseNotes(sampleNotes)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
            addView(TextView(this@MainActivity).apply {
                text = "設定頁內容…（「應用程式更新」列放在最下方）"
                setPadding(48, 24, 48, 24)
            })
            addView(aboutView)
        }
        setContentView(ScrollView(this).apply { addView(content) })

        ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, sampleNotes)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.sample_toolbar, menu)
        toolbarEntry = UpdateMenuItem.bind(this, menu.findItem(R.id.sample_update))
        return true
    }

    override fun onResume() {
        super.onResume()
        toolbarEntry?.refresh()
        aboutView.refresh()
    }
}
