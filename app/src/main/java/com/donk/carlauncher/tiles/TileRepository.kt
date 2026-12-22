package com.donk.carlauncher.tiles

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.donk.carlauncher.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * Discovers tile descriptors (built-in, extension packages, pinned apps),
 * owns the placed-tile layout (explicit grid positions, persisted as JSON)
 * and the latest state pushed by providers.
 *
 * The canvas is a unit-cell grid with [rowCount] rows and unlimited columns
 * (it scrolls horizontally). Every placed tile owns an explicit cell span,
 * so empty cells are real gaps that tiles can be moved into.
 */
class TileRepository(private val context: Context) {

    companion object {
        /** Provider package used for tiles pinned from the app drawer. Never a real package (no dot). */
        const val APP_PROVIDER = "app"
        private const val PREFS = "tile_layout"
        private const val KEY_LAYOUT = "layout"
        private const val DEFAULT_COLOR = 0xFF0078D7.toInt()

        fun isBlacklisted(pkg: String): Boolean {
            return pkg in setOf(
                "com.adobe.reader",
                "com.android.inputmethod.latin",
                "com.google.android.inputmethod.latin",
                "com.android.factorymode"
            )
        }

        /** Clears the saved layout; built-in defaults are re-placed on next reload. */
        fun resetLayout(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAYOUT)
                .apply()
        }
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val pm = context.packageManager

    val descriptors = LinkedHashMap<String, TileDescriptor>()
    val placed = mutableListOf<PlacedTile>()
    val states = mutableMapOf<String, TileState>()
    var onChanged: (() -> Unit)? = null

    /** Grid rows. Must match TileGridView.rowCount; set before first reload. */
    var rowCount: Int = 3

    /** Extension packages (excluding built-in and app tiles) that can receive state requests. */
    val providerPackages: Set<String>
        get() = descriptors.values
            .map { it.providerPackage }
            .filter { it != APP_PROVIDER && it != context.packageName }
            .toSet()

    fun reload() {
        descriptors.clear()
        loadBuiltIn()
        loadExtensions()
        loadApps()
        restoreLayout()
        onChanged?.invoke()
    }

    private fun loadBuiltIn() {
        val parser = context.resources.getXml(R.xml.builtin_tiles)
        try {
            TileXmlParser.parse(parser, context.packageName, pm, DEFAULT_COLOR)
                .forEach { descriptors[it.key] = it }
        } finally {
            parser.close()
        }
    }

