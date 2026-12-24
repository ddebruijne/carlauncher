package com.donk.carlauncher.mediatile

import android.app.Activity
import android.media.session.PlaybackState
import android.os.Bundle

/**
 * Tap target of the media control tiles (play/pause and next track):
 * dispatches the command to the current session's transport controls,
 * then finishes. Translucent and noHistory, like OpenActivity.
 */
class MediaControlActivity : Activity() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.donk.carlauncher.mediatile.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.donk.carlauncher.mediatile.action.NEXT"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = MediaTileState.currentController(this)
        if (controller != null) {
            try {
                when (intent.action) {
                    ACTION_PLAY_PAUSE -> {
                        val controls = controller.transportControls
                        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                            controls.pause()
                        } else {
                            controls.play()
                        }
                    }
                    ACTION_NEXT -> controller.transportControls.skipToNext()
                }
            } catch (e: Exception) {
                // Session died between lookup and dispatch; nothing to do.
            }
        }
        finish()
    }
}
