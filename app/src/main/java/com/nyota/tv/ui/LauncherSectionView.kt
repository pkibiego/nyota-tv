package com.nyota.tv.ui

import android.view.View

interface LauncherSectionView {
    val root: View
    fun onShown() {}
    fun focusFirst()
}
