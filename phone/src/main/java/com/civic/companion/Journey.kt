package com.civic.companion

import android.content.Context
import android.hardware.*
import android.location.Location
import android.os.SystemClock
import com.civic.shared.*
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/** One trip per user-started session. Raw positions stay on this device. */
class Journey(private val context: Context): SensorEventListener {
    private val prefs = context.getSharedPreferences("link",0)
    private val sensors = context.getSystemService(SensorManager::class.java)
    val log=Logbook(context)
    private val meter = TripMeter()
    private var recording = false
    private var parking = false
    private var active = false
    private var lastFix: Location? = null
    private var g: Float? = null
    private var motionTime = 0L
    @Volatile var summary = ""
        private set

    fun resume() {
        if (active) return
        recording = prefs.getBoolean("record",false)
        parking = prefs.getBoolean("park",false)
        active = true
        if (recording && prefs.getBoolean("motion",false)) {
            sensors?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let {
                sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?,accuracy: Int) {}
    override fun onSensorChanged(event: SensorEvent) {
        if (!active || !recording) return
        val (x,y,z) = event.values
        val v = sqrt(x*x+y*y+z*z)/SensorManager.GRAVITY_EARTH
        if (v in 0f..8f) {
            g = v
            motionTime = SystemClock.elapsedRealtime()
            meter.motion(v)
            log.acceleration(v)
        }
    }
    private fun distance() = String.format(Locale.US,"%.1f mi",meter.metres/1609.344)
    fun sample(fix: Location) {
        if (!active || (!recording && !parking)) return
        val speed = CivicWire.speed(fix)
        val now = SystemClock.elapsedRealtime()
        meter.sample(fix.elapsedRealtimeNanos/1000000,speed)
        lastFix = if (speed != null && fix.accuracy <= 25f) fix else null
        if (!recording) return
        log.sample(fix,speed,meter.started)
        val current = g?.takeIf { now-motionTime < 2000 }?.let {
            String.format(Locale.US,"  ·  %.2f g  /  %.1f m/s²",it,it*SensorManager.GRAVITY_EARTH)
        }.orEmpty()
        summary = when {
            speed == null -> "Waiting for GPS"
            meter.started < 0 -> "Trip ready"+current
            else -> distance()+"  ·  "+(now-meter.started)/60000+" min"+current
        }
    }
    fun pause() {
        if (!active) return
        active = false
        val now = SystemClock.elapsedRealtime()
        var saved=""
        if (parking && prefs.getBoolean("park",false) && meter.parked(now)) {
            CivicWire.recent(lastFix)?.let {
                saved=it.latitude.toString()+","+it.longitude
                prefs.edit().putString("pin",saved)
                    .putLong("pinWhen",System.currentTimeMillis()).apply()
            }
        }
        log.stopped(saved)
        meter.gap()
        lastFix = null
        summary = ""
        sensors?.unregisterListener(this)
        g = null
    }
    fun finish() {
        pause()
        if (recording && prefs.getBoolean("record",false) && meter.metres >= 50) {
            val title = DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date())
            val peak = if (meter.peakG > 0) String.format(Locale.US,"  ·  peak %.2f g",meter.peakG) else ""
            val line = title+"  ·  "+distance()+"  ·  "+log.elapsed(meter.started)+" min"+peak
            log.save(line)
        } else log.save(null)
    }
}
