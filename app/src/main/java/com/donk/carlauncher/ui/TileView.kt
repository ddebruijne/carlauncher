package com.donk.carlauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.R
import com.donk.carlauncher.tiles.ExtensionViewLoader
import com.donk.carlauncher.tiles.PlacedTile
import com.donk.carlauncher.tiles.TileDescriptor
import com.donk.carlauncher.tiles.TileState
import com.donk.carlauncher.tileapi.TileContentState
import com.donk.carlauncher.tileapi.TileContentView

/**
 * A single Metro-style tile: flat color, centered icon, title (label) at the
 * bottom start with the optional provider state text as a subtitle above it.
 * A provider-supplied state title replaces the label. Tiles that declare a
 * `view` class in their XML get a hosted content view from the provider's APK
 * instead of this generic rendering. In edit mode shows a remove badge and an
 * outline.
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

    // Hosted content view (tiles.xml `view` attribute), loaded from the
    // provider's APK. Null when the tile uses generic rendering.
    private var hostedView: View? = null
    private var hostedClass: String? = null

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

        val hosted = descriptor.viewClass != null && hostContentView(descriptor, state)
        if (!hosted) {
            unhostContentView()
            bindGeneric(descriptor, placed, state)
        }

        alpha = if (state?.enabled == false) 0.55f else 1f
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

    /**
     * Hosts the provider's content view (tiles.xml `view` attribute) and
     * forwards the latest state to it. Returns false when the class cannot be
     * loaded or instantiated, so the caller falls back to generic rendering.
     */
    private fun hostContentView(descriptor: TileDescriptor, state: TileState?): Boolean {
        val className = descriptor.viewClass ?: return false
        if (hostedView == null || hostedClass != className) {
            val cls = ExtensionViewLoader.load(context, descriptor.providerPackage, className)
            val view = try {
                cls?.getConstructor(Context::class.java)
                    ?.newInstance(extensionContext(descriptor.providerPackage)) as? View
            } catch (e: Exception) {
                null
            }
            if (view == null) return false
            hostedView?.let { removeView(it) }
            hostedView = view
            hostedClass = className
            // Below the remove badge, above the (hidden) generic content.
            addView(view, indexOfChild(textBlock),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        iconView.visibility = GONE
        labelView.visibility = GONE
        stateView.visibility = GONE
        textBlock.visibility = GONE
        hasArt = false
        background = ColorDrawable(descriptor.color)
        (hostedView as? TileContentView)?.onTileState(
            TileContentState(
                text = state?.text,
                title = state?.title,
                label = descriptor.label,
                color = descriptor.color,
                enabled = state?.enabled ?: true,
                art = state?.art
            )
        )
        return true
    }

    private fun unhostContentView() {
        hostedView?.let { removeView(it) }
        hostedView = null
        hostedClass = null
        textBlock.visibility = VISIBLE
    }

    private fun extensionContext(providerPackage: String): Context =
        try {
            context.createPackageContext(providerPackage, 0)
        } catch (e: Exception) {
            context
        }

    /** Generic rendering for tiles without a hosted content view. */
    private fun bindGeneric(descriptor: TileDescriptor, placed: PlacedTile, state: TileState?) {
        val art = state?.art
        hasArt = art != null
        background = if (art != null) ArtDrawable(art) else ColorDrawable(descriptor.color)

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
            stateView.ellipsize = TextUtils.TruncateAt.END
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
            // Full-width block so long state text can run to the tile edge
            // (minus margins) instead of hugging the widest child.
            textBlock.layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                marginStart = dp(16)
                marginEnd = dp(16)
                bottomMargin = dp(16)
            }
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
            hostedView?.translationY = sink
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
        val hosted = hostedView != null
        if (!hosted && hasArt) {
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
        // Generic content draws over the glass; a hosted view paints its own
        // opaque content, so its glass is drawn on top instead.
        if (!hosted) drawGlass(canvas, w, h)
        super.dispatchDraw(canvas)
        if (hosted) drawGlass(canvas, w, h)
    }

    private fun drawGlass(canvas: Canvas, w: Float, h: Float) {
        if (!glassEffectEnabled) return
        // Bevels sit on the tile surface. Raised, the top/left edges catch the
        // light; depressed, the lighting inverts — the recess shadows its
        // top/left inner walls while the far bottom/right walls catch the
        // light.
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

    private fun lerpColor(a: Int, b: Int, t: Float): Int = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).toInt(),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    companion object {
        /** How far the content sinks when pressed, in dp. */
        private const val CONTENT_SINK_DP = 2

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
