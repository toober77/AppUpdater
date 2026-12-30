package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** 更新入口共用的小工具（不依賴任何 UI 套件）。 */
object AboutUpdateLogic {
    /** 向上拆解 ContextWrapper 找出所屬 Activity */
    @JvmStatic
    tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }
}
