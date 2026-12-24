package com.donk.carlauncher.clocktile

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.tileapi.TileContentState
import com.donk.carlauncher.tileapi.TileContentView

/**
 * The clock tile's content, hosted by the launcher via the tiles.xml `view`
 * attribute. Renders the time as one clipped cell per character, sized to
 * fill the tile. On a text change only the characters that differ roll — old
 * up and out, new in from below — each clipped to its cell (the text line),
 * not the whole tile. Digits get uniform cell widths.
 */
class ClockContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), TileContentView {

    private val charRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val largeFont = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = largeFont }

    private var pendingText: String? = null
    private var renderedText: String? = null
    private var renderW = 0
    private var renderH = 0
    private var rollAnimator: ValueAnimator? = null
    private val rollingCells = mutableListOf<Pair<TextView, TextView>>() // ghost to char

    init {
        setPadding(dp(10), dp(10), dp(10), dp(10))
        addView(charRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
    }

    override fun onTileState(state: TileContentState) {
        background = ColorDrawable(state.color)
        pendingText = state.text
        render()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) render()
    }

    /**
     * Renders the text as one clipped cell per character. Re-binds with
     * unchanged text and size are no-ops, so a running roll is never
     * disturbed.
     */
    private fun render() {
        val text = pendingText ?: return
        if (text == renderedText && width == renderW && height == renderH &&
            charRow.childCount > 0
        ) return
        val availW = width - paddingLeft - paddingRight
        val availH = height - paddingTop - paddingBottom
        if (availW <= 0 || availH <= 0) return

        rollAnimator?.cancel()
        rollAnimator = null
        rollingCells.clear()
        charRow.removeAllViews()

        val sizePx = computeTextSize(text, availW, availH)
        measurePaint.textSize = sizePx
        val fm = measurePaint.fontMetrics
        val lineH = (fm.descent - fm.ascent).toInt() + 1
        var digitW = 0f
        for (d in '0'..'9') digitW = maxOf(digitW, measurePaint.measureText(d.toString()))
        val digitWidth = digitW.toInt() + 1

        val old = renderedText
        text.forEachIndexed { i, ch ->
            val cell = FrameLayout(context)
            val cw = if (ch.isDigit()) digitWidth
            else measurePaint.measureText(ch.toString()).toInt() + 1
            cell.layoutParams = LinearLayout.LayoutParams(cw, lineH)
            val charView = charView(ch.toString(), sizePx)
            cell.addView(charView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
            // Length changes shift every position, so all characters roll.
            if (old != null && (old.length != text.length || old[i] != ch)) {
                val oldCh = if (old.length == text.length) old[i] else old.getOrNull(i)
                val ghost = charView(oldCh?.toString() ?: "", sizePx)
                cell.addView(ghost, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ))
                rollingCells.add(ghost to charView)
            }
            charRow.addView(cell)
        }
        renderedText = text
        renderW = width
        renderH = height

        if (rollingCells.isNotEmpty()) startRoll(lineH)
    }

    /** Largest auto-size step (200..12sp, step 2) whose text fits the tile. */
    private fun computeTextSize(text: String, availW: Int, availH: Int): Float {
        val metrics = resources.displayMetrics
        var sp = 200
        while (sp > 12) {
            val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
            measurePaint.textSize = px
            val fm = measurePaint.fontMetrics
            if (measurePaint.measureText(text) <= availW && fm.descent - fm.ascent <= availH) return px
            sp -= 2
        }
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, metrics)
    }

    private fun charView(text: String, sizePx: Float): TextView =
        TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx)
            typeface = largeFont
            includeFontPadding = false
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
        }

    /** Rolls the changed characters: ghost up and out, new char in from below. */
    private fun startRoll(lineH: Int) {
        val h = lineH.toFloat()
        rollingCells.forEach { (ghost, char) ->
            ghost.translationY = 0f
            char.translationY = h
        }
        rollAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ROLL_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val p = it.animatedValue as Float
                rollingCells.forEach { (ghost, char) ->
                    ghost.translationY = -h * p
                    char.translationY = h * (1f - p)
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    rollingCells.forEach { (ghost, char) ->
                        (ghost.parent as? ViewGroup)?.removeView(ghost)
                        char.translationY = 0f
                    }
                    rollingCells.clear()
                    rollAnimator = null
                }
            })
            start()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val ROLL_DURATION_MS = 250L
    }
}
