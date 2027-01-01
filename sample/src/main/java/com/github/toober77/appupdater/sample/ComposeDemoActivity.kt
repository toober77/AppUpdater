package com.github.toober77.appupdater.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.compose.AboutUpdateSection
import com.github.toober77.appupdater.compose.UpdateIconButton

/**
 * Compose 版範例。主要示範設定頁底部的 AboutUpdateSection；
 * 只有透過替代示範進入時，才顯示沒有設定頁的 app 使用的 UpdateIconButton。
 */
class ComposeDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val toolbarDemo = intent.getBooleanExtra(ToolbarDemoActivity.EXTRA_TOOLBAR, false)
        if (toolbarDemo) ReleaseNotes.setCurrentNotes("• Compose 範例更新說明")
        setContent { MaterialTheme { DemoScreen(toolbarDemo) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DemoScreen(toolbarDemo: Boolean) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (toolbarDemo) "替代示範：工具列圖示" else "AppUpdater Compose 範例") },
                actions = { if (toolbarDemo) UpdateIconButton() },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                if (toolbarDemo) "替代示範：只有沒有設定頁的 app，才在工具列放更新圖示。"
                else "主要示範：設定頁最下方的「應用程式更新」列。有設定頁時，工具列不要再放更新圖示。",
                Modifier.padding(16.dp).weight(1f),
            )
            if (!toolbarDemo) AboutUpdateSection(releaseNotes = "• Compose 範例更新說明")
        }
    }
}
