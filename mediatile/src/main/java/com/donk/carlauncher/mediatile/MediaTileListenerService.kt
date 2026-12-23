package com.donk.carlauncher.mediatile

import android.content.ComponentName
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService

/**
 * Keeps the media tile live: the system binds this service once notification
 * access is granted, and it re-pushes the current track whenever the active
 * session changes or the track's metadata/playback state changes. All state
 * building lives in [MediaTileState].
 */
class MediaTileListenerService : NotificationListenerService() {

    companion object {
        const val ACTION_REFRESH = "com.donk.carlauncher.mediatile.action.REFRESH"
    }

    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener {
        refresh()
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = push()
        override fun onPlaybackStateChanged(state: PlaybackState?) = push()
    }

    override fun onListenerConnected() {
        sessionManager = getSystemService(MediaSessionManager::class.java)
        sessionManager?.addOnActiveSessionsChangedListener(
            sessionsChangedListener,
            ComponentName(this, javaClass)
        )
        refresh()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) refresh()
        return START_STICKY
    }

    override fun onDestroy() {
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        controller?.unregisterCallback(controllerCallback)
        controller = null
        super.onDestroy()
    }

    /** Re-target the metadata callback at the current session, then push. */
    private fun refresh() {
        val target = MediaTileState.currentController(this)
        if (controller?.packageName != target?.packageName) {
            controller?.unregisterCallback(controllerCallback)
            controller = target?.also { it.registerCallback(controllerCallback) }
        }
        push()
    }

    private fun push() = MediaTileState.pushCurrentState(this)
}
