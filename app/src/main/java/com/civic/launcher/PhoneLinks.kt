package com.civic.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import java.util.Locale

/** Projection and A2DP stay with the factory receiver. Offer public launcher entries only. */
object PhoneLinks {
    private enum class Source(val title: String, val hint: String) {
        AUTO("Android Auto", "Connect the phone by USB data cable. Select Android Auto on Honda Home."),
        AUDIO("Bluetooth Audio", "Pair through HandsFreeLink. On Honda Audio, select Source → Bluetooth Audio.")
    }

    fun show(a: Activity) {
        AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Phone & audio")
            .setItems(arrayOf("Companion • select phone", "Native data & phone", "Android Auto", "Bluetooth Audio", "Pair a phone", "Dialer",
                "Choose factory shortcuts")) { _, index ->
                when (index - 2) {
                    -2 -> CompanionLink.choose(a)
                    -1 -> NativeData.show(a)
                    0 -> open(a, Source.AUTO)
                    1 -> open(a, Source.AUDIO)
                    2 -> AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK)
                        .setTitle("HandsFreeLink")
                        .setMessage("While parked, disconnect USB. On Honda Home choose Settings → Phone → Bluetooth Device List → Add Bluetooth Device. Confirm the pairing code on both screens.")
                        .setPositiveButton("Bluetooth settings") { _, _ ->
                            launch(a, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Use Honda Home → Settings → Phone")
                        }.setNegativeButton("Close", null).show()
                    3 -> launch(a, Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), "Use Honda Phone")
                    else -> AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK)
                        .setTitle("Choose shortcut")
                        .setItems(Source.values().map { it.title }.toTypedArray()) { _, i ->
                            choose(a, Source.values()[i])
                        }.show()
                }
            }.show()
    }

    private fun entries(a: Activity) = a.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
    ).filter { it.activityInfo.exported && it.activityInfo.packageName != a.packageName }
        .map { it.loadLabel(a.packageManager).toString() to
            ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
        .distinctBy { it.second }.sortedBy { it.first.lowercase(Locale.US) }

    private fun choose(a: Activity, source: Source) {
        val options = entries(a)
        val labels = listOf("Automatic") + options.map { it.first + "  ·  " + it.second.packageName }
        AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK)
            .setTitle(source.title)
            .setItems(labels.toTypedArray()) { _, i ->
                a.getSharedPreferences("phone_links", 0).edit()
                    .putString(source.name, options.getOrNull(i - 1)?.second?.flattenToString()).apply()
            }.show()
    }

    private fun open(a: Activity, source: Source) {
        val saved = a.getSharedPreferences("phone_links", 0).getString(source.name, null)
        val options = entries(a)
        val target = if (saved != null) options.firstOrNull { it.second.flattenToString() == saved }
        else options.singleOrNull { it.first.equals(source.title, true) &&
            (a.packageManager.getApplicationInfo(it.second.packageName, 0).flags and
                android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 }
        if (target == null) {
            AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK).setTitle(source.title)
                .setMessage(source.hint + "\n\nIf Honda exposes an app for this source, choose it below.")
                .setPositiveButton("Choose shortcut") { _, _ -> choose(a, source) }
                .setNegativeButton("Close", null).show()
        } else launch(a, Intent.makeMainActivity(target.second), source.hint)
    }

    private fun launch(a: Activity, intent: Intent, hint: String) {
        runCatching { a.startActivity(intent) }.onFailure {
            Toast.makeText(a, hint, Toast.LENGTH_LONG).show()
        }
    }
}
