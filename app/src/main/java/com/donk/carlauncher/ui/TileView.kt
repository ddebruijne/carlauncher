package com.donk.carlauncher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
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
 * A single Metro-style tile: flat color, centered icon, title (label) at the
 * bottom start with the optional provider state text as a subtitle above it.
 * A provider-supplied state title replaces the label. In edit mode shows a
 * remove badge and an outline.
 */
class TileView(context: Context) : FrameLayout(context) {

    var tileKey: String = ""

    /** Test raised-plexiglass effect (lit bevels; the grid draws the cast
     *  shadow); flip to false to disable. */
    var glassEffectEnabled: Boolean = true

    // Bevel paints; colors are lerped per-draw in dispatchDraw between the
    // raised and depressed looks. faceShade darkens the sunken surface.
    private val topBevelPaint = Paint().apply { color = TOP_RAISED }
    private val bottomBevelPaint = Paint().apply { color = BOTTOM_RAISED }
    private val leftBevelPaint = Paint().apply { color = LEFT_RAISED }
    private val rightBevelPaint = Paint().apply { color = RIGHT_RAISED }
    private val faceShadePaint = Paint().apply { color = Color.BLACK }

    /** True when the current state carries a background image (e.g. album art). */
    private var hasArt = false
    private var scrimHeight = -1f
    private val scrimPaint = Paint()

    // Slide transition between tracks: the old art pans out to the right
    // while the new art slides in from the left, clipped to the tile.
    // shownArt is the art on screen (or the slide's target); comparing pixels
    // (sameAs) rather than bitmap instances keeps same-track re-pushes from
    // retriggering the animation, whatever order providers push text and art.
    private var shownArt: Bitmap? = null
    private var slideDrawable: ArtSlideDrawable? = null
    private var slideAnimator: ValueAnimator? = null

