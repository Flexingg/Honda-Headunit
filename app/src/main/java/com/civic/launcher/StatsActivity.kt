package com.civic.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Arc gauge with eased needle (animated only when the value changes) and alert tinting. */
class ArcGauge(ctx: Context, private val max: Float, private val baseColor: Int) : View(ctx) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = ctx.dp(7).toFloat(); this.color = 0x22FFFFFF
    }
    private val fill = Paint(track).apply { this.color = baseColor }
    private val box = RectF()
    private var shown = 0f
    private var anim: android.animation.ValueAnimator? = null
    private var warning = false

    fun set(v: Float, warn: Boolean = false) {
        if (warn != warning) {
            warning = warn
            fill.color = if (warn) 0xFFFF5252.toInt() else baseColor
            invalidate()
        }
        val t = if (v.isNaN()) 0f else (v / max).coerceIn(0f, 1f)
        if (Math.abs(t - shown) < 0.002f) return
        anim?.cancel()
        anim = android.animation.ValueAnimator.ofFloat(shown, t).apply {
            duration = 300; interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) - track.strokeWidth * 2
        box.set((width - s) / 2, (height - s) / 2, (width + s) / 2, (height + s) / 2)
        c.drawArc(box, 135f, 270f, false, track)
        if (shown > 0f) c.drawArc(box, 135f, 270f * shown, false, fill)
    }
}

class StatsActivity : Activity() {
    private class Cell(val gauge: ArcGauge, val value: TextView)
    private val cells = HashMap<String, Cell>()
    private lateinit var title: TextView
    private lateinit var tripLine: TextView
    private lateinit var alertBar: TextView
    private lateinit var dtcBtn: TextView
    private var dtcDialogText: TextView? = null
    private var lastDtcMsg = ""

