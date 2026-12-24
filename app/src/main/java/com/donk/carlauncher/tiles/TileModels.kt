package com.donk.carlauncher.tiles

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.Drawable

data class TileIntent(
    val action: String? = null,
    val packageName: String? = null,
    val className: String? = null
) {
    /**
     * The explicit component this intent targets, expanding relative class
     * names (".MainActivity") against the package. Null when the intent is
     * not component-explicit (action-only or package-only).
     */
    fun targetComponent(): ComponentName? {
        val pkg = packageName ?: return null
        val cls = className ?: return null
        return ComponentName(pkg, if (cls.startsWith(".")) pkg + cls else cls)
    }
}

/**
 * A tile definition as provided by a built-in or extension provider.
 * [providerPackage] is the extension's package, the launcher's own package for
 * built-in tiles, or [TileRepository.APP_PROVIDER] for pinned app tiles.
 * [largeState] renders the provider's state text as the tile's main content
 * (large and centered, without icon or label) instead of a small line above
 * the label — meant for value-first tiles such as a clock.
 */
data class TileDescriptor(
    val providerPackage: String,
    val id: String,
    val label: String,
    val color: Int,
    val icon: Drawable?,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val intent: TileIntent?,
    val largeState: Boolean = false,
    /** Optional content view class in the provider's APK, hosted by the launcher. */
    val viewClass: String? = null
) {
    val key: String get() = "$providerPackage/$id"
}

/**
 * A tile placed on the home canvas. [col]/[row] are its explicit position on
 * the unit-cell grid; [width]/[height] its span in cells. col/row are -1 when
 * read from a legacy layout that predates explicit positions (migrated on load).
 */
data class PlacedTile(
    val key: String,
    var width: Int,
    var height: Int,
    var col: Int = 0,
    var row: Int = 0
)

/**
 * Dynamic state pushed by a provider for one of its tiles. [art] is an
 * optional background image (e.g. album art); when present the tile draws it
 * center-cropped. [title] optionally replaces the XML label (e.g. the media
 * app's name); [text] renders as a subtitle above the title, like on every
 * other tile.
 */
data class TileState(
    val text: String? = null,
    val enabled: Boolean = true,
    val art: Bitmap? = null,
    val title: String? = null
)
