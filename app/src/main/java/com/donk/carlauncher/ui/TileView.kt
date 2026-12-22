package com.donk.carlauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.R
import com.donk.carlauncher.tiles.PlacedTile
import com.donk.carlauncher.tiles.TileDescriptor
import com.donk.carlauncher.tiles.TileState

/**
 * A single Metro-style tile: flat color, centered icon, label (and optional
 * provider state text) at the bottom start. In edit mode shows a remove badge
 * and an outline.
 */
class TileView(context: Context) : FrameLayout(context) {

    var tileKey: String = ""

    private val iconView = ImageView(context)
    private val labelView = TextView(context)
    private val stateView = TextView(context)
    private val textBlock = LinearLayout(context)
    val removeButton = TextView(context)

    init {
        addView(iconView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })

        textBlock.orientation = LinearLayout.VERTICAL
        textBlock.gravity = Gravity.START
        labelView.setTextColor(Color.WHITE)
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        labelView.typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
        labelView.maxLines = 1
        labelView.ellipsize = TextUtils.TruncateAt.END
        stateView.setTextColor(0xCCFFFFFF.toInt())
        stateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        stateView.typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
        stateView.maxLines = 1
        textBlock.addView(stateView)
        textBlock.addView(labelView)
        addView(textBlock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            marginStart = dp(12)
            marginEnd = dp(12)
            bottomMargin = dp(10)
        })

        removeButton.text = "×"
        removeButton.setTextColor(Color.WHITE)
        removeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        removeButton.gravity = Gravity.CENTER
        removeButton.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFE94560.toInt())
        }
        removeButton.visibility = GONE
        addView(removeButton, LayoutParams(dp(28), dp(28)).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = dp(6)
            marginEnd = dp(6)
        })
    }

    fun bind(descriptor: TileDescriptor, placed: PlacedTile, state: TileState?, editMode: Boolean) {
        tileKey = descriptor.key
        contentDescription = descriptor.label

        background = RippleDrawable(
            ColorStateList.valueOf(0x33FFFFFF),
            ColorDrawable(descriptor.color),
            null
        )
        alpha = if (state?.enabled == false) 0.55f else 1f

        val iconSize = if (minOf(placed.width, placed.height) >= 2) dp(72) else dp(48)
        iconView.layoutParams = LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER
        }
        iconView.setImageDrawable(descriptor.icon)

        labelView.text = descriptor.label
        stateView.text = state?.text

        if (descriptor.largeState && !state?.text.isNullOrEmpty()) {
            // Value-first tile: the state text is the content and sizes itself
            // freely to whatever tile it occupies — it re-scales continuously
            // as the tile is resized, filling the tile without clipping.
            iconView.visibility = GONE
            labelView.visibility = GONE
            stateView.visibility = VISIBLE
            stateView.setTextColor(Color.WHITE)
            stateView.gravity = Gravity.CENTER
            stateView.setAutoSizeTextTypeUniformWithConfiguration(
                12, 200, 2, TypedValue.COMPLEX_UNIT_SP
            )
            stateView.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            textBlock.gravity = Gravity.CENTER
            textBlock.setPadding(dp(10), dp(10), dp(10), dp(10))
            textBlock.layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT
            ).apply { gravity = Gravity.CENTER }
        } else {
            // Standard tile: centered icon, label at the bottom start with the
            // state text as a small line above it.
            iconView.visibility = if (descriptor.icon != null) VISIBLE else GONE
            labelView.visibility = VISIBLE
            stateView.visibility = if (state?.text.isNullOrEmpty()) GONE else VISIBLE
            stateView.setTextColor(0xCCFFFFFF.toInt())
            stateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            stateView.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
            stateView.gravity = Gravity.START
            stateView.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            labelView.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            textBlock.gravity = Gravity.START
            textBlock.setPadding(0, 0, 0, 0)
            textBlock.layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                marginStart = dp(12)
                marginEnd = dp(12)
                bottomMargin = dp(10)
            }
        }

        removeButton.visibility = if (editMode) VISIBLE else GONE
        foreground = if (editMode) {
            GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), 0x80FFFFFF.toInt())
            }
        } else {
            null
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
