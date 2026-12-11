package com.nyota.tv.data

import android.graphics.drawable.Drawable

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    /** True when the launcher activity's application declares CATEGORY_GAME. */
    val isGame: Boolean = false
)