    @Suppress("DEPRECATION")
    private fun loadExtensions() {
        val intent = Intent(TileContract.ACTION_TILE_PROVIDER)
        val receivers = try {
            pm.queryBroadcastReceivers(intent, PackageManager.GET_META_DATA)
        } catch (e: Exception) {
            emptyList()
        }
        for (ri in receivers) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName
            if (pkg == context.packageName) continue
            try {
                val info = pm.getReceiverInfo(
                    ComponentName(pkg, ai.name),
                    PackageManager.GET_META_DATA
                )
                val parser = info.loadXmlMetaData(pm, TileContract.META_TILES) ?: continue
                try {
                    TileXmlParser.parse(parser, pkg, pm, DEFAULT_COLOR)
                        .forEach { descriptors[it.key] = it }
                } finally {
                    parser.close()
                }
            } catch (e: Exception) {
                // Broken or uninstalled provider: skip it.
            }
        }
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = try {
            pm.queryIntentActivities(intent, 0)
        } catch (e: Exception) {
            emptyList()
        }
        for (ri in apps) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == context.packageName) continue
            if (isBlacklisted(ai.packageName)) continue
            val component = ComponentName(ai.packageName, ai.name)
            val descriptor = TileDescriptor(
                providerPackage = APP_PROVIDER,
                id = component.flattenToString(),
                label = ri.loadLabel(pm).toString(),
                color = DEFAULT_COLOR,
                icon = try { ri.loadIcon(pm) } catch (e: Exception) { null },
                defaultWidth = 1,
                defaultHeight = 1,
                intent = TileIntent(packageName = ai.packageName, className = ai.name)
            )
            descriptors[descriptor.key] = descriptor
        }
    }

    private fun restoreLayout() {
        placed.clear()
        val json = prefs.getString(KEY_LAYOUT, null)
        if (json == null) {
            // First run: place all built-in tiles at their default sizes,
            // first-fit from the top-left.
            descriptors.values
                .filter { it.providerPackage == context.packageName }
                .forEach { addTileInternal(it.key, it.defaultWidth, it.defaultHeight) }
            persist()
            return
        }
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val key = obj.getString("key")
                if (descriptors.containsKey(key)) {
                    placed.add(
                        PlacedTile(
                            key,
                            obj.optInt("w", 1).coerceIn(1, 4),
                            obj.optInt("h", 1).coerceIn(1, rowCount),
                            obj.optInt("col", -1),
                            obj.optInt("row", -1)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Corrupted layout: start with an empty canvas.
        }

        // Migrate layouts saved before explicit positions existed:
        // assign first-fit positions in list order.
        if (placed.any { it.col < 0 || it.row < 0 }) {
            val positioned = placed.filter { it.col >= 0 && it.row >= 0 }
            val unpositioned = placed.filter { it.col < 0 || it.row < 0 }
            placed.clear()
            placed.addAll(positioned)
            for (tile in unpositioned) {
                val pos = findFirstFree(tile.width, tile.height)
                tile.col = pos.first
                tile.row = pos.second
                placed.add(tile)
            }
            persist()
        }

        // Drop fully empty columns left behind by removed or resized tiles.
        if (compactEmptyColumns()) persist()
    }

    private fun addTileInternal(key: String, w: Int, h: Int) {
        val hFit = h.coerceIn(1, rowCount)
        val pos = findFirstFree(w, hFit)
        placed.add(PlacedTile(key, w, hFit, pos.first, pos.second))
    }

    fun persist() {
        val arr = JSONArray()
        placed.forEach {
            arr.put(
                JSONObject()
                    .put("key", it.key)
                    .put("w", it.width)
                    .put("h", it.height)
                    .put("col", it.col)
                    .put("row", it.row)
            )
        }
        prefs.edit().putString(KEY_LAYOUT, arr.toString()).apply()
    }

    fun addTile(descriptor: TileDescriptor) {
        if (placed.any { it.key == descriptor.key }) return
        addTileInternal(descriptor.key, descriptor.defaultWidth, descriptor.defaultHeight)
        persist()
        onChanged?.invoke()
    }

    /**
     * Key of the built-in/extension tile whose intent explicitly targets
     * [component], if any. Apps with such an associated tile are pinned as
     * that tile instead of a generic app tile, and the tile is hidden from
     * the gallery.
     */
    fun tileKeyForComponent(component: ComponentName): String? =
        descriptors.values.firstOrNull {
            it.providerPackage != APP_PROVIDER && it.intent?.targetComponent() == component
        }?.key

    fun removeTile(key: String) {
        placed.removeAll { it.key == key }
        compactEmptyColumns()
        persist()
        onChanged?.invoke()
    }

    /**
     * Cycles a tile through 1x1 -> 2x1 -> 1x2 -> 2x2, skipping sizes that would
     * overlap neighbours or overflow the grid. Returns false when no size fits.
     */
    fun cycleSize(key: String): Boolean {
        val tile = placed.find { it.key == key } ?: return false
        val sizes = listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2)
        val start = sizes.indexOf(tile.width to tile.height)
        // Try the other sizes only; wrapping back to the current size would
        // always "succeed" and hide the blocked case from the caller.
        val candidates = if (start >= 0) {
            (1 until sizes.size).map { sizes[(start + it) % sizes.size] }
        } else {
            sizes
        }
        for ((w, h) in candidates) {
            if (canPlace(tile.col, tile.row, w, h, excludeKey = key)) {
                tile.width = w
                tile.height = h
                compactEmptyColumns()
                persist()
                onChanged?.invoke()
                return true
            }
        }
        return false
    }

    /** Resolves a desired cell to the closest cell where a w×h tile actually fits. */
    fun resolvePosition(key: String, col: Int, row: Int, w: Int, h: Int): Pair<Int, Int> {
        val hFit = h.coerceIn(1, rowCount)
        val c = col.coerceAtLeast(0)
        val r = row.coerceIn(0, (rowCount - hFit).coerceAtLeast(0))
        if (canPlace(c, r, w, hFit, excludeKey = key)) return c to r
        return findNearestFree(w, hFit, c, r, excludeKey = key)
    }

    /** Moves a tile to a cell, snapping to the closest free cell when occupied. */
    fun moveTileTo(key: String, col: Int, row: Int) {
        val tile = placed.find { it.key == key } ?: return
        val pos = resolvePosition(key, col, row, tile.width, tile.height)
        if (tile.col == pos.first && tile.row == pos.second) return
        tile.col = pos.first
        tile.row = pos.second
        compactEmptyColumns()
        persist()
        onChanged?.invoke()
    }

    /**
     * Re-fits every tile after the grid row count changed. Tiles keep their
     * cell when they still fit; the rest move to the first free cell.
     */
    fun reflow() {
        val accepted = mutableListOf<PlacedTile>()
        for (tile in placed) {
            val hFit = tile.height.coerceIn(1, rowCount)
            tile.height = hFit
            var col = tile.col.coerceAtLeast(0)
            var row = tile.row.coerceIn(0, (rowCount - hFit).coerceAtLeast(0))
            if (accepted.any { overlaps(col, row, tile.width, hFit, it) }) {
                val pos = firstFreeAmong(tile.width, hFit, accepted)
                col = pos.first
                row = pos.second
            }
            tile.col = col
            tile.row = row
            accepted.add(tile)
        }
        compactEmptyColumns()
        persist()
        onChanged?.invoke()
    }

    /**
     * Collapses fully empty columns: every tile to the right of an empty
     * column shifts left by the number of empty columns before it. Holes
     * inside a column (single free cells) are left alone, so manual
     * gap-filling keeps working. Returns true when a tile moved.
     */
    fun compactEmptyColumns(): Boolean {
        val maxCol = placed.maxOfOrNull { it.col + it.width } ?: return false
        val occupied = BooleanArray(maxCol)
        for (tile in placed) {
            for (c in tile.col until tile.col + tile.width) {
                if (c in 0 until maxCol) occupied[c] = true
            }
        }
        val shift = IntArray(maxCol + 1)
        for (c in 0 until maxCol) {
            shift[c + 1] = shift[c] + if (occupied[c]) 0 else 1
        }
        var changed = false
        for (tile in placed) {
            val newCol = tile.col.coerceIn(0, maxCol) - shift[tile.col.coerceIn(0, maxCol)]
            if (newCol != tile.col) {
                tile.col = newCol
                changed = true
            }
        }
        return changed
    }

    private fun firstFreeAmong(w: Int, h: Int, others: List<PlacedTile>): Pair<Int, Int> {
        val hFit = h.coerceIn(1, rowCount)
        var col = 0
        while (true) {
            for (row in 0..rowCount - hFit) {
                if (others.none { overlaps(col, row, w, hFit, it) }) return col to row
            }
            col++
        }
    }

    fun setState(key: String, state: TileState) {
        states[key] = state
        onChanged?.invoke()
    }

    // --- grid geometry ---

    fun canPlace(col: Int, row: Int, w: Int, h: Int, excludeKey: String? = null): Boolean {
        if (col < 0 || row < 0 || row + h > rowCount) return false
        return placed.none { other ->
            other.key != excludeKey && overlaps(col, row, w, h, other)
        }
    }

    private fun overlaps(col: Int, row: Int, w: Int, h: Int, other: PlacedTile): Boolean =
        col < other.col + other.width &&
            other.col < col + w &&
            row < other.row + other.height &&
            other.row < row + h

    /** First free cell in column-major order (top-to-bottom, then next column). */
    fun findFirstFree(w: Int, h: Int, excludeKey: String? = null): Pair<Int, Int> {
        val hFit = h.coerceIn(1, rowCount)
        var col = 0
        while (true) {
            for (row in 0..rowCount - hFit) {
                if (canPlace(col, row, w, hFit, excludeKey)) return col to row
            }
            col++
        }
    }

    /** Free cell closest to (fromCol, fromRow) that fits a w×h tile. */
    fun findNearestFree(
        w: Int,
        h: Int,
        fromCol: Int,
        fromRow: Int,
        excludeKey: String? = null
    ): Pair<Int, Int> {
        val hFit = h.coerceIn(1, rowCount)
        val maxCol = (placed.maxOfOrNull { it.col + it.width } ?: 0) + w + 1
        var best: Pair<Int, Int>? = null
        var bestDist = Int.MAX_VALUE
        for (c in 0..maxCol) {
            for (r in 0..rowCount - hFit) {
                if (canPlace(c, r, w, hFit, excludeKey)) {
                    val d = (c - fromCol) * (c - fromCol) + (r - fromRow) * (r - fromRow)
                    if (d < bestDist) {
                        bestDist = d
                        best = c to r
                    }
                }
            }
        }
        return best ?: (fromCol.coerceAtLeast(0) to fromRow)
    }
}
