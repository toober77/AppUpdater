package com.github.toober77.appupdater.sample

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.Updater

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val updater = Updater.get(this)
        val status = TextView(this).apply { text = "來源：" + updater.source + "，目前版本 " + updater.currentVersion }
        val dot = TextView(this).apply { text = "●"; setTextColor(0xFFE53935.toInt()); visibility = View.GONE }
        val open = Button(this).apply {
            text = "應用程式更新"
            setOnClickListener { updater.showDialog(this@MainActivity) }
        }
        val notes = Button(this).apply {
            text = "查看更新說明"
            setOnClickListener { ReleaseNotes.show(this@MainActivity, "• 範例更新說明") }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(status); addView(dot); addView(open); addView(notes)
        })

        updater.checkQuietly { hasUpdate -> dot.visibility = if (hasUpdate) View.VISIBLE else View.GONE }

        ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, "• 範例：更新後第一次從桌面開啟時顯示")
    }
}
