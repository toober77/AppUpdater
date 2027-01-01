package com.github.toober77.appupdater.sample

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.github.toober77.appupdater.AboutUpdateView
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.Updater

/** 主要示範：有設定頁的 app 只在設定頁最下方放「應用程式更新」列（AboutUpdateView），工具列不放更新圖示 */
class MainActivity : Activity() {
    private lateinit var aboutView: AboutUpdateView
    private val sampleNotes = "• 範例：本版更新內容會直接顯示在更新視窗中\n• GitHub／Google Play 連結在更新視窗左下角"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val updater = Updater.get(this)
        actionBar?.title = "AppUpdater Sample（${updater.source}）"

        aboutView = AboutUpdateView(this).apply {
            setReleaseNotes(sampleNotes)
        }
        fun open(label: String, target: Class<out Activity>, toolbar: Boolean = false) = Button(this).apply {
            text = label
            setOnClickListener {
                startActivity(Intent(this@MainActivity, target).putExtra(ToolbarDemoActivity.EXTRA_TOOLBAR, toolbar))
            }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
            addView(TextView(this@MainActivity).apply {
                text = "主要示範：設定頁最下方的「應用程式更新」列\n每個 app 只放一個更新入口；有設定頁時，工具列不要再放更新圖示。"
                setPadding(48, 24, 48, 24)
            })
            addView(open("Compose 版設定頁（主要示範）", ComposeDemoActivity::class.java))
            addView(open("替代示範：沒有設定頁的 app 使用工具列圖示（View）", ToolbarDemoActivity::class.java, true))
            addView(open("替代示範：沒有設定頁的 app 使用工具列圖示（Compose）", ComposeDemoActivity::class.java, true))
            addView(aboutView)
        }
        setContentView(ScrollView(this).apply { addView(content) })

        ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, sampleNotes)
    }

    override fun onResume() {
        super.onResume()
        aboutView.refresh()
    }
}
