package com.donk.carlauncher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.donk.carlauncher.tiles.TileRepository

/** Launcher settings: grid row count and tile layout reset. */
class LauncherSettingsActivity : AppCompatActivity() {

    companion object {
        private const val PREFS = "launcher_settings"
        private const val KEY_GRID_ROWS = "grid_rows"
        const val DEFAULT_GRID_ROWS = 3

        fun gridRows(context: Context): Int =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_GRID_ROWS, DEFAULT_GRID_ROWS)
    }

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private lateinit var rowButtons: Map<Int, TextView>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_launcher_settings)

        rowButtons = mapOf(
            2 to findViewById(R.id.rows_2),
            3 to findViewById(R.id.rows_3),
            4 to findViewById(R.id.rows_4)
        )
        for ((rows, button) in rowButtons) {
            button.setOnClickListener {
                prefs.edit().putInt(KEY_GRID_ROWS, rows).apply()
                updateRowButtons()
            }
        }
        updateRowButtons()

        val resetButton = findViewById<TextView>(R.id.reset_layout)
        styleChip(resetButton, selected = false)
        resetButton.setOnClickListener {
            TileRepository.resetLayout(this)
            Toast.makeText(this, R.string.reset_layout_done, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateRowButtons() {
        val selected = gridRows(this)
        for ((rows, button) in rowButtons) {
            styleChip(button, selected = rows == selected)
        }
    }

    private fun styleChip(view: TextView, selected: Boolean) {
        view.background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(if (selected) 0xFFE94560.toInt() else 0xFF20203A.toInt())
            setStroke(dp(1), 0x33FFFFFF.toInt())
        }
        view.setTextColor(if (selected) Color.WHITE else 0xFFCCCCCC.toInt())
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
