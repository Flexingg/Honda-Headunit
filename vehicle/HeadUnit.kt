package com.civic.discovery

import android.content.Context
import android.content.res.Configuration
import android.hardware.*
import android.os.SystemClock
import android.provider.Settings
import java.util.Locale

/** Read only public Android signals. No phone, GPS, vehicle commands or diagnostics. */
class HeadUnit(private val c: Context) : SensorEventListener {
    var trace: Trace? = null
    private val manager = c.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensors = runCatching { manager?.getSensorList(Sensor.TYPE_ALL) }.getOrNull().orEmpty()
    private val names = sensors.mapIndexed { i, s -> s to "S${i+1}" }.toMap()
    private val registered = mutableSetOf<Sensor>()
    private val readings = mutableMapOf<Sensor, Pair<Long, FloatArray>>()
    private val keys = mutableListOf<String>()
    val tolerance = mutableMapOf<String, Float>()

    fun start() {
        sensors.forEach { s ->
            if (runCatching { manager?.registerListener(this, s, if (s.type == 65537 || s.type == 65536) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_NORMAL) }.getOrNull() == true)
                registered.add(s)
        }
        // Request names only, then read numeric values solely for vehicle body settings.
        val body = Regex("^(?:(?:honda|vehicle|car|can|body|fl|fr|rl|rr|driver|passenger)_)?(?:door|trunk|hood|window|sunroof|headlight|headlamp|illumination|parking_brake|tailgate)(?:_[a-z0-9]+)*$")
        runCatching {
            c.contentResolver.query(Settings.System.CONTENT_URI, arrayOf("name"), null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && keys.size < 32) {
                    val name = cursor.getString(0) ?: continue
                    if (name != "window_animation_scale" && name.length <= 64 && body.matches(name.lowercase(Locale.US))) keys.add(name)
                }
            }
        }
    }

    fun stop() {
        manager?.unregisterListener(this)
        readings.clear()
        registered.clear()
        keys.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor !in registered) return
        val now = SystemClock.elapsedRealtime()
        val sample = event.values.copyOf(minOf(event.values.size, 16))
        readings[event.sensor] = now to sample
        trace?.event(now, event.sensor.type, sample)
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun snapshot(): Snapshot {
        val now = SystemClock.elapsedRealtime()
        val out = linkedMapOf<String, Float>()
        for ((s, data) in readings) {
            // On-change sensors retain their state until a new event. Continuous streams expire.
            if (s.minDelay > 0 && now - data.first > 1800L) continue
            data.second.forEachIndexed { i, value ->
                if (value.isFinite()) {
                    val id = "${names[s]}[$i]"
                    out[id] = value
                    tolerance[id] = if (s.type in 1..13 && s.resolution > 0f)
                        (s.resolution * 2).coerceAtMost(0.25f) else 0f
                }
            }
        }
        (keys + Settings.System.SCREEN_BRIGHTNESS + Settings.System.SCREEN_BRIGHTNESS_MODE).forEach { key ->
            runCatching { Settings.System.getString(c.contentResolver, key)?.toFloatOrNull() }
                .getOrNull()?.takeIf { it.isFinite() }?.let { out[key] = it }
        }
        out["display_night_mode"] = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK).toFloat()
        return out
    }

    fun inventory() = buildString {
        append("Android sensors: ${sensors.size} listed, ${registered.size} subscribed\n")
        sensors.forEach { s ->
            val state = when (s) {
                in readings -> "sampled"
                in registered -> "no sample"
                else -> "unavailable"
            }
            append("${names[s]} = ${s.name} (type ${s.type}, $state)\n")
        }
        append("Body-related Android setting names: ${keys.joinToString().ifEmpty { "none visible" }}\n")
        append("Display mode and brightness are indirect clues only.\n")
    }
}
