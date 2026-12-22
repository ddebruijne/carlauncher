package com.donk.carlauncher.sampletiles

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Responds to the launcher's state requests with the current counter value.
 * The action/extra strings are part of the public tile contract,
 * see EXTENSIONS.md at the repo root.
 */
class SampleTileReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REQUEST_TILE_STATE = "com.donk.carlauncher.action.REQUEST_TILE_STATE"
        const val ACTION_TILE_STATE = "com.donk.carlauncher.action.TILE_STATE"
        const val EXTRA_PROVIDER = "com.donk.carlauncher.extra.PROVIDER"
        const val EXTRA_TILE_ID = "com.donk.carlauncher.extra.TILE_ID"
        const val EXTRA_STATE_TEXT = "com.donk.carlauncher.extra.STATE_TEXT"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REQUEST_TILE_STATE) return
        val count = context.getSharedPreferences("counter", Context.MODE_PRIVATE).getInt("count", 0)
        pushState(context, count)
    }

    private fun pushState(context: Context, count: Int) {
        context.sendBroadcast(
            Intent(ACTION_TILE_STATE)
                .putExtra(EXTRA_PROVIDER, context.packageName)
                .putExtra(EXTRA_TILE_ID, "counter")
                .putExtra(EXTRA_STATE_TEXT, "Count: $count")
        )
    }
}
