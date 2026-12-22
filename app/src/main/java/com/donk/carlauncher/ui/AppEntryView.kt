package com.donk.carlauncher.ui

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.R

/** Single app entry: icon with the label right next to it. */
class AppEntryView(context: Context) : LinearLayout(context) {

    private val iconView = ImageView(context)
    private val labelView = TextView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), 0, dp(8), 0)

        val ta = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        background = ta.getDrawable(0)
        ta.recycle()

        val iconSize = dp(56)
        addView(iconView, LayoutParams(iconSize, iconSize))

        labelView.setTextColor(0xFFFFFFFF.toInt())
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        labelView.typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
        labelView.maxLines = 1
        labelView.ellipsize = TextUtils.TruncateAt.END
        addView(labelView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(12)
        })
    }

    fun bind(app: AppEntry) {
        iconView.setImageDrawable(app.icon)
        iconView.visibility = if (app.icon != null) VISIBLE else GONE
        labelView.text = app.label
        contentDescription = app.label
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
