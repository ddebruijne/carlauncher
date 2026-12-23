package com.donk.carlauncher.mediatile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Tile provider entry point. The launcher discovers this receiver via the
 * TILE_PROVIDER action and broadcasts REQUEST_TILE_STATE when it wants fresh
 * state. The push happens here directly — a receiver cannot start services
 * while the app is in the background (see EXTENSIONS.md for the contract).
 */
class MediaTileReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REQUEST_TILE_STATE = "com.donk.carlauncher.action.REQUEST_TILE_STATE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REQUEST_TILE_STATE) {
            MediaTileState.pushCurrentState(context)
        }
    }
}
