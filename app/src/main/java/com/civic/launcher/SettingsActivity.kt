package com.civic.launcher

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class SettingsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        render()
    }

    private fun render() {
        fun item(label: String, value: String, onClick: () -> Unit): View =
            glass(row(text(label, 16f).weight(1f), text(value, 14f, 0.6f).wrap()), 14, onClick)
                .also { it.layoutParams = LinearLayout.LayoutParams(-1, dp(56)).apply { bottomMargin = dp(8) } }

        val brightnessSteps = floatArrayOf(0.10f, 0.25f, 0.40f, -1f)
        val curBright = Prefs.nightBrightness(this)
        val brightLabel = if (curBright < 0f) "System" else "${(curBright * 100).toInt()}%"
        val pinnedCount = Prefs.pinnedApps(this).size
        val hiddenCount = Prefs.hiddenApps(this).size
        val placesCount = Prefs.places(this).size
        val wallPath = Prefs.wallpaperPath(this)
        val wallLabel = if (wallPath == null) "Aurora theme" else File(wallPath).name

        val items = mutableListOf<View>(
            item("Vehicle Discovery", "Parked tests") {
                startActivity(Intent(this, com.civic.discovery.DiscoveryActivity::class.java))
            },
            item("Dashboard data", if (NativeData.enabled(this)) "Head unit + phone" else "OBD / simulator") {
                val native = !NativeData.enabled(this)
                getSharedPreferences("companion", 0).edit().putBoolean("native", native).apply()
                if (native) stopService(Intent(this, ObdService::class.java))
                else startService(Intent(this, ObdService::class.java))
                render()
            },
            item("Native data & phone", "Live readings") { NativeData.show(this) },
            item("Companion", CompanionLink.status) { CompanionLink.choose(this) },
            item("OBD report", "View live replies") { showObdReport() },
            item("Adapter access", if (Prefs.obdPaused(this)) "Paused for Torque" else "Civic launcher") {
                Prefs.setObdPaused(this, !Prefs.obdPaused(this))
                if (!NativeData.enabled(this)) ObdService.restart(this)
                render()
            },
            item("OBD adapter", Prefs.obdMac(this) ?: "auto (name contains OBD/ELM)") { pickObd() },
            item("OBD simulator", if (Prefs.obdSim(this)) "On (demo drive data)" else "Off") {
                val next = !Prefs.obdSim(this)
                Prefs.setObdSim(this, next)
                if (!NativeData.enabled(this)) ObdService.restart(this)
                Toast.makeText(this, if (next) "OBD simulator enabled" else "OBD simulator off", Toast.LENGTH_SHORT).show()
                render()
            },
            item("Units", if (Prefs.imperial(this)) "mph / °F / mpg" else "km/h / °C / L/100") {
                Prefs.setImperial(this, !Prefs.imperial(this)); render()
            },
            item("Display mode", Prefs.displayMode(this).title) {
                chooseDisplayMode { render() }
            },
            item("Theme", arrayOf("Aurora", "Sunset", "Forest")[Prefs.theme(this)]) {
                Prefs.setTheme(this, (Prefs.theme(this) + 1) % 3)
                Prefs.setWallpaperPath(this, null)
                Backdrop.invalidate(); render()
            },
            item("Wallpaper", wallLabel) { pickWallpaper() },
            item("Night mode", NightMode.label(Prefs.nightMode(this))) {
                Prefs.setNightMode(this, (Prefs.nightMode(this) + 1) % 3); render()
            },
            item("Night brightness", brightLabel) {
                val idx = brightnessSteps.indexOfFirst { Math.abs(it - curBright) < 0.02f }
                val next = brightnessSteps[(idx + 1) % brightnessSteps.size]
                Prefs.setNightBrightness(this, next); render()
            },
            item("Music app", appLabel(Prefs.musicApp(this))) {
                pickApp("Preferred music app") { Prefs.setMusicApp(this, it); render() }
            },
            item("Navigation app", appLabel(Prefs.navApp(this))) {
                pickApp("Preferred navigation app") { Prefs.setNavApp(this, it); render() }
            },
            item("Home address", Prefs.home(this).ifBlank { "not set" }) {
                ask("Home address", Prefs.home(this)) { Prefs.setHome(this, it) }
            },
            item("Work address", Prefs.work(this).ifBlank { "not set" }) {
                ask("Work address", Prefs.work(this)) { Prefs.setWork(this, it) }
            },
            item("Saved places", if (placesCount == 0) "none (tap to add)" else "$placesCount saved") {
                managePlaces()
            },
            item("Pinned apps", if (pinnedCount == 0) "long-press in Apps" else "$pinnedCount pinned (tap to clear)") {
                if (pinnedCount > 0) {
                    Prefs.setPinnedApps(this, emptyList())
                    Toast.makeText(this, "Cleared pinned apps", Toast.LENGTH_SHORT).show()
                    render()
                } else {
                    startActivity(Intent(this, AppsActivity::class.java))
                }
            }
        )
        if (hiddenCount > 0) {
            items += item("Hidden apps", "$hiddenCount hidden (tap to restore)") {
                Prefs.setHiddenApps(this, emptySet())
                Toast.makeText(this, "Restored all hidden apps", Toast.LENGTH_SHORT).show()
                render()
            }
        }
        items += item("Default launcher", "choose") {
            runCatching {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        items += item("System settings", "›") {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        items += item("Diagnostic probe", "recon dump ›") {
            startActivity(Intent(this, ProbeActivity::class.java))
        }

        val list = col(*items.toTypedArray())
        val header = row(pill("‹", 44) { finish() }, text("Settings", 22f, face = MEDIUM))
        glassScreen(col(header, ScrollView(this).apply { addView(list) }.weight(1f, false, 6)).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
        })
    }

    private fun pickWallpaper() {
        val sd = Environment.getExternalStorageDirectory()
        val dirs = listOf(
            File(sd, "civic-wallpapers"),
            File(sd, "Pictures"),
            File(sd, "Download"),
            File(sd, "DCIM/Camera")
        )
        val exts = setOf("jpg", "jpeg", "png", "webp")
        val found = dirs.flatMap { dir ->
            dir.listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.US) in exts }.orEmpty()
        }.distinctBy { it.absolutePath }.take(20)

        val options = mutableListOf("Use built-in Aurora theme", "Pick from gallery…")
        found.forEach { options += "${it.parentFile?.name}/${it.name}" }

        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Custom wallpaper")
            .setItems(options.toTypedArray()) { _, i ->
                when (i) {
                    0 -> {
                        Prefs.setWallpaperPath(this, null)
                        Backdrop.invalidate()
                        render()
                    }
                    1 -> {
                        val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        runCatching { startActivityForResult(Intent.createChooser(pick, "Choose wallpaper"), REQ_WALLPAPER) }
                            .onFailure { Toast.makeText(this, "No gallery app available — put images in /sdcard/civic-wallpapers", Toast.LENGTH_LONG).show() }
                    }
                    else -> {
                        val file = found[i - 2]
                        Prefs.setWallpaperPath(this, file.absolutePath)
                        Backdrop.invalidate()
                        render()
                    }
                }
            }.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_WALLPAPER && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                val dst = File(filesDir, "wallpaper.img")
                contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(dst).use { out -> inp.copyTo(out) }
                }
                Prefs.setWallpaperPath(this, dst.absolutePath)
                Backdrop.invalidate()
                render()
            } catch (e: Throwable) {
                Toast.makeText(this, "Could not load image: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun managePlaces() {
        val places = Prefs.places(this)
        val labels = arrayOf("+ Add new place…") + places.map { "✕  ${it.first} (${it.second})" }.toTypedArray()
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Saved places")
            .setItems(labels) { _, i ->
                if (i == 0) {
                    val nameEdit = EditText(this).apply { hint = "Label (e.g. Gas, Gym)" }
                    val addrEdit = EditText(this).apply { hint = "Address or search query" }
                    val box = col(nameEdit, addrEdit).apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
                    AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
                        .setTitle("Add saved place")
                        .setView(box)
                        .setPositiveButton("Save") { _, _ ->
                            val n = nameEdit.text.toString().trim()
                            val a = addrEdit.text.toString().trim()
                            if (n.isNotBlank() && a.isNotBlank()) {
                                Prefs.setPlaces(this, places + (n to a))
                                render()
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val removed = places[i - 1]
                    Prefs.setPlaces(this, places.filterIndexed { idx, _ -> idx != i - 1 })
                    Toast.makeText(this, "Removed ${removed.first}", Toast.LENGTH_SHORT).show()
                    render()
                }
            }.show()
    }

    private fun appLabel(pkg: String?): String {
        if (pkg == null) return "auto"
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    private fun pickApp(title: String, onPick: (String?) -> Unit) {
        val pm = packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(q, 0)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .sortedBy { it.first.lowercase() }
        val labels = arrayOf("Auto-detect") + installed.map { it.first }.toTypedArray()
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle(title)
            .setItems(labels) { _, i ->
                onPick(if (i == 0) null else installed[i - 1].second)
            }.show()
    }

    private fun showObdReport() {
        val dialog = AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Sensor replies • metric")
            .setMessage(ObdReport.describe(CarBus.data))
            .setPositiveButton("Close", null).show()
        val update: (CarData) -> Unit = { dialog.setMessage(ObdReport.describe(it)) }
        dialog.setOnDismissListener { CarBus.remove(update) }
        CarBus.add(update)
    }

    private fun pickObd() {
        val devs = BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty()
        val names = devs.map { "${it.name}  (${it.address})" } + "Open Bluetooth settings"
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle("Select a Classic Bluetooth OBD adapter")
            .setItems(names.toTypedArray()) { _, i ->
                if (i == devs.size) {
                    runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.onFailure {
                        Toast.makeText(this, "Bluetooth settings unavailable on this unit", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Prefs.setObdMac(this, devs[i].address)
                    if (!NativeData.enabled(this)) ObdService.restart(this)
                    render()
                }
            }.show()
    }

    private fun ask(title: String, cur: String, save: (String) -> Unit) {
        val e = EditText(this).apply { setText(cur) }
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle(title).setView(e)
            .setPositiveButton("Save") { _, _ -> save(e.text.toString().trim()); render() }
            .setNegativeButton("Cancel", null).show()
    }

    companion object {
        private const val REQ_WALLPAPER = 401
    }
}
