package com.civic.launcher

import android.app.*
import android.content.Context
import android.hardware.*
import android.location.*
import android.os.*
import com.civic.shared.CivicWire
import java.util.Locale

/** Subscribe only while Home, HUD or the report is visible. No vehicle bus writes. */
class NativeData(private val a: Activity, val refresh: () -> Unit) : LocationListener, SensorEventListener {
    private val gps = a.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val sensors = a.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val available = sensors?.getSensorList(Sensor.TYPE_ALL).orEmpty()
    private val ui = Handler(Looper.getMainLooper())
    private var fix: Location? = null
    private var gpsStatus = "No GPS provider"
    private val readings = mutableMapOf<Int, String>()
    private val tick = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1000) }
    }
    val speed get() = CivicWire.speed(fix) ?: CompanionLink.speed
    val source get() = when {
        CivicWire.speed(fix) != null -> "Head-unit GPS"
        CompanionLink.speed != null -> "Phone GPS"
        else -> "No GPS speed"
    }
    val detail get() = listOfNotNull(CompanionLink.battery?.let { "Phone $it%" },
        readings[Sensor.TYPE_LIGHT], readings[Sensor.TYPE_AMBIENT_TEMPERATURE])
        .joinToString("   ·   ").ifEmpty { CompanionLink.status }

    fun start(report: Boolean = false) {
        CompanionLink.start(a)
        if (report || enabled(a)) {
            runCatching {
                if (gps?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true) {
                    gpsStatus = if (gps.isProviderEnabled(LocationManager.GPS_PROVIDER)) "Waiting for GPS fix" else "GPS disabled"
                    gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this)
                }
            }.onFailure { gpsStatus = "GPS unavailable or permission denied" }
            for (sensor in available) {
                if (sensor.type in listOf(Sensor.TYPE_LIGHT, Sensor.TYPE_AMBIENT_TEMPERATURE, Sensor.TYPE_PRESSURE))
                    runCatching { sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) }
            }
        }
        tick.run()
    }

    fun stop() {
        ui.removeCallbacks(tick)
        runCatching { gps?.removeUpdates(this) }
        sensors?.unregisterListener(this)
        fix = null
        readings.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val unit = when (event.sensor.type) {
            Sensor.TYPE_LIGHT -> "lux"
            Sensor.TYPE_AMBIENT_TEMPERATURE -> "°C ambient"
            Sensor.TYPE_PRESSURE -> "hPa"
            else -> return
        }
        readings[event.sensor.type] = "%.1f %s".format(Locale.US, event.values[0], unit)
    }
    override fun onAccuracyChanged(sensor: Sensor?, value: Int) {}
    override fun onLocationChanged(location: Location) { fix = location; gpsStatus = "Waiting for fresh fix" }
    override fun onProviderDisabled(provider: String) { fix = null; gpsStatus = "GPS disabled" }
    override fun onProviderEnabled(provider: String) { gpsStatus = "Waiting for GPS fix" }
    override fun onStatusChanged(provider: String?, value: Int, extras: Bundle?) {}

    val heading get() = CivicWire.recent(fix)?.takeIf { it.hasBearing() }?.let { "${it.bearing.toInt()}°" } ?: "—"
    val altitude get() = CivicWire.recent(fix)?.takeIf { it.hasAltitude() }?.let { "${it.altitude.toInt()} m" } ?: "—"
    val light get() = readings[Sensor.TYPE_LIGHT] ?: "—"
    private fun report(): String {
        val point = CivicWire.recent(fix)
        fun speedText(v: Float?) = v?.let { "%.1f km/h".format(Locale.US, it) } ?: "—"
        return listOfNotNull(
            "HEAD UNIT   •   ${Build.MODEL}",
            point?.let { "GPS accuracy ±${it.accuracy.toInt()} m" } ?: gpsStatus,
            "GPS speed   " + speedText(CivicWire.speed(fix)),
            point?.takeIf { it.hasBearing() }?.let { "Course   ${it.bearing.toInt()}°" },
            point?.takeIf { it.hasAltitude() }?.let { "GPS altitude   ${it.altitude.toInt()} m" },
            "Sensors   " + readings.values.joinToString(" • ").ifEmpty { "No supported samples" },
            "\nPHONE   •   " + CompanionLink.status,
            "GPS speed   " + speedText(CompanionLink.speed),
            "Battery   " + (CompanionLink.battery?.let { "$it%" } ?: "—"),
            "Media session   " + if (CompanionLink.track != null) "Active" else "—",
            "\nAndroid sensors exposed by firmware",
            available.joinToString("\n") { "${it.name} (type ${it.type})" }.ifBlank { "None listed" }
        ).joinToString("\n")
    }

    companion object {
        fun enabled(c: Context) = c.getSharedPreferences("companion", 0).getBoolean("native", true)
        fun show(a: Activity) {
            val dialog = AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK)
                .setTitle("Native data & phone")
                .setMessage("Reading…")
                .setPositiveButton("Close", null)
                .setNeutralButton("Pair phone") { _, _ -> CompanionLink.choose(a) }.show()
            lateinit var data: NativeData
            data = NativeData(a) { dialog.setMessage(data.report()) }
            dialog.setOnDismissListener { data.stop() }
            data.start(true)
        }
    }
}
