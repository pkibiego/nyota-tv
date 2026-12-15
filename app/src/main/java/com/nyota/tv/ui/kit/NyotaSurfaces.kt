package com.nyota.tv.ui.kit

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R

class NyotaStatusChip(context: Context) : TextView(context) {

    init {
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_secondary)
        includeFontPadding = false
        isSingleLine = true
        maxLines = 1
        gravity = Gravity.CENTER_VERTICAL
        ellipsize = TextUtils.TruncateAt.END
    }

    fun set(text: String, tone: NyotaTone) {
        val color = NyotaTheme.color(context, tone.colorRes())
        val span = SpannableStringBuilder()
        val dotStart = span.length
        span.append("● ")
        span.setSpan(
            ForegroundColorSpan(color),
            dotStart,
            span.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        val textStart = span.length
        span.append(text)
        span.setSpan(
            ForegroundColorSpan(color),
            textStart,
            span.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        setText(span, BufferType.SPANNABLE)
        contentDescription = text
    }
}

fun nyotaCard(context: Context, id: Int? = null): LinearLayout =
    LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
            NyotaTheme.dp(context, 18),
            NyotaTheme.dp(context, 14),
            NyotaTheme.dp(context, 18),
            NyotaTheme.dp(context, 14)
        )
        background = NyotaTheme.cardBackground(context)
        if (id != null) this.id = id
    }

class NyotaSectionHeader(context: Context, text: String = "") : TextView(context) {
    init {
        this.text = text
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        NyotaTheme.styleText(this, NyotaTheme.Type.SECTION, R.color.nyota_text_primary)
    }
}

class NyotaListRow @JvmOverloads constructor(
    context: Context,
    title: String = "",
    description: String = "",
    iconRes: Int? = null
) : LinearLayout(context) {

    private val iconView: ImageView? = iconRes?.let { res ->
        ImageView(context).apply {
            setImageResource(res)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setColorFilter(NyotaTheme.color(context, R.color.nyota_text_secondary))
        }
    }
    private val titleView = TextView(context).apply {
        text = title
        NyotaTheme.styleText(this, NyotaTheme.Type.CARD_TITLE, R.color.nyota_text_primary)
        includeFontPadding = false
    }
    private val descriptionView = TextView(context).apply {
        text = description
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_muted)
        includeFontPadding = false
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isFocusableInTouchMode = true
        setPadding(
            NyotaTheme.dp(context, 18),
            NyotaTheme.dp(context, 14),
            NyotaTheme.dp(context, 18),
            NyotaTheme.dp(context, 14)
        )
        if (iconView != null) {
            addView(iconView, LayoutParams(NyotaTheme.dp(context, 24), NyotaTheme.dp(context, 24)).apply {
                rightMargin = NyotaTheme.dp(context, 16)
            })
        }
        val textColumn = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(titleView)
            addView(descriptionView, LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
            ).apply { topMargin = NyotaTheme.dp(context, 2) })
        }
        addView(textColumn, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        background = rowBackground(false)
        contentDescription = listOf(title, description).filter { it.isNotBlank() }.joinToString(". ")
        setOnFocusChangeListener { _, hasFocus -> applyFocus(hasFocus) }
    }

    private fun applyFocus(focused: Boolean) {
        background = rowBackground(focused)
        iconView?.setColorFilter(
            NyotaTheme.color(
                context,
                if (focused) R.color.nyota_accent else R.color.nyota_text_secondary
            )
        )
        titleView.setTextColor(
            NyotaTheme.color(context, R.color.nyota_text_primary)
        )
        descriptionView.setTextColor(
            NyotaTheme.color(context, R.color.nyota_text_muted)
        )
    }

    private fun rowBackground(focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = NyotaTheme.dp(context, 14).toFloat()
            setColor(
                NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_surface_focused else R.color.nyota_surface
                )
            )
            setStroke(
                NyotaTheme.dp(context, if (focused) 2 else 1),
                NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_accent else R.color.nyota_outline
                )
            )
        }

    fun setTitle(value: String) {
        titleView.text = value
        contentDescription = listOf(titleView.text, descriptionView.text)
            .filter { it.isNotBlank() }
            .joinToString(". ")
    }

    fun setDescription(value: String) {
        descriptionView.text = value
        contentDescription = listOf(titleView.text, descriptionView.text)
            .filter { it.isNotBlank() }
            .joinToString(". ")
    }
}
