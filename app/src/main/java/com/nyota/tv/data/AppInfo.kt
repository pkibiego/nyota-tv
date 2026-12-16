package com.nyota.tv.data

import android.graphics.drawable.Drawable

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    /** True when the launcher activity's application declares CATEGORY_GAME. */
    val isGame: Boolean = false,
    /** TV banner supplied by the app, when it has one; cards fall back to the icon. */
    val banner: Drawable? = null
)
