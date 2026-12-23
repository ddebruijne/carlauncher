package com.donk.carlauncher.ui

import android.animation.LayoutTransition
import android.content.ClipData
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.DragEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import com.donk.carlauncher.tiles.PlacedTile
import com.donk.carlauncher.tiles.TileDescriptor
import com.donk.carlauncher.tiles.TileState
import kotlin.math.floor

/**
 * Metro-style tile canvas on a unit-cell grid. Every tile occupies an explicit
 * (col, row) cell span, so empty cells are real gaps that tiles can be dragged
 * into — dropping anywhere snaps to the closest cell that fits, and a
 * highlight shows the target while dragging.
 *
 * Wrap in a HorizontalScrollView with fillViewport=true and
 * layout_height=match_parent. Cell positions come from [PlacedTile.col]/[row];
 * fit resolution during drags is delegated to [positionResolver].
 */
class TileGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    interface Listener {
        fun onTileClicked(key: String)
        fun onTileLongClicked(key: String)
        fun onTileRemoveClicked(key: String)
        fun onTileDroppedAt(draggedKey: String, col: Int, row: Int)
    }

    var listener: Listener? = null

    /** Resolves a desired drop cell to the closest cell that actually fits (backed by TileRepository). */
    var positionResolver: ((key: String, col: Int, row: Int, w: Int, h: Int) -> Pair<Int, Int>)? = null

    var editMode: Boolean = false
        set(value) {
            field = value
            applyEditMode()
        }

    var rowCount: Int = 3
        set(value) {
            field = value
            requestLayout()
        }

    /** Width of the scrolling viewport; [visibleColumns] columns are fit into it. */
    var viewportWidth: Int = 0
        set(value) {
            field = value
            requestLayout()
        }

    /** Columns that should fit across the viewport with equal padding on both sides. */
    var visibleColumns: Int = 6
        set(value) {
            field = value
            requestLayout()
        }

    private val gap = dp(8)
    private val padding = dp(24)

    private data class Item(
        val descriptor: TileDescriptor,
        val placed: PlacedTile,
        val state: TileState?
    )

    private val items = mutableListOf<Item>()
    private val viewCache = mutableMapOf<String, TileView>()

    private var dropRect: RectF? = null
    /** Horizontal offset centering the content when it is narrower than the view. */
    private var contentOffsetX = 0

    // Drag-to-new-columns support: while a tile drag is active the canvas
    // measures extra empty columns to the right, and the scroll view
    // auto-scrolls while the drag hovers near a viewport edge.
    private var dragActive = false
    private var lastDragViewportX = 0f
    private var lastDragY = 0f
    private var lastDragKey: String? = null
    private val scrollHandler = Handler(Looper.getMainLooper())
    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (!dragActive) return
            val sv = parent as? HorizontalScrollView ?: return
            val edge = dp(72)
            val step = dp(20)
            when {
                lastDragViewportX > sv.width - edge -> sv.scrollBy(step, 0)
                lastDragViewportX < edge -> sv.scrollBy(-step, 0)
                else -> return
            }
            // Keep the drop indicator under the finger as the canvas moves.
            lastDragKey?.let { key ->
                updateDropTarget(key, lastDragViewportX + sv.scrollX, lastDragY)
            }
            scrollHandler.postDelayed(this, 30)
        }
    }
    private val castShadowPaint = Paint().apply {
        color = Color.BLACK
    }
    private val indicatorFill = Paint().apply {
        color = 0x33FFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val indicatorStroke = Paint().apply {
        color = 0xAAFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = dp(2).toFloat()
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    fun setTiles(newItems: List<Triple<TileDescriptor, PlacedTile, TileState?>>) {
        items.clear()
        items.addAll(newItems.map { Item(it.first, it.second, it.third) })

        val newViews = items.map { item ->
            val view = viewCache[item.placed.key] ?: TileView(context).also {
                viewCache[item.placed.key] = it
            }
            bindView(view, item)
            view
        }
        viewCache.keys.retainAll(items.map { it.placed.key }.toSet())

        val currentViews = (0 until childCount).map { getChildAt(it) }
        if (currentViews != newViews) {
            removeAllViews()
            newViews.forEach { addView(it) }
        }
        requestLayout()
    }

    private fun bindView(view: TileView, item: Item) {
        view.bind(item.descriptor, item.placed, item.state, editMode)
        view.setOnClickListener { listener?.onTileClicked(item.descriptor.key) }
        view.setOnLongClickListener {
            if (editMode) {
                startTileDrag(view)
            } else {
                listener?.onTileLongClicked(item.descriptor.key)
            }
            true
        }
        view.removeButton.setOnClickListener { listener?.onTileRemoveClicked(item.descriptor.key) }
        view.setOnDragListener(dragListener)
    }

    private fun applyEditMode() {
        items.forEachIndexed { index, item ->
            (getChildAt(index) as? TileView)?.bind(item.descriptor, item.placed, item.state, editMode)
        }
    }

    private fun startTileDrag(view: TileView) {
        // Extend the canvas with empty columns so the drag can reach them.
        dragActive = true
        requestLayout()
        view.startDragAndDrop(
            ClipData.newPlainText("tile", view.tileKey),
            DragShadowBuilder(view),
            view,
            0
        )
        view.alpha = 0.4f
    }

    /**
     * One listener shared by all tiles and the grid itself. Event coordinates
     * are converted to grid space via the receiving view's offset (the grid's
     * own offset is 0), so drops work on tiles, on gaps and on empty canvas.
     */
    private val dragListener = OnDragListener { v, event ->
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> true
            DragEvent.ACTION_DRAG_LOCATION -> {
                val dragged = event.localState as? TileView
                if (dragged != null) {
                    val gx = v.left + event.x
                    val gy = v.top + event.y
                    updateDropTarget(dragged.tileKey, gx, gy)
                    val sv = parent as? HorizontalScrollView
                    if (sv != null) {
                        lastDragViewportX = gx - sv.scrollX
                        lastDragY = gy
                        lastDragKey = dragged.tileKey
                        scrollHandler.removeCallbacks(autoScrollRunnable)
                        scrollHandler.post(autoScrollRunnable)
                    }
                }
                true
            }
            DragEvent.ACTION_DROP -> {
                val dragged = event.localState as? TileView
                if (dragged != null) {
                    val cell = resolveDropCell(dragged.tileKey, v.left + event.x, v.top + event.y)
                    if (cell != null) {
                        listener?.onTileDroppedAt(dragged.tileKey, cell.first, cell.second)
                    }
                }
                clearDropTarget()
                true
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                if (event.localState === v) v.alpha = 1f
                dragActive = false
                scrollHandler.removeCallbacks(autoScrollRunnable)
                clearDropTarget()
                requestLayout()
                true
            }
            else -> true
        }
    }

    init {
        layoutTransition = LayoutTransition().apply {
            disableTransitionType(LayoutTransition.APPEARING)
            disableTransitionType(LayoutTransition.DISAPPEARING)
            setDuration(150)
        }
        setOnDragListener(dragListener)
    }

    /** Snaps the drop point to a cell (tile centered on the finger) and resolves fit. */
    private fun resolveDropCell(key: String, gx: Float, gy: Float): Pair<Int, Int>? {
        val item = items.find { it.placed.key == key } ?: return null
        val unit = unit(height)
        if (unit <= 0) return null
        val w = item.placed.width
        val h = item.placed.height.coerceIn(1, rowCount)
        val tileW = w * unit + (w - 1) * gap
        val tileH = h * unit + (h - 1) * gap
        val col = floor((gx - contentOffsetX - padding - tileW / 2f) / (unit + gap)).toInt()
        val row = floor((gy - padding - tileH / 2f) / (unit + gap)).toInt()
        val resolver = positionResolver
        return if (resolver != null) {
            resolver(key, col, row, w, h)
        } else {
            col.coerceAtLeast(0) to row.coerceIn(0, (rowCount - h).coerceAtLeast(0))
        }
    }

    private fun updateDropTarget(key: String, gx: Float, gy: Float) {
        val cell = resolveDropCell(key, gx, gy) ?: return
        val item = items.find { it.placed.key == key } ?: return
        val unit = unit(height)
        if (unit <= 0) return
        val w = item.placed.width
        val h = item.placed.height.coerceIn(1, rowCount)
        val left = contentOffsetX + padding + cell.first * (unit + gap)
        val top = padding + cell.second * (unit + gap)
        dropRect = RectF(
            left.toFloat(),
            top.toFloat(),
            (left + w * unit + (w - 1) * gap).toFloat(),
            (top + h * unit + (h - 1) * gap).toFloat()
        )
        invalidate()
    }

    private fun clearDropTarget() {
        if (dropRect != null) {
            dropRect = null
            invalidate()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        // Cast shadows for raised-glass tiles, drawn on the canvas in the gap
        // below each tile. Children are clipped to their own bounds, so a
        // TileView cannot draw its own cast shadow — the grid draws it here,
        // before the children so tiles always sit on top of it.
        for (i in 0 until childCount) {
            val child = getChildAt(i) as? TileView ?: continue
            if (!child.glassEffectEnabled) continue
            // Two solid bands fake a soft falloff without gradients; the
            // second, wider band tucks under the next row's tiles. The shadow
            // fades out as the tile falls in on itself (pressProgress rises).
            val lift = (1f - child.pressProgress).coerceIn(0f, 1f)
            castShadowPaint.alpha = (0x33 * child.alpha * lift).toInt()
            canvas.drawRect(
                (child.left + dp(2)).toFloat(), (child.bottom + dp(2)).toFloat(),
                (child.right - dp(2)).toFloat(), (child.bottom + dp(5)).toFloat(),
                castShadowPaint
            )
            castShadowPaint.alpha = (0x1A * child.alpha * lift).toInt()
            canvas.drawRect(
                (child.left + dp(4)).toFloat(), (child.bottom + dp(5)).toFloat(),
                (child.right - dp(4)).toFloat(), (child.bottom + dp(9)).toFloat(),
                castShadowPaint
            )
        }
        super.dispatchDraw(canvas)
        dropRect?.let { r ->
            val radius = dp(4).toFloat()
            canvas.drawRoundRect(r, radius, radius, indicatorFill)
            canvas.drawRoundRect(r, radius, radius, indicatorStroke)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val unit = unit(heightSize)
        var maxCol = 0
        for (i in items.indices) {
            val p = items[i].placed
            val w = p.width
            val h = p.height.coerceIn(1, rowCount)
            maxCol = maxOf(maxCol, p.col.coerceAtLeast(0) + w)
            getChildAt(i)?.measure(
                MeasureSpec.makeMeasureSpec(w * unit + (w - 1) * gap, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h * unit + (h - 1) * gap, MeasureSpec.EXACTLY)
            )
        }
        val extraCols = if (dragActive) DRAG_EXTRA_COLUMNS else 0
        val totalWidth = if (items.isEmpty()) {
            2 * padding + extraCols * (unit + gap)
        } else {
            padding + (maxCol + extraCols) * (unit + gap) - gap + padding
        }
        setMeasuredDimension(
            resolveSize(totalWidth, widthMeasureSpec),
            resolveSize(heightSize, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val unit = unit(b - t)
        // Center the content horizontally so the padding is equal on both
        // sides when it is narrower than the viewport. Measured against the
        // viewport (not the view width) so extending the canvas for a drag
        // doesn't make the tiles jump.
        val maxCol = items.maxOfOrNull { it.placed.col.coerceAtLeast(0) + it.placed.width } ?: 0
        val contentWidth = if (items.isEmpty()) {
            2 * padding
        } else {
            padding + maxCol * (unit + gap) - gap + padding
        }
        val viewWidth = if (viewportWidth > 0) viewportWidth else (r - l)
        contentOffsetX = (viewWidth - contentWidth).coerceAtLeast(0) / 2
        for (i in items.indices) {
            val p = items[i].placed
            val w = p.width
            val h = p.height.coerceIn(1, rowCount)
            val left = contentOffsetX + padding + p.col.coerceAtLeast(0) * (unit + gap)
            val top = padding + p.row.coerceIn(0, (rowCount - h).coerceAtLeast(0)) * (unit + gap)
            getChildAt(i)?.layout(
                left,
                top,
                left + w * unit + (w - 1) * gap,
                top + h * unit + (h - 1) * gap
            )
        }
    }

    private fun unitFor(height: Int): Int =
        ((height - 2 * padding - (rowCount - 1) * gap) / rowCount).coerceAtLeast(1)

    /** Cell size that also lets [visibleColumns] columns fit the viewport width. */
    private fun unitForWidth(): Int {
        if (viewportWidth <= 0 || visibleColumns <= 0) return Int.MAX_VALUE
        return ((viewportWidth - 2 * padding - (visibleColumns - 1) * gap) / visibleColumns)
            .coerceAtLeast(1)
    }

    /** Cell size: small enough for both the row count and the visible columns. */
    private fun unit(height: Int): Int = minOf(unitFor(height), unitForWidth())

    companion object {
        /** Empty columns added to the right of the content while dragging. */
        private const val DRAG_EXTRA_COLUMNS = 3
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
