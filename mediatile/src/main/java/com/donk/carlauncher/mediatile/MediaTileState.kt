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

/**
 * Shared one-shot "push the current track" logic, used by the provider
 * receiver (which cannot start services while the app is in the background)
 * and by the listener service. State text is "Artist — Title"; the background
 * is the album art, scaled to <= 512px and JPEG-compressed for the broadcast.
 */
object MediaTileState {

    // Tile contract strings, see EXTENSIONS.md.
    const val ACTION_TILE_STATE = "com.donk.carlauncher.action.TILE_STATE"
    const val EXTRA_PROVIDER = "com.donk.carlauncher.extra.PROVIDER"
    const val EXTRA_TILE_ID = "com.donk.carlauncher.extra.TILE_ID"
    const val EXTRA_STATE_TEXT = "com.donk.carlauncher.extra.STATE_TEXT"
    const val EXTRA_STATE_ART = "com.donk.carlauncher.extra.STATE_ART"
    const val EXTRA_ENABLED = "com.donk.carlauncher.extra.ENABLED"

    const val TILE_ID = "media"
    const val PREFS = "media_tile"
    const val KEY_PACKAGE = "last_package"

    private const val MAX_ART_DIMENSION = 512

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

        if (c != null) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PACKAGE, c.packageName)
                .apply()
        }

        context.sendBroadcast(
            Intent(ACTION_TILE_STATE)
                .putExtra(EXTRA_PROVIDER, context.packageName)
                .putExtra(EXTRA_TILE_ID, TILE_ID)
                .putExtra(EXTRA_STATE_TEXT, text)
                .putExtra(EXTRA_STATE_ART, art)
                .putExtra(EXTRA_ENABLED, c != null)
        )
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
