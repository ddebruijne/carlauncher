package com.donk.carlauncher.tileapi

import android.graphics.Bitmap

/**
 * State the launcher forwards to a hosted tile content view on every bind.
 * [label] and [color] come from the tile's XML definition; the rest is the
 * provider's latest pushed state. [art] is the decoded album-art bitmap.
 */
data class TileContentState(
    val text: String?,
    val title: String?,
    val label: String,
    val color: Int,
    val enabled: Boolean,
    val art: Bitmap?
)

/**
 * Implemented by a tile's content view, declared with the `view` attribute in
 * the provider's tiles.xml. The launcher loads the class from the provider's
 * APK with a parent-first class loader — so this interface resolves to one
 * shared copy on both sides — hosts the view inside the tile, and calls
 * [onTileState] on every bind.
 *
 * The view runs in the launcher process: it must not block, and a crash here
 * takes the launcher down with it. Keep it defensive.
 */
interface TileContentView {
    fun onTileState(state: TileContentState)
}
