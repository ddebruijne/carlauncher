package com.donk.carlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.donk.carlauncher.tiles.PlacedTile
import com.donk.carlauncher.tiles.TileDescriptor
import com.donk.carlauncher.tiles.TileRepository
import com.donk.carlauncher.ui.TileView

/**
 * Gallery of provider tiles (built-in + extensions). Each preview shows the
 * tile at its default size; tapping adds it to the home canvas, tapping an
 * added tile removes it again.
 */
class TileGalleryActivity : AppCompatActivity() {

    private lateinit var repository: TileRepository
    private lateinit var row: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tile_gallery)
        row = findViewById(R.id.gallery_row)

        repository = TileRepository(this)
        repository.onChanged = { showTiles() }
        repository.reload()
    }

    private fun showTiles() {
        row.removeAllViews()
        val placedKeys = repository.placed.map { it.key }.toSet()
        // Tiles that explicitly target an installed app's launch component are
        // added by pinning that app (long-press in all apps), so offering them
        // here too would be redundant.
        val launchable = launchableComponents()
        val tiles = repository.descriptors.values
            .filter { it.providerPackage != TileRepository.APP_PROVIDER }
            .filter { it.intent?.targetComponent()?.let { c -> c !in launchable } ?: true }
        for (descriptor in tiles) {
            row.addView(makeItem(descriptor, descriptor.key in placedKeys))
        }
    }

    @Suppress("DEPRECATION")
    private fun launchableComponents(): Set<ComponentName> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            packageManager.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo }
                .map { ComponentName(it.packageName, it.name) }
                .toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun makeItem(descriptor: TileDescriptor, placed: Boolean): View {
        val unit = dp(120)
        val gap = dp(8)
        val w = descriptor.defaultWidth.coerceIn(1, 3)
        val h = descriptor.defaultHeight.coerceIn(1, 2)

        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val preview = TileView(this)
        preview.bind(descriptor, PlacedTile(descriptor.key, w, h), null, false)
        item.addView(
            preview,
            LinearLayout.LayoutParams(w * unit + (w - 1) * gap, h * unit + (h - 1) * gap)
        )

        val status = TextView(this).apply {
            text = getString(
                if (placed) R.string.gallery_status_added else R.string.gallery_status_available
            )
            setTextColor(if (placed) 0xFFE94560.toInt() else 0xFF888888.toInt())
            textSize = 15f
            typeface = ResourcesCompat.getFont(this@TileGalleryActivity, R.font.ubuntu_regular)
            gravity = Gravity.CENTER
        }
        item.addView(
            status,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        item.setOnClickListener {
            if (placed) {
                repository.removeTile(descriptor.key)
            } else {
                repository.addTile(descriptor)
            }
        }
        item.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(24) }
        return item
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
