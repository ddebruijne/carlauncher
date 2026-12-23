package com.donk.carlauncher.mediatile

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle

/**
 * Tap target of the media tile: opens whatever app is playing right now —
 * the session's own activity when it provides one, otherwise the package's
 * launcher activity, otherwise the last known player, otherwise this app's
 * own UI (which explains how to grant notification access).
 */
class OpenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openCurrentPlayer()
        finish()
    }

    private fun openCurrentPlayer() {
        val sm = getSystemService(MediaSessionManager::class.java)
        val sessions = try {
            sm.getActiveSessions(ComponentName(this, MediaTileListenerService::class.java))
        } catch (e: SecurityException) {
            null
        }
        val target = sessions?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: sessions?.firstOrNull()

        if (target != null) {
            try {
                target.sessionActivity?.send()
                return
            } catch (e: Exception) {
                // Fall through to the package launch intent.
            }
            packageManager.getLaunchIntentForPackage(target.packageName)?.let {
                startActivity(it)
                return
            }
        }

        val lastPackage = getSharedPreferences(MediaTileState.PREFS, MODE_PRIVATE)
            .getString(MediaTileState.KEY_PACKAGE, null)
        val fallback = lastPackage?.let { packageManager.getLaunchIntentForPackage(it) }
        startActivity(fallback ?: Intent(this, MainActivity::class.java))
    }
}
