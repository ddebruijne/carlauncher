package com.donk.carlauncher.sampletiles

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Demo activity for the sample tile: shows the counter and lets the user
 * increment it, pushing the new value straight to the launcher tile.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("counter", MODE_PRIVATE)
        val count = prefs.getInt("count", 0)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        val title = TextView(this).apply {
            text = "Sample Tiles extension"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val counter = TextView(this).apply {
            text = "Counter: $count"
            textSize = 48f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 24, 0, 24)
        }
        val button = Button(this).apply {
            text = "Increment and update tile"
            setOnClickListener {
                val newCount = prefs.getInt("count", 0) + 1
                prefs.edit().putInt("count", newCount).apply()
                counter.text = "Counter: $newCount"
                sendBroadcast(
                    Intent(SampleTileReceiver.ACTION_TILE_STATE)
                        .putExtra(SampleTileReceiver.EXTRA_PROVIDER, packageName)
                        .putExtra(SampleTileReceiver.EXTRA_TILE_ID, "counter")
                        .putExtra(SampleTileReceiver.EXTRA_STATE_TEXT, "Count: $newCount")
                )
            }
        }
        layout.addView(title)
        layout.addView(counter)
        layout.addView(button)
        setContentView(layout)
    }
}
