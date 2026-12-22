package com.donk.carlauncher.clocktile

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import java.util.Date

/**
 * Keeps the clock tile's state text current. Responds to the launcher's
 * REQUEST_TILE_STATE broadcast and to its own minute alarm, so the tile
 * stays live even when this process is not running. The action/extra
 * strings are part of the public tile contract, see EXTENSIONS.md.
 */
class ClockTileReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REQUEST_TILE_STATE = "com.donk.carlauncher.action.REQUEST_TILE_STATE"
        const val ACTION_TILE_STATE = "com.donk.carlauncher.action.TILE_STATE"
        const val ACTION_REFRESH = "com.donk.carlauncher.clocktile.action.REFRESH"
        const val EXTRA_PROVIDER = "com.donk.carlauncher.extra.PROVIDER"
        const val EXTRA_TILE_ID = "com.donk.carlauncher.extra.TILE_ID"
        const val EXTRA_STATE_TEXT = "com.donk.carlauncher.extra.STATE_TEXT"
        private const val TILE_ID = "clock"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REQUEST_TILE_STATE, ACTION_REFRESH -> {
                pushState(context)
                scheduleNextMinute(context)
            }
            Intent.ACTION_BOOT_COMPLETED -> scheduleNextMinute(context)
        }
    }

    private fun pushState(context: Context) {
        // Always 24-hour, independent of the device's time-format setting.
        val time = DateFormat.format("HH:mm", Date()).toString()
        context.sendBroadcast(
            Intent(ACTION_TILE_STATE)
                .putExtra(EXTRA_PROVIDER, context.packageName)
                .putExtra(EXTRA_TILE_ID, TILE_ID)
                .putExtra(EXTRA_STATE_TEXT, time)
        )
    }

    /**
     * Alarm at the next minute boundary; each firing reschedules the
     * following one. Falls back to an inexact alarm if exact alarms are
     * not permitted on the device.
     */
    private fun scheduleNextMinute(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = (System.currentTimeMillis() / 60_000L + 1) * 60_000L
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_REFRESH).setClass(context, ClockTileReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }
}
