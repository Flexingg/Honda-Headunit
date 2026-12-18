package com.civic.discovery

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.*
import android.util.TypedValue
import android.view.*
import android.widget.*
import java.io.File

class DiscoveryActivity : Activity() {
    private val unit by lazy { HeadUnit(this) }
    private val saved by lazy { getSharedPreferences("discovery-v1", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private val tests = listOf("No change", "Front left door", "Front right door",
        "Rear left door", "Rear right door", "Trunk", "Headlights",
        "Front left window", "Front right window", "Rear left window", "Rear right window",
        "Sunroof (if equipped)")
    private var index = 0
    private val holds = mutableListOf<Snapshot>()
    private val scale by lazy { minOf(resources.displayMetrics.widthPixels / 800f, resources.displayMetrics.heightPixels / 480f) }
    private fun px(n: Int) = (scale * n).toInt()
    private lateinit var body: LinearLayout
    private lateinit var prompt: TextView
    private lateinit var info: TextView
    private lateinit var capture: Button
    private lateinit var choose: Button
    private lateinit var report: Button
    private lateinit var reset: Button
    private var busy = false
    private lateinit var live: Button
    private var monitor: AlertDialog? = null
    private var monitoring = false
    private var until = 0L
    private val pulse = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val gps = ReportLink.gps?.invoke()
            val trace = unit.trace ?: return
            trace.tick(now, gps)
            if (monitoring) {
                if (now >= until) { monitor?.dismiss(); return }
                monitor?.setTitle("Live   •   ${(until-now+999)/1000}s   •   Phone ${gps ?: "—"} km/h")
                monitor?.setMessage(trace.summary(now))
            }
            handler.postDelayed(this, 250)
        }
    }
    private fun startTrace() {
        val now = SystemClock.elapsedRealtime()
        unit.trace = Trace(now)
        until = now + 120000
        handler.removeCallbacks(pulse)
        handler.post(pulse)
    }
    private fun stopTrace() {
        handler.removeCallbacks(pulse)
        unit.trace = null
    }
    private fun showLive() {
        monitoring = true
        startTrace()
        monitor = AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Live • up to two minutes")
            .setMessage("Waiting for sensor events…")
            .setPositiveButton("Stop & save", null).show().also { dialog ->
                dialog.setOnDismissListener {
                    if (monitoring) finishLive()
                }
            }
    }
    private fun finishLive() {
        monitoring = false
        saved.edit().putString("live", unit.trace?.report(SystemClock.elapsedRealtime())).apply()
        stopTrace()
        monitor = null
        Toast.makeText(this, "Live trace saved in Report", Toast.LENGTH_SHORT).show()
    }

