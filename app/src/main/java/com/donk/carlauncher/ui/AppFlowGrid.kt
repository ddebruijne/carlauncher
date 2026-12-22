package com.donk.carlauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * All-apps grid: app entries (icon with the label right next to it) flow
 * top-to-bottom in columns and the whole grid scrolls horizontally,
 * mirroring the tile canvas. Wrap in a HorizontalScrollView with
 * fillViewport=true and layout_height=match_parent.
 */
class AppFlowGrid @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    interface Listener {
        fun onAppClicked(app: AppEntry)
        fun onAppLongClicked(app: AppEntry)
    }

    var listener: Listener? = null

    private val gap = dp(8)
    private val padding = dp(16)
    private val entryWidth = dp(260)
    private val entryHeight = dp(80)

    private var apps: List<AppEntry> = emptyList()
    private val viewCache = mutableMapOf<String, View>()

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    fun setApps(newApps: List<AppEntry>) {
        val newKeys = newApps.map { it.key }
        val currentKeys = apps.map { it.key }
        apps = newApps
        if (newKeys == currentKeys && childCount == newApps.size) return

        val newViews = newApps.map { app ->
            val view = viewCache[app.key] ?: AppEntryView(context).also { viewCache[app.key] = it }
            bindView(view, app)
            view
        }
        viewCache.keys.retainAll(newKeys.toSet())
        removeAllViews()
        newViews.forEach { addView(it) }
        requestLayout()
    }

    private fun bindView(view: View, app: AppEntry) {
        (view as AppEntryView).bind(app)
        view.setOnClickListener { listener?.onAppClicked(app) }
        view.setOnLongClickListener {
            listener?.onAppLongClicked(app)
            true
        }
    }

    private fun rowCountFor(height: Int): Int =
        ((height - 2 * padding + gap) / (entryHeight + gap)).coerceAtLeast(1)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val rows = rowCountFor(heightSize)
        val columns = (apps.size + rows - 1) / rows
        val totalWidth = if (columns == 0) {
            2 * padding
        } else {
            padding + columns * entryWidth + (columns - 1) * gap + padding
        }
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(entryWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(entryHeight, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(
            resolveSize(totalWidth, widthMeasureSpec),
            resolveSize(heightSize, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rows = rowCountFor(b - t)
        for (i in 0 until childCount) {
            val col = i / rows
            val row = i % rows
            val left = padding + col * (entryWidth + gap)
            val top = padding + row * (entryHeight + gap)
            getChildAt(i).layout(left, top, left + entryWidth, top + entryHeight)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
