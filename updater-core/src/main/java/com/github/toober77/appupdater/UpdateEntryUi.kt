package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import android.widget.ImageView

/** 更新入口共用的圖示、顏色與狀態文字。外觀由 lib 固定，app 不需要也不能調整。 */
internal object UpdateEntryUi {
    const val DOT_COLOR: Int = 0xFFE53935.toInt()
    const val ICON_DP = 24
    const val DOT_DP = 8

    fun dp(context: Context, v: Int): Int =
        (v * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    /** 主題圖示顏色：優先 colorControlNormal，其次 android:textColorPrimary，最後灰色 */
    fun iconTint(context: Context): ColorStateList {
        val tv = TypedValue()
        val theme = context.theme
        if (theme.resolveAttribute(android.R.attr.colorControlNormal, tv, true)) {
            if (tv.resourceId != 0) {
                context.getColorStateList(tv.resourceId)?.let { return it }
            } else if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                return ColorStateList.valueOf(tv.data)
            }
        }
        if (theme.resolveAttribute(android.R.attr.textColorPrimary, tv, true) && tv.resourceId != 0) {
            context.getColorStateList(tv.resourceId)?.let { return it }
        }
        return ColorStateList.valueOf(0xFF616161.toInt())
    }

    fun tintedIcon(context: Context): Drawable? =
        context.getDrawable(R.drawable.appupdater_ic_system_update)?.mutate()?.apply {
            setTintList(iconTint(context))
        }

    fun iconView(context: Context): ImageView = ImageView(context).apply {
        setImageDrawable(tintedIcon(context))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun resolveUpdater(context: Context): Updater? = try {
        Updater.get(context)
    } catch (_: IllegalStateException) {
        null
    }

    fun openDialog(context: Context, updater: Updater?) {
        val activity: Activity = AboutUpdateLogic.findActivity(context) ?: return
        (updater ?: resolveUpdater(context))?.showDialog(activity)
    }

    /** 「目前 vX.Y.Z」或「目前 vX.Y.Z・有新版 vA.B.C」 */
    fun versionSubtitle(context: Context, currentVersion: String, latestVersion: String?, hasUpdate: Boolean): String {
        val current = UpdateLogic.displayVersion(currentVersion)
        if (!hasUpdate || latestVersion.isNullOrBlank()) {
            return context.getString(R.string.appupdater_version_current, current)
        }
        val latest = if (latestVersion.startsWith("版本代碼")) latestVersion else UpdateLogic.displayVersion(latestVersion)
        return context.getString(R.string.appupdater_version_current_with_update, current, latest)
    }
}
