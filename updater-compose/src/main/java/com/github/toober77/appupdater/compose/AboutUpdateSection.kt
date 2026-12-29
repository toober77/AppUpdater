package com.github.toober77.appupdater.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.toober77.appupdater.AboutUpdateLogic
import com.github.toober77.appupdater.R
import com.github.toober77.appupdater.ReleaseNotes
import com.github.toober77.appupdater.UpdateSource
import com.github.toober77.appupdater.Updater

private val RedDotColor = Color(0xFFE53935)
private val IconSize = 24.dp
private val DotSize = 8.dp

private class UpdateEntryState(val updater: Updater) {
    var shared by mutableStateOf(updater.updateState)
    val hasUpdate: Boolean get() = shared.hasUpdate
    val latestVersion: String? get() = shared.latestInfo?.latestVersion

    fun refreshFromCache() {
        shared = updater.updateState
    }
}

@Composable
private fun rememberUpdateEntryState(checkQuietly: Boolean): UpdateEntryState {
    val context = LocalContext.current
    val state = remember(context) { UpdateEntryState(Updater.get(context)) }
    DisposableEffect(state) {
        val listener = com.github.toober77.appupdater.UpdateStateListener { state.shared = it }
        state.updater.addUpdateStateListener(listener)
        state.refreshFromCache()
        onDispose { state.updater.removeUpdateStateListener(listener) }
    }
    LaunchedEffect(state, checkQuietly) {
        if (checkQuietly) {
            state.updater.checkQuietly { state.refreshFromCache() }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refreshFromCache()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}

/** 固定的更新圖示＋右上角小紅點（疊加，不改變大小），圖示顏色跟隨 LocalContentColor */
@Composable
private fun UpdateIconWithDot(hasUpdate: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(IconSize)) {
        Icon(
            painter = painterResource(R.drawable.appupdater_ic_system_update),
            contentDescription = null,
            tint = LocalContentColor.current,
            modifier = Modifier.size(IconSize),
        )
        if (hasUpdate) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(DotSize)
                    .background(RedDotColor, CircleShape),
            )
        }
    }
}

/**
 * 主畫面工具列的更新入口（只給工具型 app）：只有圖示、沒有文字、永遠顯示。
 * 有新版時圖示右上角顯示小紅點；點擊開啟共用更新視窗，不會自動跳出。
 */
@Composable
fun UpdateIconButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { AboutUpdateLogic.findActivity(context) }
    val state = rememberUpdateEntryState(checkQuietly = true)
    val label = stringResource(R.string.appupdater_check)
    val badge = stringResource(R.string.appupdater_update_available_badge)
    val description = if (state.hasUpdate) "$label，$badge" else label
    IconButton(
        onClick = { activity?.let { state.updater.showDialog(it) } },
        modifier = modifier.semantics { contentDescription = description },
    ) {
        UpdateIconWithDot(hasUpdate = state.hasUpdate)
    }
}

/**
 * 設定頁底部的「關於與更新」區塊（Compose 版，github／play 共用）。版面由 lib 固定：
 * - 第 1 列：更新圖示（有新版時右上角小紅點）＋「檢查更新」＋版本副標題。點擊開啟共用更新視窗。
 * - 第 2 列：「GitHub 頁面」，只在 github 版且有設定 GITHUB_REPO 時顯示。
 *
 * [releaseNotes] 是本版更新說明內容（不是外觀設定），提供給更新視窗的「本版更新內容」。
 */
@Composable
fun AboutUpdateSection(
    releaseNotes: CharSequence? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { AboutUpdateLogic.findActivity(context) }
    val state = rememberUpdateEntryState(checkQuietly = true)
    val updater = state.updater

    LaunchedEffect(releaseNotes) { releaseNotes?.let { ReleaseNotes.setCurrentNotes(it) } }

    val githubUrl = remember(context, updater) {
        if (updater.source == UpdateSource.GITHUB) AboutUpdateLogic.resolveGithubUrl(context) else null
    }
    val subtitle = versionSubtitle(context, updater.currentVersion, state.latestVersion, state.hasUpdate)

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.appupdater_about_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { activity?.let { updater.showDialog(it) } }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpdateIconWithDot(hasUpdate = state.hasUpdate)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(R.string.appupdater_check), style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (githubUrl != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { AboutUpdateLogic.openUrl(context, githubUrl) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(IconSize + 16.dp))
                Text(stringResource(R.string.appupdater_github_page), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private fun versionSubtitle(
    context: android.content.Context,
    currentVersion: String,
    latestVersion: String?,
    hasUpdate: Boolean,
): String {
    val current = com.github.toober77.appupdater.UpdateLogic.displayVersion(currentVersion)
    if (!hasUpdate || latestVersion.isNullOrBlank()) {
        return context.getString(R.string.appupdater_version_current, current)
    }
    val latest = if (latestVersion.startsWith("版本代碼")) latestVersion
    else com.github.toober77.appupdater.UpdateLogic.displayVersion(latestVersion)
    return context.getString(R.string.appupdater_version_current_with_update, current, latest)
}
