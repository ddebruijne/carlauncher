package com.donk.carlauncher.mediatile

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
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.tileapi.TileContentState
import com.donk.carlauncher.tileapi.TileContentView

/**
 * The media tile's content, hosted by the launcher via the tiles.xml `view`
 * attribute. Owns the now-playing card: album art background with a slide
 * transition on track change (old art pans out left, new art slides in from
 * the right), the player app name as title and artist - title as subtitle.
 *
 * The slide triggers on an actual pixel change (Bitmap.sameAs), so provider
 * push ordering and same-track re-pushes never misfire it.
 */
class MediaTileContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), TileContentView {

    private val iconView = ImageView(context)
    private val subtitleView = TextView(context)
    private val titleView = TextView(context)
    private val textBlock = LinearLayout(context)

    private val scrimPaint = Paint()
    private var scrimHeight = -1f
    private var artBackground = false

    private var shownArt: Bitmap? = null
    private var slideDrawable: SlideDrawable? = null
    private var slideAnimator: ValueAnimator? = null

    init {
        iconView.setImageResource(R.drawable.ic_media)
        addView(iconView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })

        textBlock.orientation = LinearLayout.VERTICAL
        textBlock.gravity = Gravity.START
        subtitleView.setTextColor(0xCCFFFFFF.toInt())
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        subtitleView.typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
        subtitleView.maxLines = 1
        subtitleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setTextColor(Color.WHITE)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        titleView.typeface = ResourcesCompat.getFont(context, R.font.ubuntu_regular)
        titleView.maxLines = 1
        titleView.ellipsize = TextUtils.TruncateAt.END
        // Full-width block: subtitle and title may use the whole tile width
        // (minus margins) and ellipsize at its edge. The params are explicit
        // because a vertical LinearLayout defaults its children to
        // MATCH_PARENT width, which makes a WRAP_CONTENT block hug the
        // widest child instead of filling the tile.
        textBlock.addView(subtitleView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        textBlock.addView(titleView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        addView(textBlock, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            marginStart = dp(16)
            marginEnd = dp(16)
            bottomMargin = dp(16)
        })
    }

    override fun onTileState(state: TileContentState) {
        val newArt = state.art
        val slide = slideDrawable
        // A re-push of the slide's target image (new bitmap instance, same
        // pixels) must not interrupt the running transition.
        val slideActive = slide != null && newArt != null && newArt.sameAs(slide.to)
        if (!slideActive) {
            slideDrawable = null
            slideAnimator?.cancel()
            slideAnimator = null
            artBackground = newArt != null
            background = if (newArt != null) ArtDrawable(newArt) else ColorDrawable(state.color)
            if (newArt != null) {
                if (shownArt != null && !newArt.sameAs(shownArt!!)) {
                    startSlide(shownArt!!, newArt)
                }
                shownArt = newArt
            }
        }
        iconView.visibility = if (newArt != null || slideActive) GONE else VISIBLE
        subtitleView.text = state.text
        subtitleView.visibility = if (state.text.isNullOrEmpty()) GONE else VISIBLE
        titleView.text = state.title?.takeIf { it.isNotBlank() } ?: state.label
    }

    private fun startSlide(from: Bitmap, to: Bitmap) {
        slideDrawable = null
        slideAnimator?.cancel()
        val d = SlideDrawable(from, to)
        slideDrawable = d
        artBackground = true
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
                        artBackground = true
                        background = ArtDrawable(to)
                    }
                }
            })
            start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (artBackground) {
            // Bottom scrim so the text stays readable over artwork.
            val h = height.toFloat()
            if (scrimHeight != h) {
                scrimHeight = h
                scrimPaint.shader = LinearGradient(
                    0f, h * 0.5f, 0f, h,
                    Color.TRANSPARENT, 0xB3000000.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), h, scrimPaint)
        }
        super.dispatchDraw(canvas)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val SLIDE_DURATION_MS = 250L
    }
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

/**
 * Background drawable for the slide track transition: the old art pans out
 * to the left while the new art slides in from the right, clipped so nothing
 * leaves the tile boundary.
 */
private class SlideDrawable(private val from: Bitmap, val to: Bitmap) : Drawable() {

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
