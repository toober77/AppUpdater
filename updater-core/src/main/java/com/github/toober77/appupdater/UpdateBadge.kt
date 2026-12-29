package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * 在任何圖示 View 或 Toolbar MenuItem 加上「有新版本」小紅點的工具。
 * 所有入口（Toolbar 圖示、一般按鈕、設定頁區塊）點擊後都應呼叫 [Updater.showDialog] 開啟同一個更新視窗。
 */
object UpdateBadge {
    const val DEFAULT_COLOR: Int = 0xFFE53935.toInt()

    class BadgeHandle(
        val container: FrameLayout,
        val dotView: View,
    ) {
        fun setHasUpdate(hasUpdate: Boolean) {
            dotView.visibility = if (hasUpdate) View.VISIBLE else View.GONE
        }
    }

    @JvmStatic
    @JvmOverloads
    fun createDotDrawable(
        context: Context,
        sizeDp: Int = 8,
        color: Int = DEFAULT_COLOR,
    ): GradientDrawable {
        val px = dp(context, sizeDp)
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setSize(px, px)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun createDotView(
        context: Context,
        sizeDp: Int = 8,
        color: Int = DEFAULT_COLOR,
    ): View {
        val px = dp(context, sizeDp)
        return View(context).apply {
            background = createDotDrawable(context, sizeDp, color)
            layoutParams = ViewGroup.LayoutParams(px, px)
            contentDescription = context.getString(R.string.appupdater_update_available_badge)
            visibility = View.GONE
        }
    }

    /**
     * 將現有的圖示 View 包進含右上角小紅點的 FrameLayout。
     * 若 [iconView] 已有父容器，會就地替換並保留原本的 LayoutParams。
     */
    @JvmStatic
    @JvmOverloads
    fun wrapWithBadge(
        iconView: View,
        sizeDp: Int = 8,
        marginEndDp: Int = 2,
        marginTopDp: Int = 2,
        color: Int = DEFAULT_COLOR,
    ): BadgeHandle {
        val ctx = iconView.context
        val parent = iconView.parent as? ViewGroup
        val index = parent?.indexOfChild(iconView) ?: -1
        val originalParams = iconView.layoutParams
        parent?.removeView(iconView)

        val container = FrameLayout(ctx).apply {
            if (originalParams != null) layoutParams = originalParams
        }
        container.addView(
            iconView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        val dotPx = dp(ctx, sizeDp)
        val dot = createDotView(ctx, sizeDp, color)
        container.addView(
            dot,
            FrameLayout.LayoutParams(dotPx, dotPx, Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(ctx, marginEndDp)
                topMargin = dp(ctx, marginTopDp)
            },
        )
        if (parent != null && index >= 0) {
            parent.addView(container, index)
        }
        return BadgeHandle(container, dot)
    }

    /**
     * 一行綁定圖示按鈕：加上小紅點、點擊開啟共用更新視窗、依快取與（選用）checkQuietly 更新小紅點。
     * 不會自動跳出更新視窗。
     */
    @JvmStatic
    @JvmOverloads
    fun bindIcon(
        activity: Activity,
        iconView: View,
        checkQuietly: Boolean = true,
    ): BadgeHandle {
        val updater = Updater.get(activity)
        val handle = wrapWithBadge(iconView)
        handle.setHasUpdate(updater.hasUpdate())
        iconView.setOnClickListener { updater.showDialog(activity) }
        if (checkQuietly) {
            updater.checkQuietly { hasUpdate -> handle.setHasUpdate(hasUpdate) }
        }
        return handle
    }

    /**
     * 在 Toolbar／ActionBar 的 [MenuItem] 圖示右上角加上或移除小紅點（可重複呼叫）。
     */
    @JvmStatic
    @JvmOverloads
    fun applyToMenuItem(
        context: Context,
        item: MenuItem,
        hasUpdate: Boolean,
        dotSizeDp: Int = 7,
        color: Int = DEFAULT_COLOR,
    ) {
        val current = item.icon ?: return
        val base = if (current is BadgedIconDrawable) current.baseIcon else current
        item.icon = if (hasUpdate) {
            val dot = createDotDrawable(context, dotSizeDp, color)
            BadgedIconDrawable(base, dot, dp(context, dotSizeDp))
        } else {
            base
        }
    }

    private class BadgedIconDrawable(
        val baseIcon: Drawable,
        dot: Drawable,
        dotPx: Int,
    ) : LayerDrawable(arrayOf(baseIcon, dot)) {
        init {
            val w = baseIcon.intrinsicWidth.takeIf { it > 0 } ?: (dotPx * 3)
            val h = baseIcon.intrinsicHeight.takeIf { it > 0 } ?: (dotPx * 3)
            setLayerSize(1, dotPx, dotPx)
            setLayerGravity(1, Gravity.TOP or Gravity.END)
            setLayerInsetEnd(1, 0)
            setLayerInsetTop(1, 0)
            setBounds(0, 0, w, h)
        }
    }

    private fun dp(context: Context, v: Int): Int =
        (v * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
}
