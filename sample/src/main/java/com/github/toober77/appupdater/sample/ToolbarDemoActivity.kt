package com.github.toober77.appupdater.sample

import android.app.Activity
import android.os.Bundle
import android.view.Menu
import android.widget.TextView
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.UpdateMenuItem

/** 替代示範：只有「沒有設定頁」的 app 才使用工具列更新圖示（UpdateMenuItem） */
class ToolbarDemoActivity : Activity() {
    private var toolbarEntry: UpdateMenuItem.Handle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.title = "替代示範：工具列圖示"
        ReleaseNotes.setCurrentNotes("• 這是沒有設定頁的 app 使用的替代入口")
        setContentView(TextView(this).apply {
            text = "替代示範：只有沒有設定頁的 app，才在工具列放更新圖示。有設定頁的 app 請只在設定頁放「應用程式更新」列。"
            setPadding(48, 24, 48, 24)
        })
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.sample_toolbar, menu)
        toolbarEntry = UpdateMenuItem.bind(this, menu.findItem(R.id.sample_update))
        return true
    }

    override fun onResume() {
        super.onResume()
        toolbarEntry?.refresh()
    }

    companion object {
        const val EXTRA_TOOLBAR = "toolbar_demo"
    }
}
