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
import com.github.toober77.appupdater.compose.AboutUpdateSection
import com.github.toober77.appupdater.compose.UpdateIconButton

/** Compose 版範例：TopAppBar 的 UpdateIconButton＋設定頁底部 AboutUpdateSection */
class ComposeDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { DemoScreen() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DemoScreen() {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AppUpdater Compose 範例") },
                actions = { UpdateIconButton() },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text("設定頁內容…", Modifier.padding(16.dp).weight(1f))
            AboutUpdateSection(releaseNotes = "• Compose 範例更新說明")
        }
    }
}
