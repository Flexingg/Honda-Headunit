package com.civic.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Segmented horizontal RPM shift bar (green -> amber -> redline) with smooth easing. */
class RpmBarView(ctx: Context, private val maxRpm: Float = 7000f) : View(ctx) {
    private val mode = Prefs.displayMode(ctx)
    private val segments = 28
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF }
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var shown = 0f
    private var anim: android.animation.ValueAnimator? = null

    fun setRpm(rpm: Float) {
        val target = if (rpm.isNaN()) 0f else (rpm / maxRpm).coerceIn(0f, 1f)
        if (Math.abs(target - shown) < 0.003f) return
        anim?.cancel()
        anim = android.animation.ValueAnimator.ofFloat(shown, target).apply {
            duration = 200; interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDraw(c: Canvas) {
        val race = mode == DisplayMode.RACE
        val gap = minOf(context.dp(4).toFloat(), width / (segments * 2f))
        val skew = if (race) height * 0.26f else 0f
        val segW = (width - skew - gap * (segments - 1)) / segments
        val r = context.dp(3).toFloat()
        val lit = (shown * segments + 0.5f).toInt()
        if (race) {
            c.save()
            c.translate(skew, 0f)
            c.skew(-0.26f, 0f)
        }
        for (i in 0 until segments) {
            val left = i * (segW + gap)
            val frac = (i + 1).toFloat() / segments
            // Slight upward ramp toward redline for a sporty cluster look
            val top = height * (0.35f * (1f - frac))
            rect.set(left, top, left + segW, height.toFloat())
            val paint = if (i < lit) {
                fgPaint.color = when {
                    frac >= 0.82f -> 0xFFFF5252.toInt()
                    frac >= 0.62f -> 0xFFFFB020.toInt()
                    race -> mode.accent
                    mode == DisplayMode.PORSCHE -> 0xFFBDEA49.toInt()
                    else -> 0xFF38D9A9.toInt()
                }
                fgPaint
            } else bgPaint
            if (race) c.drawRect(rect, paint) else c.drawRoundRect(rect, r, r, paint)
        }
        if (race) c.restore()
    }
}

/**
 * Minimalist Drive Mode HUD for highway and night driving:
 * deep-black low-glare backdrop, RPM shift bar, giant digital speedo,
 * key vitals, and a slim media strip at the bottom.
 */
class HudActivity : Activity() {
    private val mode by lazy { Prefs.displayMode(this) }
    private lateinit var rpmBar: RpmBarView
    private lateinit var speedText: TextView
    private lateinit var unitText: TextView
    private lateinit var rpmText: TextView
    private lateinit var boostText: TextView
    private lateinit var coolantText: TextView
    private lateinit var tripText: TextView
    private lateinit var clockText: TextView
    private lateinit var alertText: TextView
    private lateinit var guidance: TextView
    private lateinit var trackText: TextView
    private lateinit var playBtn: TextView
    private lateinit var nightBtn: TextView
    private var nightScrim: View? = null

    private val nativeData: NativeData by lazy { NativeData(this) { showNative() } }
    private fun showNative() {
        val data = nativeData
        speedText.text = CarBus.speedValue(this, data.speed ?: Float.NaN)
        unitText.text = CarBus.speedUnit(this).uppercase(Locale.US)
        alertText.text = data.source
        alertText.visibility = View.VISIBLE
        rpmText.text = data.heading
        boostText.text = data.altitude
        coolantText.text = data.light
        tripText.text = CompanionLink.battery?.let { "$it%" } ?: "—"
    }

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            updateClock()
            NightMode.apply(this@HudActivity, nightScrim)
            nightBtn.text = NightMode.glyph(this@HudActivity)
        }
    }

    private val carListener: (CarData) -> Unit = { d ->
        speedText.text = CarBus.speed(this, d)
        unitText.text = CarBus.speedUnit(this).uppercase(Locale.US)
        rpmBar.setRpm(d.rpm)
        rpmText.text = if (d.rpm.isNaN()) "-- RPM" else "%.0f RPM".format(d.rpm)
        boostText.text = if (d.boostPsi.isNaN()) "-- PSI" else "${CarBus.boost(d.boostPsi)} PSI"
        coolantText.text = "${CarBus.temp(this, d.coolantC)}  ·  " +
            (if (d.volts.isNaN()) "--" else "%.1fV".format(d.volts))
        coolantText.setTextColor(
            if ((!d.coolantC.isNaN() && d.coolantC >= 105f) || (!d.volts.isNaN() && d.volts > 1f && d.volts < 12.2f))
                0xFFFF6B6B.toInt() else 0xFFFFFFFF.toInt()
        )
        tripText.text = "${CarBus.distance(this, d.tripKm)}  ·  ${CarBus.economy(this, d.avgMpg)}"
        val source = if (d.state == "OBD Simulator") "SIMULATOR" else if (d.state != "OBD connected") "NO LIVE DATA" else ""
        if (source.isNotEmpty() || d.alerts.isNotEmpty()) {
            alertText.text = (listOf(source) + d.alerts).filter { it.isNotEmpty() }.joinToString(" · ")
            alertText.visibility = View.VISIBLE
        } else {
            alertText.visibility = View.INVISIBLE
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        MediaBridge.register(this)

        clockText = text("--:--", 18f, 0.8f, face = LIGHT)
        alertText = text("", 12f, face = MEDIUM).apply {
            setTextColor(0xFFFFD43B.toInt())
            gravity = Gravity.CENTER
            visibility = View.INVISIBLE
        }
        val nightPill = pill(NightMode.glyph(this), 38, 15f) { toggleNightMode() }
        nightBtn = nightPill.getChildAt(0) as TextView

        val topBar = row(
            pill("‹", 38, 18f) { finish() },
            text(if (mode == DisplayMode.CIVIC) "DRIVE HUD" else mode.badge,
                13f, face = MEDIUM).apply { setTextColor(mode.accent) },
            alertText.weight(1f),
            View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(12), 1) },
            clockText,
            View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) },
            nightPill
        )

        rpmBar = RpmBarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(32)).apply {
                setMargins(dp(8), dp(6), dp(8), dp(4))
            }
        }

        val native = NativeData.enabled(this)
        if (native) rpmBar.visibility = View.GONE

        // Giant speedometer hero
        speedText = text("--", 104f, face = LIGHT).apply {
            if (mode == DisplayMode.RACE) {
                typeface = MEDIUM
                paint.textSkewX = -0.12f
                setTextColor(mode.accent)
            }
            includeFontPadding = false
            gravity = Gravity.CENTER
        }
        unitText = text(CarBus.speedUnit(this).uppercase(Locale.US), 18f, face = MEDIUM).apply { setTextColor(mode.accent) }
        val speedCol = col(speedText, unitText, gravity = Gravity.CENTER).weight(1.45f)

        // Side telemetry readouts
        fun statRow(label: String, initial: String): Pair<View, TextView> {
            val v = text(initial, 20f, face = LIGHT)
            val box = col(text(label, 12f, face = MEDIUM).apply { setTextColor(mode.accent) }, v).apply {
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }
            }
            return box to v
        }
        val (rpmBox, rTv) = statRow(if (native) "HEAD UNIT / COURSE" else "ENGINE", "-- RPM"); rpmText = rTv
        val (boostBox, bTv) = statRow(if (native) "HEAD UNIT / ALTITUDE" else "BOOST / VAC", "-- PSI"); boostText = bTv
        val (coolBox, cTv) = statRow(if (native) "HEAD UNIT / LIGHT" else "COOLANT / VOLTS", "--"); coolantText = cTv
        val (tripBox, tTv) = statRow(if (native) "PHONE BATTERY" else "TRIP / ECONOMY", "--"); tripText = tTv
        val sideCol = col(rpmBox, boostBox, coolBox, tripBox, gravity = Gravity.CENTER_VERTICAL).weight(1f)

        val center = row(speedCol, sideCol, gravity = Gravity.CENTER_VERTICAL).weight(1f, false)

        // Slim bottom media strip
        trackText = text("Nothing playing", 14f, 0.85f).weight(1f)
        val playPill = pill("▶", 38, 15f) { MediaBridge.playPause(this) }
        playBtn = playPill.getChildAt(0) as TextView
        val mediaStrip = glass(row(
            trackText,
            pill("−", 36, 16f) { adjustVolume(AudioManager.ADJUST_LOWER) },
            pill("+", 36, 16f) { adjustVolume(AudioManager.ADJUST_RAISE) },
            pill("⏮", 38, 15f) { MediaBridge.prev(this) },
            playPill,
            pill("⏭", 38, 15f) { MediaBridge.next(this) },
            gravity = Gravity.CENTER_VERTICAL
        ), 8).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(4) }
        }

        guidance = text("", 18f, face = MEDIUM).apply {
            setTextColor(mode.accent)
            gravity = Gravity.CENTER
            setSingleLine(false)
            maxLines = 2
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val content = col(topBar, rpmBar, guidance, center, mediaStrip).apply {
            setBackgroundColor(if (mode == DisplayMode.RACE) android.graphics.Color.BLACK else 0xFF05070B.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        // Pure dark HUD screen + night scrim
        Backdrop.ensure(this)
        val root = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        val scrim = View(this).apply {
            setBackgroundColor(0x66000000)
            visibility = View.GONE
        }
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LOW_PROFILE
        nightScrim = scrim
        NightMode.apply(this, scrim)
    }

    override fun onResume() {
        super.onResume()
        if (mode != Prefs.displayMode(this)) {
            recreate()
            return
        }
        NightMode.apply(this, nightScrim)
        nightBtn.text = NightMode.glyph(this)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(tick, f)
        updateClock()
        CompanionLink.onGuidance = {
            val guide = CompanionLink.guidance
            guidance.text = guide?.let { listOf(it.first, it.second).filter(String::isNotBlank).joinToString("   •   ") }.orEmpty()
            guidance.visibility = if (guide == null) View.GONE else View.VISIBLE
        }
        CompanionLink.onGuidance?.invoke()
        MediaBridge.listener = ::showTrack; showTrack(CompanionLink.track ?: MediaBridge.last)
        if (NativeData.enabled(this)) nativeData.start()
        else {
            CompanionLink.start(this)
            CarBus.add(carListener)
        }
    }

    override fun onPause() {
        CompanionLink.onGuidance = null
        nativeData.stop()
        super.onPause()
        runCatching { unregisterReceiver(tick) }
        MediaBridge.listener = null
        CarBus.remove(carListener)
    }

    private fun updateClock() {
        clockText.text = SimpleDateFormat(
            if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm",
            Locale.getDefault()
        ).format(Date())
    }

    private fun showTrack(t: MediaBridge.Track) {
        trackText.text = if (t.artist.isBlank()) t.title else "${t.title}  ·  ${t.artist}"
        playBtn.text = if (t.playing) "❚❚" else "▶"
    }

    private fun adjustVolume(dir: Int) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
    }

    private fun toggleNightMode() {
        val next = when (Prefs.nightMode(this)) {
            NightMode.AUTO -> if (NightMode.isNight(this)) NightMode.DAY else NightMode.NIGHT
            NightMode.NIGHT -> NightMode.DAY
            else -> NightMode.NIGHT
        }
        Prefs.setNightMode(this, next)
        NightMode.apply(this, nightScrim)
        nightBtn.text = NightMode.glyph(this)
        Toast.makeText(this, NightMode.label(next) + " mode", Toast.LENGTH_SHORT).show()
    }
}
