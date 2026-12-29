package com.github.toober77.appupdater.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.github.toober77.appupdater.AboutUpdateLogic
import com.github.toober77.appupdater.R
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.UpdateLogic
import com.github.toober77.appupdater.Updater

private val RedDotColor = Color(0xFFE53935)

/**
 * 設定頁「關於與更新」Compose 區塊（選用模組 :updater-compose，github／play 兩版共用）：
 * - 顯示目前版本名稱
 * - 單一「檢查更新」按鈕（含小紅點；點擊開啟共用更新視窗，絕不自動跳出）
 * - 「GitHub 專案頁面」按鈕（讀取 manifest meta-data GITHUB_REPO 或手動傳入；play 版無設定時自動隱藏）
 * - 本版更新內容已整合在更新視窗內，不再重複顯示「查看更新說明」按鈕
 */
@Composable
fun AboutUpdateSection(
    modifier: Modifier = Modifier,
    releaseNotes: CharSequence? = null,
    @StringRes releaseNotesRes: Int? = null,
    githubRepo: String? = null,
    checkQuietly: Boolean = true,
) {
    val context = LocalContext.current
    val activity = remember(context) { AboutUpdateLogic.findActivity(context) }
    val updater = remember(context) { Updater.get(context) }
    val githubUrl = remember(context, githubRepo) {
        AboutUpdateLogic.resolveGithubUrl(context, githubRepo)
    }

    LaunchedEffect(releaseNotes, releaseNotesRes) {
        when {
            releaseNotes != null -> ReleaseNotes.setCurrentNotes(releaseNotes)
            releaseNotesRes != null -> ReleaseNotes.setCurrentNotes(releaseNotesRes)
        }
    }

    var hasUpdate by remember(updater) { mutableStateOf(updater.hasUpdate()) }
    LaunchedEffect(updater, checkQuietly) {
        if (checkQuietly) {
            updater.checkQuietly { hasUpdate = it }
        }
    }
    LifecycleResumeEffect(updater) {
        hasUpdate = updater.hasUpdate()
        onPauseOrDispose { }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.appupdater_about_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(
                    R.string.appupdater_current_version,
                    UpdateLogic.displayVersion(updater.currentVersion),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { activity?.let { updater.showDialog(it) } }) {
                    Text(stringResource(R.string.appupdater_check))
                    if (hasUpdate) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(RedDotColor, CircleShape),
                        )
                    }
                }
                if (githubUrl != null) {
                    OutlinedButton(onClick = { AboutUpdateLogic.openUrl(context, githubUrl) }) {
                        Text(stringResource(R.string.appupdater_github_page))
                    }
                }
            }
        }
    }
}

/** 在任意圖示右上角疊加小紅點 */
@Composable
fun UpdateBadgeBox(
    hasUpdate: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier) {
        content()
        if (hasUpdate) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = 6.dp)
                    .size(9.dp)
                    .background(RedDotColor, CircleShape),
            )
        }
    }
}

/** 工具列更新圖示按鈕：自動依快取與 checkQuietly 顯示小紅點，點擊開啟共用更新視窗 */
@Composable
fun UpdateIconButton(
    modifier: Modifier = Modifier,
    checkQuietly: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { AboutUpdateLogic.findActivity(context) }
    val updater = remember(context) { Updater.get(context) }
    var hasUpdate by remember(updater) { mutableStateOf(updater.hasUpdate()) }

    LaunchedEffect(updater, checkQuietly) {
        if (checkQuietly) {
            updater.checkQuietly { hasUpdate = it }
        }
    }
    LifecycleResumeEffect(updater) {
        hasUpdate = updater.hasUpdate()
        onPauseOrDispose { }
    }

    UpdateBadgeBox(hasUpdate = hasUpdate, modifier = modifier) {
        IconButton(onClick = { activity?.let { updater.showDialog(it) } }) {
            icon()
        }
    }
}