    // Clock roll (largeState tiles): the text renders as one clipped cell per
    // character, so only the characters that actually change roll, and each
    // roll is clipped to its cell — the text line — instead of crossing the
    // whole tile.
    private val charRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
    }
    private val largeFont = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = largeFont }
    private var largeMode = false
    private var pendingLargeText: String? = null
    private var renderedLargeText: String? = null
    private var renderW = 0
    private var renderH = 0
    private var rollAnimator: ValueAnimator? = null
    private val rollingCells = mutableListOf<Pair<TextView, TextView>>() // ghost to char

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
        textBlock.addView(charRow)
        addView(textBlock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            marginStart = dp(16)
            marginEnd = dp(16)
            bottomMargin = dp(16)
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

        val art = state?.art
        val slide = slideDrawable
        // A re-push of the slide's target image (new bitmap instance, same
        // pixels) must not interrupt the running transition.
        val slideActive = slide != null && art != null && art.sameAs(slide.to)
        hasArt = art != null || slideActive
        if (!slideActive) {
            slideDrawable = null
            slideAnimator?.cancel()
            slideAnimator = null
            background = if (art != null) ArtDrawable(art) else ColorDrawable(descriptor.color)
            if (art != null) {
                // Slide on an actual art change; same-track re-pushes (same
                // pixels) swap the bitmap silently.
                if (shownArt != null && !art.sameAs(shownArt!!)) {
                    startSlideAnimation(shownArt!!, art)
                }
                shownArt = art
            }
        }
        alpha = if (state?.enabled == false) 0.55f else 1f

        val iconSize = if (minOf(placed.width, placed.height) >= 2) dp(72) else dp(48)
        iconView.layoutParams = LayoutParams(iconSize, iconSize).apply {
            gravity = Gravity.CENTER
        }
        iconView.setImageDrawable(descriptor.icon)

        labelView.text = descriptor.label
        stateView.text = state?.text

        if (descriptor.largeState && !state?.text.isNullOrEmpty()) {
            // Value-first tile: the state text is the content, rendered as one
            // clipped cell per character and sized to fill the tile.
            largeMode = true
            iconView.visibility = GONE
            labelView.visibility = GONE
            stateView.visibility = GONE
            charRow.visibility = VISIBLE
            textBlock.gravity = Gravity.CENTER
            textBlock.setPadding(dp(10), dp(10), dp(10), dp(10))
            textBlock.layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT
            ).apply { gravity = Gravity.CENTER }
            pendingLargeText = state?.text
            renderLargeText()
        } else {
            largeMode = false
            charRow.visibility = GONE
            // Standard tile: centered icon, title (label) at the bottom start
            // with the state text as a subtitle above it. Art tiles drop the
            // icon; without a provider-supplied title they keep the legacy
            // look (state text as the label over the artwork).
            val title = state?.title?.takeIf { it.isNotBlank() }
            if (hasArt) {
                iconView.visibility = GONE
                labelView.visibility = VISIBLE
                labelView.text = title ?: state?.text?.takeIf { it.isNotBlank() } ?: descriptor.label
                stateView.visibility =
                    if (title != null && !state?.text.isNullOrEmpty()) VISIBLE else GONE
            } else {
                iconView.visibility = if (descriptor.icon != null) VISIBLE else GONE
                labelView.visibility = VISIBLE
                labelView.text = title ?: descriptor.label
                stateView.visibility = if (state?.text.isNullOrEmpty()) GONE else VISIBLE
            }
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
                marginStart = dp(16)
                marginEnd = dp(16)
                bottomMargin = dp(16)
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

    /** Slides the background art from [from] to [to], panning right. */
    private fun startSlideAnimation(from: Bitmap, to: Bitmap) {
        slideDrawable = null
        slideAnimator?.cancel()
        val d = ArtSlideDrawable(from, to)
        slideDrawable = d
        background = d
        slideAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SLIDE_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { d.progress = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (slideDrawable === d) {
                        slideDrawable = null
                        slideAnimator = null
                        background = ArtDrawable(to)
                    }
                }
            })
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) renderLargeText()
    }

    /**
     * Renders the largeState text as one clipped cell per character, sized to
     * fill the tile. Characters that changed since the last render get a
     * ghost of the old character and roll — old up and out, new in from
     * below — clipped to the cell (the text line), not the whole tile.
     * Re-binds with unchanged text and size are no-ops, so a running roll is
     * never disturbed.
     */
    private fun renderLargeText() {
        val text = pendingLargeText
        if (!largeMode || text == null) return
        if (text == renderedLargeText && width == renderW && height == renderH &&
            charRow.childCount > 0
        ) return
        val availW = width - 2 * dp(10)
        val availH = height - 2 * dp(10)
        if (availW <= 0 || availH <= 0) return

        rollAnimator?.cancel()
        rollAnimator = null
        rollingCells.clear()
        charRow.removeAllViews()

        val sizePx = computeLargeTextSize(text, availW, availH)
        measurePaint.textSize = sizePx
        val fm = measurePaint.fontMetrics
        val lineH = (fm.descent - fm.ascent).toInt() + 1
        var digitW = 0f
        for (d in '0'..'9') digitW = maxOf(digitW, measurePaint.measureText(d.toString()))
        val digitWidth = digitW.toInt() + 1

        val old = renderedLargeText
        text.forEachIndexed { i, ch ->
            val cell = FrameLayout(context)
            val cw = if (ch.isDigit()) digitWidth
            else measurePaint.measureText(ch.toString()).toInt() + 1
            cell.layoutParams = LinearLayout.LayoutParams(cw, lineH)
            val charView = largeCharView(ch.toString(), sizePx)
            cell.addView(charView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
            // Length changes shift every position, so all characters roll.
            if (old != null && (old.length != text.length || old[i] != ch)) {
                val oldCh = if (old.length == text.length) old[i] else old.getOrNull(i)
                val ghost = largeCharView(oldCh?.toString() ?: "", sizePx)
                cell.addView(ghost, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ))
                rollingCells.add(ghost to charView)
            }
            charRow.addView(cell)
        }
        renderedLargeText = text
        renderW = width
        renderH = height

        if (rollingCells.isNotEmpty()) startRoll(lineH)
    }

    /** Largest auto-size step (200..12sp, step 2) whose text fits the tile. */
    private fun computeLargeTextSize(text: String, availW: Int, availH: Int): Float {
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

    private fun largeCharView(text: String, sizePx: Float): TextView =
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
            duration = CLOCK_ROLL_DURATION_MS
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

    /** 0 = raised, 1 = fully depressed; the grid reads this to fade the cast shadow. */
    var pressProgress: Float = 0f
        private set

    private var wasPressed = false

    private val pressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        addUpdateListener {
            val p = it.animatedValue as Float
            pressProgress = p
            // The content sinks with the surface but stays inside the tile.
            val sink = dp(CONTENT_SINK_DP) * p
            iconView.translationY = sink
            textBlock.translationY = sink
            invalidate()
            // The grid redraws its cast shadow every frame — a child's
            // property change alone does not redraw the parent.
            invalidateParent()
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isPressed != wasPressed) {
            wasPressed = isPressed
            // The tile falls in on itself: the bevel lighting inverts, the
            // face darkens, the content sinks, and the grid fades the cast
            // shadow out as pressProgress rises.
            pressAnimator.cancel()
            pressAnimator.setFloatValues(pressProgress, if (isPressed) 1f else 0f)
            pressAnimator.duration = if (isPressed) 40 else 90
            pressAnimator.start()
        }
    }

    private fun invalidateParent() {
        (parent as? View)?.invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (hasArt) {
            // Bottom scrim so the label stays readable over artwork.
            if (scrimHeight != h) {
                scrimHeight = h
                scrimPaint.shader = LinearGradient(
                    0f, h * 0.5f, 0f, h,
                    Color.TRANSPARENT, 0xB3000000.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
        if (glassEffectEnabled) {
            // Bevels sit on the tile surface under the content: drawn after
            // the background (View.draw() renders it before dispatchDraw).
            // Raised, the top/left edges catch the light; depressed, the
            // lighting inverts — the recess shadows its top/left inner walls
            // while the far bottom/right walls catch the light.
            val p = pressProgress
            topBevelPaint.color = lerpColor(TOP_RAISED, TOP_PRESSED, p)
            leftBevelPaint.color = lerpColor(LEFT_RAISED, LEFT_PRESSED, p)
            bottomBevelPaint.color = lerpColor(BOTTOM_RAISED, BOTTOM_PRESSED, p)
            rightBevelPaint.color = lerpColor(RIGHT_RAISED, RIGHT_PRESSED, p)
            canvas.drawRect(0f, 0f, w, dp(2).toFloat(), topBevelPaint)
            canvas.drawRect(0f, 0f, dp(1).toFloat(), h, leftBevelPaint)
            canvas.drawRect(0f, h - dp(4), w, h, bottomBevelPaint)
            canvas.drawRect(w - dp(2), 0f, w, h, rightBevelPaint)
            // The sunken face sits in the rim's shadow.
            if (p > 0f) {
                faceShadePaint.alpha = (0x14 * p).toInt()
                canvas.drawRect(0f, 0f, w, h, faceShadePaint)
            }
        }
        super.dispatchDraw(canvas)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).toInt(),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    companion object {
        /** How far the content sinks when pressed, in dp. */
        private const val CONTENT_SINK_DP = 2

        /** Slide transition duration, in ms. */
        private const val SLIDE_DURATION_MS = 250L

        /** Clock roll duration, in ms. */
        private const val CLOCK_ROLL_DURATION_MS = 250L

        // Bevel colors: raised (lit top/left, shaded bottom/right) and
        // depressed (inverted — shadowed top/left, lit bottom/right).
        private val TOP_RAISED = 0xCCFFFFFF.toInt()
        private val TOP_PRESSED = 0x59000000
        private val LEFT_RAISED = 0x66FFFFFF.toInt()
        private val LEFT_PRESSED = 0x33000000
        private val BOTTOM_RAISED = 0x38000000
        private val BOTTOM_PRESSED = 0x66FFFFFF.toInt()
        private val RIGHT_RAISED = 0x33000000
        private val RIGHT_PRESSED = 0x40FFFFFF.toInt()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}

/**
 * Background drawable for the slide track transition: the old art pans out
 * to the left while the new art slides in from the right, clipped so nothing
 * leaves the tile boundary.
 */
private class ArtSlideDrawable(private val from: Bitmap, val to: Bitmap) : Drawable() {

    var progress: Float = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        canvas.save()
        canvas.clipRect(b)
        drawFace(canvas, from, b, -progress * b.width())
        drawFace(canvas, to, b, (1f - progress) * b.width())
        canvas.restore()
    }

    private fun drawFace(canvas: Canvas, bitmap: Bitmap, b: Rect, offsetX: Float) {
        val scale = maxOf(
            b.width() / bitmap.width.toFloat(),
            b.height() / bitmap.height.toFloat()
        )
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val dx = b.left + (b.width() - dw) / 2f + offsetX
        val dy = b.top + (b.height() - dh) / 2f
        canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + dw, dy + dh), paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Background drawable that draws a bitmap center-cropped to the view bounds. */
private class ArtDrawable(private val bitmap: Bitmap) : Drawable() {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty || bitmap.width == 0 || bitmap.height == 0) return
        val scale = maxOf(
            b.width() / bitmap.width.toFloat(),
            b.height() / bitmap.height.toFloat()
        )
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val dx = b.left + (b.width() - dw) / 2f
        val dy = b.top + (b.height() - dh) / 2f
        canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + dw, dy + dh), paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
