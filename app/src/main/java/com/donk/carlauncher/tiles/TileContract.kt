package com.donk.carlauncher.tiles

/**
 * Public contract between the launcher and tile-provider extensions.
 * Extension APKs declare these strings in their manifest / broadcasts.
 * See EXTENSIONS.md at the repo root for the full documentation.
 */
object TileContract {

    /** Manifest intent-filter action that marks a component as a tile provider. */
    const val ACTION_TILE_PROVIDER = "com.donk.carlauncher.action.TILE_PROVIDER"

    /** Broadcast sent by the launcher (explicit, per provider package) to ask for current tile state. */
    const val ACTION_REQUEST_TILE_STATE = "com.donk.carlauncher.action.REQUEST_TILE_STATE"

    /** Broadcast sent by extensions to push tile state updates to the launcher. */
    const val ACTION_TILE_STATE = "com.donk.carlauncher.action.TILE_STATE"

    /** Manifest meta-data name pointing at the provider's tiles XML resource. */
    const val META_TILES = "com.donk.carlauncher.tiles"

    const val EXTRA_PROVIDER = "com.donk.carlauncher.extra.PROVIDER"
    const val EXTRA_TILE_ID = "com.donk.carlauncher.extra.TILE_ID"
    const val EXTRA_STATE_TEXT = "com.donk.carlauncher.extra.STATE_TEXT"
    const val EXTRA_ENABLED = "com.donk.carlauncher.extra.ENABLED"

    /**
     * Optional tile title, replacing the XML label (e.g. the name of the
     * media app for a now-playing tile). STATE_TEXT renders as a subtitle
     * above it, like on every other tile.
     */
    const val EXTRA_STATE_TITLE = "com.donk.carlauncher.extra.STATE_TITLE"

    /**
     * Optional compressed image (JPEG/PNG bytes) used as the tile's background,
     * e.g. album art. Senders should scale it down (<= 512px) before sending.
     * When present, the launcher draws it center-cropped behind the content
     * and uses the state text as the tile label.
     */
    const val EXTRA_STATE_ART = "com.donk.carlauncher.extra.STATE_ART"
}
