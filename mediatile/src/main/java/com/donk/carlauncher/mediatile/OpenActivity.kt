package com.donk.carlauncher.mediatile

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle

/**
 * Tap target of the media tile: opens whatever app is playing right now —
 * the session's own activity when it provides one, otherwise the package's
 * launcher activity. When nothing is playing it opens the last known player
 * (the app whose track the card is still showing), then any active session,
 * and finally this app's own UI (which explains how to grant notification
 * access).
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

        // Something is playing right now: open that app.
        val playing = sessions?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        }
        if (playing != null && openSession(playing)) return

        // Nothing playing: open the last known player, matching the track
        // the card still shows.
        val lastPackage = getSharedPreferences(MediaTileState.PREFS, MODE_PRIVATE)
            .getString(MediaTileState.KEY_PACKAGE, null)
        if (lastPackage != null) {
            packageManager.getLaunchIntentForPackage(lastPackage)?.let {
                startActivity(it)
                return
            }
        }

        // No history either: any active session, else the setup UI.
        val any = sessions?.firstOrNull()
        if (any != null && openSession(any)) return
        startActivity(Intent(this, MainActivity::class.java))
    }

    /** Opens the session's own activity, or the package's launcher activity. */
    private fun openSession(controller: MediaController): Boolean {
        try {
            controller.sessionActivity?.send()
            return true
        } catch (e: Exception) {
            // Fall through to the package launch intent.
        }
        val intent = packageManager.getLaunchIntentForPackage(controller.packageName) ?: return false
        startActivity(intent)
        return true
    }
}
