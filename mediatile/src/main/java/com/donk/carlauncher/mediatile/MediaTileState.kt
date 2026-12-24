package com.donk.carlauncher.mediatile

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Shared one-shot "push the current track" logic, used by the provider
 * receiver (which cannot start services while the app is in the background)
 * and by the listener service. State text is "Artist — Title", shown as a
 * subtitle above the title naming the player app; the background is the album
 * art, scaled to <= 512px and JPEG-compressed for the broadcast.
 *
 * Every visible track is remembered as a snapshot (player package, app
 * label, text, art). When nothing is playing the last snapshot is pushed
 * instead of a blank state, so the card keeps showing the last track and
 * tapping it opens that player.
 */
object MediaTileState {

    // Tile contract strings, see EXTENSIONS.md.
    const val ACTION_TILE_STATE = "com.donk.carlauncher.action.TILE_STATE"
    const val EXTRA_PROVIDER = "com.donk.carlauncher.extra.PROVIDER"
    const val EXTRA_TILE_ID = "com.donk.carlauncher.extra.TILE_ID"
    const val EXTRA_STATE_TEXT = "com.donk.carlauncher.extra.STATE_TEXT"
    const val EXTRA_STATE_ART = "com.donk.carlauncher.extra.STATE_ART"
    const val EXTRA_STATE_TITLE = "com.donk.carlauncher.extra.STATE_TITLE"
    const val EXTRA_ENABLED = "com.donk.carlauncher.extra.ENABLED"

    const val TILE_ID = "media"
    const val TILE_ID_PLAY_PAUSE = "play_pause"
    const val PREFS = "media_tile"
    const val KEY_PACKAGE = "last_package"
    const val KEY_TITLE = "last_title"
    const val KEY_TEXT = "last_text"

    private const val MAX_ART_DIMENSION = 512
    private const val ART_FILE = "last_art.jpg"

    /**
     * The active session's controller, preferring a playing one. Null when
     * there is no session or notification access is not granted.
     */
    fun currentController(context: Context): MediaController? {
        val sm = context.getSystemService(MediaSessionManager::class.java)
        val sessions = try {
            sm.getActiveSessions(ComponentName(context, MediaTileListenerService::class.java))
        } catch (e: SecurityException) {
            null
        }
        return sessions?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: sessions?.firstOrNull()
    }

    fun pushCurrentState(context: Context) {
        val c = currentController(context)
        val metadata = c?.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
        val text = listOfNotNull(artist, title).joinToString(" — ").ifEmpty { null }
        val art = metadata?.let { loadArt(context, it) }
        val appLabel = c?.let { appLabel(context, it.packageName) }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pkg = c?.packageName
        val live = pkg != null && text != null
        if (pkg != null && text != null) {
            // Remember the whole snapshot so the card can keep showing this
            // track (and open its player) when nothing is playing.
            prefs.edit()
                .putString(KEY_PACKAGE, pkg)
                .putString(KEY_TITLE, appLabel)
                .putString(KEY_TEXT, text)
                .apply()
            if (art != null) saveArt(context, art) else clearArt(context)
        }

        context.sendBroadcast(
            Intent(ACTION_TILE_STATE)
                .putExtra(EXTRA_PROVIDER, context.packageName)
                .putExtra(EXTRA_TILE_ID, TILE_ID)
                .putExtra(EXTRA_STATE_TITLE, if (live) appLabel else prefs.getString(KEY_TITLE, null))
                .putExtra(EXTRA_STATE_TEXT, if (live) text else prefs.getString(KEY_TEXT, null))
                .putExtra(EXTRA_STATE_ART, if (live) art else loadSavedArt(context))
                .putExtra(EXTRA_ENABLED, c != null)
        )

        // The play/pause tile mirrors the live playback state.
        val playbackText = when (c?.playbackState?.state) {
            PlaybackState.STATE_PLAYING -> "Playing"
            PlaybackState.STATE_PAUSED -> "Paused"
            else -> null
        }
        context.sendBroadcast(
            Intent(ACTION_TILE_STATE)
                .putExtra(EXTRA_PROVIDER, context.packageName)
                .putExtra(EXTRA_TILE_ID, TILE_ID_PLAY_PAUSE)
                .putExtra(EXTRA_STATE_TEXT, playbackText)
                .putExtra(EXTRA_ENABLED, c != null)
        )
    }

    /** Label of the player app, e.g. "Spotify"; null when uninstalled. */
    private fun appLabel(context: Context, packageName: String): String? {
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (e: Exception) {
            null
        }
    }

    /** Last snapshot's album art (already scaled and JPEG-compressed). */
    private fun loadSavedArt(context: Context): ByteArray? {
        return try {
            val f = File(context.filesDir, ART_FILE)
            if (f.exists()) f.readBytes() else null
        } catch (e: Exception) {
            null
        }
    }

    private fun saveArt(context: Context, bytes: ByteArray) {
        try {
            File(context.filesDir, ART_FILE).writeBytes(bytes)
        } catch (e: Exception) {
            // Storage full or unavailable; the tile just goes without art.
        }
    }

    private fun clearArt(context: Context) {
        File(context.filesDir, ART_FILE).delete()
    }

    /** Album art as JPEG bytes, or null when the session provides none. */
    private fun loadArt(context: Context, metadata: MediaMetadata): ByteArray? {
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: loadArtUri(context, metadata)
            ?: return null
        val out = ByteArrayOutputStream()
        scaleDown(bitmap).compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    private fun loadArtUri(context: Context, metadata: MediaMetadata): Bitmap? {
        val uri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val max = maxOf(bitmap.width, bitmap.height)
        if (max <= MAX_ART_DIMENSION) return bitmap
        val scale = MAX_ART_DIMENSION / max.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt(),
            (bitmap.height * scale).toInt(),
            true
        )
    }
}
