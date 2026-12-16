package com.nyota.tv.ui.kit

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R

object NyotaDialog {

    fun confirm(
        context: Context,
        title: String,
        message: String,
        confirmLabel: String,
        destructive: Boolean = true,
        onConfirm: () -> Unit
    ): Dialog {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                NyotaTheme.dp(context, 24),
                NyotaTheme.dp(context, 22),
                NyotaTheme.dp(context, 24),
                NyotaTheme.dp(context, 20)
            )
            background = GradientDrawable().apply {
                cornerRadius = NyotaTheme.dp(context, 16).toFloat()
                setColor(NyotaTheme.color(context, R.color.nyota_surface))
                setStroke(
                    NyotaTheme.dp(context, 1),
                    NyotaTheme.color(context, R.color.nyota_outline)
                )
            }
        }

        val titleView = TextView(context).apply {
            text = title
            NyotaTheme.styleText(this, NyotaTheme.Type.SECTION, R.color.nyota_text_primary)
            includeFontPadding = false
        }
        val messageView = TextView(context).apply {
            text = message
            NyotaTheme.styleText(this, NyotaTheme.Type.BODY, R.color.nyota_text_secondary)
            setPadding(0, NyotaTheme.dp(context, 10), 0, NyotaTheme.dp(context, 18))
        }
        val buttonRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelButton = NyotaButton(
            context,
            NyotaButton.Variant.GHOST,
            context.getString(R.string.cancel)
        )
        val confirmButton = NyotaButton(
            context,
            if (destructive) NyotaButton.Variant.DESTRUCTIVE else NyotaButton.Variant.PRIMARY,
            confirmLabel
        )
        buttonRow.addView(cancelButton)
        buttonRow.addView(
            confirmButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = NyotaTheme.dp(context, 12) }
        )
        content.addView(titleView)
        content.addView(messageView)
        content.addView(buttonRow)

        val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_Dialog)
        dialog.setContentView(content)
        cancelButton.setOnClickListener { dialog.dismiss() }
        confirmButton.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        dialog.setOnShowListener {
            dialog.window?.let { window ->
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                val metrics = context.resources.displayMetrics
                val width = minOf(
                    (metrics.widthPixels * 0.6f).toInt(),
                    NyotaTheme.dp(context, 720)
                )
                window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
                window.attributes = window.attributes.apply {
                    gravity = Gravity.CENTER
                }
            }
            cancelButton.requestFocus()
        }
        dialog.show()
        return dialog
    }
}