    private val listener: (CarData) -> Unit = { d ->
        fun set(k: String, raw: Float, label: String, warn: Boolean = false) {
            cells[k]?.apply {
                gauge.set(raw, warn)
                value.text = label
                value.setTextColor(if (warn) 0xFFFF6B6B.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        set("speed", d.speedKmh, CarBus.speed(this, d))
        set("rpm", d.rpm, if (d.rpm.isNaN()) "--" else "%.0f".format(d.rpm), !d.rpm.isNaN() && d.rpm >= 6000f)
        set("boost", if (d.boostPsi.isNaN()) Float.NaN else d.boostPsi + 12f, CarBus.boost(d.boostPsi))
        set("cool", d.coolantC, CarBus.temp(this, d.coolantC), !d.coolantC.isNaN() && d.coolantC >= 105f)
        set("iat", d.intakeC, CarBus.temp(this, d.intakeC))
        set("thr", d.throttle, pct(d.throttle))
        set("load", d.load, pct(d.load))
        set("fuel", d.fuel, pct(d.fuel), !d.fuel.isNaN() && d.fuel < 15f)
        set("volt", d.volts - 10f, if (d.volts.isNaN()) "--" else "%.1fV".format(d.volts), !d.volts.isNaN() && d.volts > 1f && d.volts < 12.2f)
        set("mpg", if (d.instMpg.isNaN()) Float.NaN else d.instMpg.coerceAtMost(60f),
            if (d.instMpg.isNaN()) "--" else "%.0f".format(if (Prefs.imperial(this)) d.instMpg else (235.2146f / d.instMpg).coerceAtMost(99f)))

        title.text = d.state
        val avgSpd = CarBus.speedValue(this, d.avgSpeedKmh)
        val maxSpd = CarBus.speedValue(this, d.maxSpeedKmh)
        val unit = CarBus.speedUnit(this)
        tripLine.text = "Trip ${CarBus.distance(this, d.tripKm)}  ·  ${CarBus.duration(d.tripSec)}  ·  " +
            "Avg $avgSpd / Max $maxSpd $unit  ·  Avg ${CarBus.economy(this, d.avgMpg)}"

        if (d.alerts.isNotEmpty()) {
            alertBar.text = "⚠  " + d.alerts.joinToString("   ·   ")
            alertBar.visibility = View.VISIBLE
        } else {
            alertBar.visibility = View.GONE
        }

        dtcBtn.text = if (d.dtcs.isEmpty()) "DTC" else "DTC (${d.dtcs.size})"
        dtcDialogText?.text = formatDtcReport(d)
        if (d.dtcMessage.isNotBlank() && d.dtcMessage != lastDtcMsg) {
            lastDtcMsg = d.dtcMessage
            if (dtcDialogText == null) Toast.makeText(this, d.dtcMessage, Toast.LENGTH_SHORT).show()
        }
    }

    private fun pct(v: Float) = if (v.isNaN()) "--" else "%.0f%%".format(v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = text("", 12f, 0.6f)
        val econLabel = if (Prefs.imperial(this)) "Inst MPG" else "L/100km"
        val specs = listOf(
            arrayOf<Any>("speed", "Speed " + CarBus.speedUnit(this), 200f, 0xFF4DABF7),
            arrayOf<Any>("rpm", "RPM", 7000f, 0xFFFF6B6B),
            arrayOf<Any>("boost", "Boost PSI", 32f, 0xFF38D9A9), // -12..+20 PSI mapped to 0..32
            arrayOf<Any>("cool", "Coolant", 120f, 0xFFFFA94D),
            arrayOf<Any>("iat", "Intake air", 80f, 0xFF63E6BE),
            arrayOf<Any>("thr", "Throttle", 100f, 0xFFB197FC),
            arrayOf<Any>("load", "Engine load", 100f, 0xFFFFD43B),
            arrayOf<Any>("fuel", "Fuel", 100f, 0xFF69DB7C),
            arrayOf<Any>("volt", "Battery", 5f, 0xFF74C0FC),     // 10–15 V mapped to 0–5
            arrayOf<Any>("mpg", econLabel, 60f, 0xFF20C997)
        )
        fun cell(s: Array<Any>): View {
            val g = ArcGauge(this, s[2] as Float, (s[3] as Long).toInt())
            val v = text("--", 19f, face = LIGHT).apply { gravity = Gravity.CENTER }
            cells[s[0] as String] = Cell(g, v)
            val f = FrameLayout(this)
            f.addView(g, FrameLayout.LayoutParams(-1, -1))
            f.addView(v, FrameLayout.LayoutParams(-1, -1))
            return glass(col(f.weight(1f, false), text(s[1] as String, 11f, 0.7f).apply { gravity = Gravity.CENTER }
                .also { it.layoutParams = LinearLayout.LayoutParams(-1, -2) }), 8)
        }
        val r1 = row(*specs.take(5).map { cell(it).weight(1f, true, 4) }.toTypedArray())
        val r2 = row(*specs.drop(5).map { cell(it).weight(1f, true, 4) }.toTypedArray())

        val hudChip = chip("HUD") { startActivity(Intent(this, HudActivity::class.java)) }
        val dtcChip = chip("DTC") { showDtcDialog() }
        dtcBtn = dtcChip.getChildAt(0) as TextView

        val header = row(
            pill("‹", 42) { finish() },
            text("Car stats", 20f, face = MEDIUM),
            View(this).weight(1f),
            title,
            View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) },
            dtcChip,
            hudChip
        )

        tripLine = text("Trip --", 12f, 0.85f).weight(1f)
        val resetChip = chip("Reset") {
            CarBus.resetTrip()
            Toast.makeText(this, "Trip reset", Toast.LENGTH_SHORT).show()
        }
        val tripBar = glass(row(tripLine, resetChip, gravity = Gravity.CENTER_VERTICAL), 8).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(42)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        }

        alertBar = text("", 12f, face = MEDIUM).apply {
            setTextColor(0xFFFFD43B.toInt())
            gravity = Gravity.CENTER
            setBackgroundColor(0x55AA2222)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), 0, dp(4), dp(4)) }
        }

        glassScreen(col(header, tripBar, alertBar, r1.weight(1f, false), r2.weight(1f, false)).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
        })
    }

    private fun chip(label: String, onClick: () -> Unit) = GlassView(this, 14f).apply {
        pressable = true; isClickable = true; setOnClickListener { onClick() }
        setPadding(dp(12), dp(6), dp(12), dp(6))
        addView(text(label, 12f, face = MEDIUM))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) }
    }

    private fun formatDtcReport(d: CarData): String {
        val sb = StringBuilder()
        if (d.dtcMessage.isNotBlank()) sb.append(d.dtcMessage).append("\n\n")
        if (d.dtcs.isEmpty()) {
            sb.append("No active trouble codes.\nTap 'Scan DTCs' to query the ECU (Mode 03).")
        } else {
            for (code in d.dtcs) {
                sb.append(code).append(" — ").append(CarBus.describeDtc(code)).append("\n")
            }
        }
        return sb.toString().trim()
    }

    private fun showDtcDialog() {
        val tv = TextView(this).apply {
            text = formatDtcReport(CarBus.data)
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        dtcDialogText = tv
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Check Engine / DTCs")
            .setView(tv)
            .setPositiveButton("Scan DTCs", null)
            .setNeutralButton("Clear DTCs", null)
            .setNegativeButton("Close", null)
            .create().apply {
                setOnDismissListener { dtcDialogText = null }
                show()
                getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    tv.text = "Scanning ECU (Mode 03)…"
                    CarBus.requestReadDtcs()
                }
                getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    AlertDialog.Builder(this@StatsActivity, AlertDialog.THEME_HOLO_DARK)
                        .setTitle("Clear Check Engine codes?")
                        .setMessage("This sends OBD Mode 04 to clear stored DTCs and turn off the MIL.")
                        .setPositiveButton("Clear") { _, _ ->
                            tv.text = "Clearing DTCs (Mode 04)…"
                            CarBus.requestClearDtcs()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
    }

    override fun onResume() { super.onResume(); CarBus.add(listener) }
    override fun onPause() { super.onPause(); CarBus.remove(listener) }
}
