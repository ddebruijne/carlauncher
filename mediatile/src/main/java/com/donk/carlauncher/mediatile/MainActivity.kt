package com.donk.carlauncher.mediatile

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Setup UI for the media tile: shows whether notification access is granted
 * (required to see media sessions), opens the system settings page for it,
 * and can start a demo media session so the tile can be tested without a
 * real music app. Add the tile itself from the launcher's tile gallery.
 *
 * The demo session can also be driven externally:
 *   am start -n com.donk.carlauncher.mediatile/.MainActivity --es demo start|stop
 */
class MainActivity : Activity() {

    companion object {
        private var demoSession: MediaSession? = null
    }

    private lateinit var statusView: TextView
    private lateinit var demoButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 48, 48, 48)
        }
        statusView = TextView(this).apply { textSize = 18f }
        layout.addView(statusView)

        layout.addView(Button(this).apply {
            text = "Grant notification access"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })

        demoButton = Button(this).apply {
            setOnClickListener { toggleDemoSession() }
        }
        layout.addView(demoButton)

        layout.addView(TextView(this).apply {
            text = "Add the tile from the launcher's tile gallery (swipe up on the home screen)."
            textSize = 14f
            setPadding(0, 24, 0, 0)
        })

        setContentView(layout)

        handleDemoExtra(intent)
        refreshTile()
        updateUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDemoExtra(intent)
        refreshTile()
        updateUi()
    }

    private fun handleDemoExtra(intent: Intent?) {
        when (intent?.getStringExtra("demo")) {
            "start" -> startDemoSession()
            "stop" -> stopDemoSession()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    /** Foreground apps may start services; ask the listener to re-push. */
    private fun refreshTile() {
        startService(
            Intent(this, MediaTileListenerService::class.java)
                .setAction(MediaTileListenerService.ACTION_REFRESH)
        )
    }

    private fun hasNotificationAccess(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        return enabled.split(":").any { it.startsWith(packageName) }
    }

    private fun updateUi() {
        statusView.text = if (hasNotificationAccess()) {
            "Notification access: granted"
        } else {
            "Notification access: NOT granted — the tile cannot see media sessions"
        }
        demoButton.text = if (demoSession != null) "Stop demo session" else "Start demo session"
    }

    private fun toggleDemoSession() {
        if (demoSession != null) stopDemoSession() else startDemoSession()
        refreshTile()
        updateUi()
    }

    @Suppress("DEPRECATION")
    private fun startDemoSession() {
        if (demoSession != null) return
        demoSession = MediaSession(this, "mediatile-demo").apply {
            setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "Demo Track")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "Stinger")
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, demoArt())
                    .build()
            )
            setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                    .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                    .build()
            )
            isActive = true
        }
    }

    private fun stopDemoSession() {
        demoSession?.release()
        demoSession = null
    }

    /** Generated cover art so the demo needs no external assets. */
    private fun demoArt(): Bitmap {
        val size = 512
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                0xFFE64A19.toInt(), 0xFF6A1B9A.toInt(), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        paint.color = 0x33FFFFFF
        canvas.drawCircle(size / 2f, size / 2f, size * 0.32f, paint)
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.02f
        canvas.drawCircle(size / 2f, size / 2f, size * 0.32f, paint)
        canvas.drawCircle(size / 2f, size / 2f, size * 0.08f, paint)
        return bitmap
    }
}
