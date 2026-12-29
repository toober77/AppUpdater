package com.github.toober77.appupdater

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * 固定的更新圖示（Material Symbols Outlined system_update）＋右上角小紅點。
 * 小紅點疊在圖示上，顯示或隱藏都不會改變這個 View 的大小。
 */
class UpdateIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    internal val icon: ImageView = UpdateEntryUi.iconView(context)
    internal val dot: View = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(UpdateEntryUi.DOT_COLOR)
        }
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        val iconPx = UpdateEntryUi.dp(context, UpdateEntryUi.ICON_DP)
        val dotPx = UpdateEntryUi.dp(context, UpdateEntryUi.DOT_DP)
        addView(icon, LayoutParams(iconPx, iconPx))
        addView(dot, LayoutParams(dotPx, dotPx))
        clipChildren = false
        clipToPadding = false
    }

    fun setHasUpdate(hasUpdate: Boolean) {
        dot.visibility = if (hasUpdate) View.VISIBLE else View.GONE
    }

    internal fun isDotVisible(): Boolean = dot.visibility == View.VISIBLE

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val iconPx = UpdateEntryUi.dp(context, UpdateEntryUi.ICON_DP)
        val dotPx = UpdateEntryUi.dp(context, UpdateEntryUi.DOT_DP)
        icon.measure(
            MeasureSpec.makeMeasureSpec(iconPx, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(iconPx, MeasureSpec.EXACTLY),
        )
        dot.measure(
            MeasureSpec.makeMeasureSpec(dotPx, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dotPx, MeasureSpec.EXACTLY),
        )
        setMeasuredDimension(
            resolveSize(iconPx + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(iconPx + paddingTop + paddingBottom, heightMeasureSpec),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        val iconW = icon.measuredWidth
        val iconH = icon.measuredHeight
        val iconLeft = paddingLeft + (w - paddingLeft - paddingRight - iconW) / 2
        val iconTop = paddingTop + (h - paddingTop - paddingBottom - iconH) / 2
        icon.layout(iconLeft, iconTop, iconLeft + iconW, iconTop + iconH)
        // 小紅點貼在圖示右上角內側，不會超出圖示範圍而被裁切
        val dotW = dot.measuredWidth
        val dotH = dot.measuredHeight
        val dotLeft = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) iconLeft else iconLeft + iconW - dotW
        val dotTop = iconTop
        dot.layout(dotLeft, dotTop, dotLeft + dotW, dotTop + dotH)
    }
}