    private fun label(size: Int, color: String) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(Color.parseColor(color))
    }

    private fun button(name: String, action: () -> Unit) = Button(this).apply {
        text = name
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(18).toFloat())
        setOnClickListener { action() }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(8), px(16), px(8))
            setBackgroundColor(Color.rgb(4, 12, 24))
        }
        val top = LinearLayout(this)
        top.addView(label(21, "#61C9FF").apply { text = "CIVIC   /   VEHICLE DISCOVERY" }, LinearLayout.LayoutParams(0,-1,1f))
        top.addView(button("Exit") { finish() }, px(106), -1)
        body.addView(top,-1,px(56))
        val tools = LinearLayout(this)
        choose = button("Choose test") { select() }
        reset = button("Restart") { stopTrace(); holds.clear(); render() }
        report = button("Report") { showReport() }
        live = button("Live") { showLive() }
        listOf(choose, reset, live, report).forEach { tools.addView(it, LinearLayout.LayoutParams(0,-1,1f)) }
        body.addView(tools,-1,px(60))
        prompt = label(23, "#FFFFFF")
        body.addView(prompt,-1,px(82))
        info = label(17, "#B9D4EA")
        val scroll = ScrollView(this).apply { addView(info) }
        body.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        capture = button("Capture") { if (holds.size == 5) select() else sample() }
        body.addView(capture,-1,px(70))
        setContentView(body)
    }

    override fun onResume() {
        super.onResume()
        unit.start()
        render()
    }

    override fun onPause() {
        if (monitoring) {
            val dialog = monitor
            finishLive()
            dialog?.dismiss()
        }
        stopTrace()
        handler.removeCallbacksAndMessages(null)
        unit.stop()
        if (holds.size < 5) holds.clear()
        lock(false)
        super.onPause()
    }

    private fun lock(on: Boolean) {
        live.isEnabled = !on && unit.trace == null
        busy = on
        listOf(choose, capture, report, reset).forEach { it.isEnabled = !on }
    }

    private fun select() {
        val labels = tests.map { if (saved.contains(it)) "$it  •  recorded" else it }
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle("Parked tests")
            .setItems(labels.toTypedArray()) { _, i -> stopTrace(); index = i; holds.clear(); render() }.show()
    }

    private fun render() {
        live.isEnabled = unit.trace == null
        val name = tests[index]
        if (holds.size == 5) {
            prompt.text = "$name   /   recorded"
            info.text = saved.getString(name, "")
            capture.text = "Choose next test"
            return
        }
        val changed = holds.size % 2 == 1
        val instruction = when {
            index == 0 -> "Keep everything unchanged"
            index == 6 -> if (changed) "Switch headlights on" else "Switch headlights off"
            index >= 7 -> if (changed) "Open to the same halfway point" else "Close fully"
            changed -> "Open and hold"
            else -> "Close fully"
        }
        prompt.text = "$name     ${holds.size+1} / 5\n$instruction"
        info.text = "Parked only. Set the parking brake. Change just the selected item. " +
            "Wait for movement to stop, tap Capture and hold until the next prompt.\n\n" +
            "Keep hands clear of windows. Use a helper for the trunk or far doors. " +
            "A repeated change is a clue, not confirmation of a vehicle signal."
        capture.text = "Capture   •   ${holds.size+1} of 5"
    }

    private fun sample() {
        if (busy) return
        if (holds.isEmpty()) startTrace()
        unit.trace?.mark(SystemClock.elapsedRealtime(), "hold ${holds.size+1} starts")
        lock(true)
        capture.text = "Hold steady…"
        val frames = mutableListOf<Snapshot>()
        val collect = object : Runnable {
            override fun run() {
                frames.add(unit.snapshot())
                if (frames.size < 6) { handler.postDelayed(this, 200); return }
                holds.add(Comparison.stable(frames, unit.tolerance))
                unit.trace?.mark(SystemClock.elapsedRealtime(), "hold ${holds.size} ends")
                if (holds.size == 5) { saveResult(); stopTrace() }
                lock(false)
                render()
            }
        }
        handler.postDelayed(collect, 500)
    }

    private fun saveResult() {
        val results = Comparison.compare(holds, unit.tolerance)
        val common = holds.first().keys.filter { key -> holds.all { key in it } }
        val repeated = results.count { it.repeatable }
        val text = buildString {
            append("${common.size} stable channels across five holds. ")
            append(if (index == 0) "$repeated repeated patterns without action." else "$repeated repeatable changes.")
            append("\n")
            if (repeated == 0) append("No repeatable signal seen. Vehicle state unknown.\n")
            for (r in results) {
                val tag = when {
                    !r.repeatable -> "Variable"
                    index == 0 -> "Control noise"
                    r.id.startsWith("screen_") || r.id == "display_night_mode" -> "Display clue"
                    else -> "Candidate"
                }
                append("$tag  ${r.id}: ${r.values.joinToString(" / ")}\n")
            }
            append("Stable channels: ${common.joinToString().ifEmpty { "none" }}")
        }
        val trace = unit.trace?.report(SystemClock.elapsedRealtime()).orEmpty()
        saved.edit().putString(tests[index], text).putString("trace-$index", trace).apply()
    }

    private fun showReport() {
        val text = buildString {
            append("Civic Discovery 2  •  ${Build.MODEL}  •  Android ${Build.VERSION.RELEASE}\n")
            append(unit.inventory())
            append("Current readings: \n")
            unit.snapshot().forEach { (id, v) -> append("$id = $v\n") }
            append("GPS provider listed: ")
            val gps = getSystemService(LOCATION_SERVICE) as? android.location.LocationManager
            append(runCatching { gps?.allProviders?.contains("gps") }.getOrNull()?.toString() ?: "unknown")
            append("\nAndroid Auto hardware: not queried by this head-unit test.\n")
            append("Rest / changed / rest / changed / rest. Correlations only.\n")
            saved.getString("live", null)?.let { append("\nLast live recording\n$it\n") }
            for ((i, test) in tests.withIndex()) if (saved.contains(test)) {
                append("\n$test\n${saved.getString(test,"")}\n${saved.getString("trace-$i","")}\n")
            }
            if (!saved.contains("live") && tests.none { saved.contains(it) }) append("\nNo completed tests.")
        }
        val display = label(16, "#DCEBFF").apply { this.text = text; setPadding(px(16),0,px(16),0) }
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Report  " + ReportLink.status)
            .apply {
                ReportLink.send?.let { send ->
                    setNegativeButton("Send to phone") { _, _ ->
                        Toast.makeText(this@DiscoveryActivity, send(text), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setView(ScrollView(this).apply { addView(display) })
            .setPositiveButton("Close",null)
            .setNeutralButton("Save TXT") { _, _ ->
                val message = runCatching {
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    val file = File(dir, "CivicDiscovery-${System.currentTimeMillis()}.txt")
                    file.writeText(text)
                    "Saved ${file.absolutePath}"
                }.getOrDefault("Save failed. Photograph the report instead.")
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }.show()
    }
}
