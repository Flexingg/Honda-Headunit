package com.civic.launcher

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable

/** Display styling only. Vehicle data and thresholds always come from the Civic. */
enum class DisplayMode(
    val title: String, val badge: String, val artwork: Int,
    val accent: Int, val panel: Int, val keyFill: Int, val primary: Int
) {
    CIVIC("Honda Civic", "///  HONDA CIVIC", R.drawable.civic_blue,
        0xFF69C6FF.toInt(), 0xEB091321.toInt(), 0xFF192E46.toInt(), 0xFF0956B9.toInt()),
    PORSCHE("Porsche 918 Spyder", "PORSCHE  918", R.drawable.spyder_blue,
        0xFFB5DBFF.toInt(), 0xF00D141F.toInt(), 0xFF243345.toInt(), 0xFF144E92.toInt()),
    RACE("Race • AMOLED", "///  CIVIC RACE", R.drawable.civic_race,
        0xFF00BCFF.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF004ACE.toInt());

    fun surface(color: Int, strokePx: Int) = GradientDrawable().apply {
        setColor(color)
        if (this@DisplayMode == RACE) setStroke(strokePx, 0xFF0066EA.toInt())
        if (this@DisplayMode == PORSCHE) cornerRadius = 7f * strokePx
    }
}

fun Activity.chooseDisplayMode(onChange: () -> Unit) {
    val modes = DisplayMode.values()
    val current = Prefs.displayMode(this)
    AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
        .setTitle("Home and Drive HUD style")
        .setSingleChoiceItems(modes.map { it.title }.toTypedArray(), current.ordinal) { dialog, index ->
            dialog.dismiss()
            if (modes[index] != current) {
                Prefs.setDisplayMode(this, modes[index])
                onChange()
            }
        }
        .setNegativeButton("Cancel", null)
        .show()
}
