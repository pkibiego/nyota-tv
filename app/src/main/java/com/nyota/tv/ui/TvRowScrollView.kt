package com.nyota.tv.ui

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.widget.HorizontalScrollView
import com.nyota.tv.ui.kit.NyotaTheme

/**
 * Horizontal scroller for a Home row. Focused cards are brought to a 48 dp leading
 * inset with smoothScrollTo so the previous card peeks at the left edge.
 */
class TvRowScrollView(context: Context) : HorizontalScrollView(context) {

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = false
        clipChildren = false
        clipToPadding = false
    }

    fun smoothScrollToCard(card: View) {
        val row = card.parent as? View ?: return
        val maxScroll = (row.width - width).coerceAtLeast(0)
        val desired = (card.left - NyotaTheme.dp(context, 48)).coerceIn(0, maxScroll)
        if (desired != scrollX) {
            smoothScrollTo(desired, 0)
        }
    }

    override fun requestChildRectangleOnScreen(child: View, rectangle: Rect, immediate: Boolean): Boolean =
        false
}
