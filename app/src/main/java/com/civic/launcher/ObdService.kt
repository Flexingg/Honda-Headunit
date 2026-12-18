package com.civic.launcher

import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sin

/** Live values, all metric internally (except boostPsi). NaN = unknown. */
data class CarData(
    val state: String = "OBD offline",
    val protocol: String = "",
    val mapKpa: Float = Float.NaN,
    val baroKpa: Float = Float.NaN,
    val mafGs: Float = Float.NaN,
    val speedKmh: Float = Float.NaN,
    val rpm: Float = Float.NaN,
    val coolantC: Float = Float.NaN,
    val intakeC: Float = Float.NaN,
    val throttle: Float = Float.NaN,
    val load: Float = Float.NaN,
    val fuel: Float = Float.NaN,
    val volts: Float = Float.NaN,
    val boostPsi: Float = Float.NaN,
    val instMpg: Float = Float.NaN,
    val avgMpg: Float = Float.NaN,
    val tripKm: Float = 0f,
    val tripSec: Long = 0L,
    val maxSpeedKmh: Float = 0f,
    val avgSpeedKmh: Float = Float.NaN,
    val dtcs: List<String> = emptyList(),
    val dtcMessage: String = "",
    val alerts: List<String> = emptyList()
)

object CarBus {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<(CarData) -> Unit>()
    @Volatile var data = CarData(); private set

    // Thread-safe action flags polled by ObdService loop
    internal val resetTripFlag = AtomicBoolean(false)
    internal val readDtcsFlag = AtomicBoolean(false)
    internal val clearDtcsFlag = AtomicBoolean(false)

    fun post(d: CarData) { data = d; main.post { listeners.forEach { it(d) } } }
    fun add(l: (CarData) -> Unit) { listeners += l; l(data) }
    fun remove(l: (CarData) -> Unit) { listeners -= l }

    fun resetTrip() { resetTripFlag.set(true) }
    fun requestReadDtcs() { readDtcsFlag.set(true) }
    fun requestClearDtcs() { clearDtcsFlag.set(true) }

    fun speed(c: Context, d: CarData) = speedValue(c, d.speedKmh)
    fun speedValue(c: Context, kmh: Float) = if (kmh.isNaN()) "--"
        else if (Prefs.imperial(c)) "%.0f".format(kmh * 0.621371f) else "%.0f".format(kmh)
    fun speedUnit(c: Context) = if (Prefs.imperial(c)) "mph" else "km/h"
    fun temp(c: Context, v: Float) = if (v.isNaN()) "--"
        else if (Prefs.imperial(c)) "%.0f°F".format(v * 9 / 5 + 32) else "%.0f°C".format(v)

    fun distance(c: Context, km: Float): String =
        if (Prefs.imperial(c)) "%.1f mi".format(km * 0.621371f) else "%.1f km".format(km)

    fun economy(c: Context, mpg: Float): String {
        if (mpg.isNaN() || mpg <= 0f) return "--"
        return if (Prefs.imperial(c)) "%.1f mpg".format(mpg.coerceAtMost(99.9f))
        else "%.1f L/100".format((235.2146f / mpg).coerceIn(0.1f, 99.9f))
    }

    fun boost(psi: Float): String {
        if (psi.isNaN()) return "--"
        val sign = if (psi > 0.05f) "+" else ""
        return "$sign%.1f".format(psi)
    }

    fun duration(sec: Long): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun computeAlerts(d: CarData): List<String> {
        val out = ArrayList<String>(4)
        if (!d.coolantC.isNaN() && d.coolantC >= 105f) out += "COOLANT HIGH"
        if (!d.volts.isNaN() && d.volts > 1f && d.volts < 12.2f) out += "LOW BATTERY"
        if (!d.fuel.isNaN() && d.fuel < 15f) out += "LOW FUEL"
        if (d.dtcs.isNotEmpty()) out += "CHECK ENGINE (${d.dtcs.size})"
        return out
    }

    fun describeDtc(code: String): String = DTC_DICT[code.uppercase(Locale.US)] ?: "Diagnostic trouble code"

    /** Decode ELM327 Mode 03 response bytes into standard OBD-II DTC strings (e.g. P0420). */
    fun parseDtcs(raw: String): List<String> {
        val clean = raw.replace(" ", "").uppercase(Locale.US)
        if (clean.contains("NODATA") || clean.isBlank()) return emptyList()
        val idx = clean.indexOf("43")
        if (idx < 0) return emptyList()
        val hex = clean.substring(idx + 2).filter { it in '0'..'9' || it in 'A'..'F' }
        val prefixes = charArrayOf('P', 'C', 'B', 'U')
        val out = LinkedHashSet<String>()
        var i = 0
        while (i + 4 <= hex.length) {
            val chunk = hex.substring(i, i + 4)
            i += 4
            if (chunk == "0000") continue
            val firstNibble = chunk[0].digitToIntOrNull(16) ?: continue
            val prefix = prefixes[(firstNibble shr 2) and 0x3]
            val secondDigit = firstNibble and 0x3
            out += "$prefix$secondDigit${chunk.substring(1)}"
        }
        return out.toList()
    }

    private val DTC_DICT = mapOf(
        "P0101" to "MAF sensor range/performance",
        "P0102" to "MAF sensor circuit low",
        "P0106" to "MAP/Baro sensor range/performance",
        "P0113" to "Intake air temp sensor circuit high",
        "P0118" to "Engine coolant temp sensor high",
        "P0128" to "Coolant thermostat below regulating temp",
        "P0131" to "O2 sensor circuit low (Bank 1 Sensor 1)",
        "P0134" to "O2 sensor no activity (Bank 1 Sensor 1)",
        "P0171" to "System too lean (Bank 1)",
        "P0172" to "System too rich (Bank 1)",
        "P0234" to "Turbocharger overboost condition",
        "P0299" to "Turbocharger underboost condition",
        "P0300" to "Random/multiple cylinder misfire",
        "P0301" to "Cylinder 1 misfire detected",
        "P0302" to "Cylinder 2 misfire detected",
        "P0303" to "Cylinder 3 misfire detected",
        "P0304" to "Cylinder 4 misfire detected",
        "P0325" to "Knock sensor 1 circuit malfunction",
        "P0335" to "Crankshaft position sensor A circuit",
        "P0340" to "Camshaft position sensor A circuit",
        "P0401" to "EGR flow insufficient",
        "P0420" to "Catalyst system efficiency below threshold",
        "P0442" to "EVAP small leak detected",
        "P0455" to "EVAP large leak detected",
        "P0456" to "EVAP very small leak detected",
        "P0505" to "Idle air control system",
        "P0562" to "System voltage low",
        "P0700" to "Transmission control system malfunction",
        "U0100" to "Lost comm with ECM/PCM"
    )
}

/**
 * ELM327 over Bluetooth SPP + Trip Computer + DTCs + Simulator mode.
 * One background thread, polls fast PIDs every loop and slow ones every 10th loop.
 * Reconnects automatically (car start / adapter sleep).
 */
class ObdService : Service() {
    @Volatile private var running = true
    @Volatile private var socket: BluetoothSocket? = null

    // Trip accumulators (in-memory for current drive session)
    private var tripStartMs = 0L
    private var lastSampleMs = 0L
    private var tripKm = 0.0
    private var tripFuelL = 0.0
    private var maxSpeedKmh = 0f

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onCreate() {
        resetTripAccumulators()
        Thread({ loop() }, "obd").apply { priority = Thread.MIN_PRIORITY; start() }
    }

    override fun onDestroy() {
        running = false
        runCatching { socket?.close() }
        CarBus.clearDtcsFlag.set(false)
        CarBus.readDtcsFlag.set(false)
        CarBus.post(CarData())
        super.onDestroy()
    }

    // A stopped connection must never overwrite the next session.
    private val ui = Handler(Looper.getMainLooper())
    private fun publish(d: CarData) {
        ui.post { if (running) CarBus.post(d) }
    }

    private fun resetTripAccumulators() {
        val now = SystemClock.uptimeMillis()
        tripStartMs = now
        lastSampleMs = now
        tripKm = 0.0
        tripFuelL = 0.0
        maxSpeedKmh = 0f
    }

    private fun loop() {
        while (running) {
            if (Prefs.obdSim(this)) {
                runSimulator()
                continue
            }
            if (Prefs.obdPaused(this)) {
                publish(CarData(state = "Paused for Torque"))
                return
            }
            try { session() } catch (t: Throwable) {
                publish(CarData(state = "OBD: ${t.message ?: "disconnected"}"))
            }
            runCatching { socket?.close() }
            sleepQuiet(5000)
        }
    }

    private fun session() {
        val bt = BluetoothAdapter.getDefaultAdapter() ?: throw Exception("no bluetooth")
        if (!bt.isEnabled) throw Exception("bluetooth off")
        val mac = Prefs.obdMac(this)
        val dev = (if (mac != null) bt.getRemoteDevice(mac) else
            bt.bondedDevices.firstOrNull { (it.name ?: "").contains("OBD", true) || (it.name ?: "").contains("ELM", true) })
            ?: throw Exception("pair an adapter in Settings")
        publish(CarData(state = "Connecting ${dev.name}…"))
        bt.cancelDiscovery()
        val s = dev.createInsecureRfcommSocketToServiceRecord(SPP)
        socket = s
        if (!running) { s.close(); return }
        s.connect()
        publish(CarData(state = "Checking adapter…"))
        val inp = s.inputStream; val out = s.outputStream
        listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0").forEach { cmd(inp, out, it) }
        cmd(inp, out, "0100") // allow protocol auto-detection
        val protocol = cmd(inp, out, "ATDP").take(48)
        var d = CarData(state = "Adapter only", protocol = protocol)
        var tick = 0
        lastSampleMs = SystemClock.uptimeMillis()

        while (running && !Prefs.obdSim(this)) {
            if (CarBus.resetTripFlag.getAndSet(false)) {
                resetTripAccumulators()
            }
            if (CarBus.readDtcsFlag.getAndSet(false)) {
                val raw = runCatching { cmd(inp, out, "03") }.getOrDefault("")
                val codes = CarBus.parseDtcs(raw)
                val msg = if (codes.isEmpty()) "No trouble codes found" else "${codes.size} code(s) active"
                d = d.copy(dtcs = codes, dtcMessage = msg)
            }
            if (CarBus.clearDtcsFlag.getAndSet(false)) {
                runCatching { cmd(inp, out, "04") }
                val raw = runCatching { cmd(inp, out, "03") }.getOrDefault("")
                val codes = CarBus.parseDtcs(raw)
                val msg = if (codes.isEmpty()) "Trouble codes cleared" else "Cleared; ${codes.size} still present"
                d = d.copy(dtcs = codes, dtcMessage = msg)
            }

            val spd = pid(inp, out, "010D") { it[0].toFloat() } ?: Float.NaN
            val rpm = pid(inp, out, "010C") { (it[0] * 256 + it[1]) / 4f } ?: Float.NaN
            val thr = pid(inp, out, "0111") { it[0] * 100f / 255f } ?: Float.NaN
            val mapKpa = pid(inp, out, "010B") { it[0].toFloat() }
            val mafGs = pid(inp, out, "0110") { (it[0] * 256 + it[1]) / 100f }

            d = d.copy(speedKmh = spd, rpm = rpm, throttle = thr,
                mapKpa = mapKpa ?: Float.NaN, mafGs = mafGs ?: Float.NaN)

            if (tick % 10 == 0) {
                val newBaro = pid(inp, out, "0133") { it[0].toFloat() }
                d = d.copy(
                    baroKpa = newBaro?.takeIf { it in 60f..110f } ?: Float.NaN,
                    coolantC = pid(inp, out, "0105") { it[0] - 40f } ?: Float.NaN,
                    intakeC = pid(inp, out, "010F") { it[0] - 40f } ?: Float.NaN,
                    load = pid(inp, out, "0104") { it[0] * 100f / 255f } ?: Float.NaN,
                    fuel = pid(inp, out, "012F") { it[0] * 100f / 255f } ?: Float.NaN,
                    volts = cmd(inp, out, "ATRV").replace("V", "").trim().toFloatOrNull() ?: Float.NaN
                )
            }

            val valid = listOf(spd, rpm, thr, d.mapKpa, d.mafGs, d.coolantC, d.intakeC,
                d.load, d.fuel, d.baroKpa).any { !it.isNaN() }
            d = d.copy(state = if (valid) "OBD connected" else "Adapter only",
                boostPsi = (d.mapKpa - d.baroKpa) * 0.145038f)
            d = updateTripAndAlerts(d, mafGs)
            publish(d)
            tick++
            sleepQuiet(150)
        }
    }

    /** Realistic synthetic drive cycle so gauges, HUD, trip computer, and DTC UI work off-car. */
    private fun runSimulator() {
        var d = CarData(state = "OBD Simulator")
        var t = 0.0
        var simFuel = 68f
        lastSampleMs = SystemClock.uptimeMillis()

        while (running && Prefs.obdSim(this)) {
            if (CarBus.resetTripFlag.getAndSet(false)) {
                resetTripAccumulators()
            }
            if (CarBus.readDtcsFlag.getAndSet(false)) {
                val sample = listOf("P0420", "P0171")
                d = d.copy(dtcs = sample, dtcMessage = "Simulated: ${sample.size} code(s) active")
            }
            if (CarBus.clearDtcsFlag.getAndSet(false)) {
                d = d.copy(dtcs = emptyList(), dtcMessage = "Simulated: trouble codes cleared")
            }

            // Smooth 24-second highway/spirited drive cycle
            val phase = (t % 24.0)
            val targetSpeed = when {
                phase < 3.0 -> 0f
                phase < 10.0 -> ((phase - 3.0) / 7.0 * 115.0).toFloat()
                phase < 18.0 -> (105.0 + 12.0 * sin((phase - 10.0) * 0.9)).toFloat()
                else -> ((24.0 - phase) / 6.0 * 105.0).toFloat()
            }.coerceAtLeast(0f)

            val gear = when {
                targetSpeed < 24f -> 1
                targetSpeed < 48f -> 2
                targetSpeed < 74f -> 3
                targetSpeed < 100f -> 4
                else -> 5
            }
            val gearRatio = floatArrayOf(0f, 175f, 105f, 72f, 52f, 38f)[gear]
            val rpm = if (targetSpeed < 1f) 760f + (sin(t * 5.0) * 18.0).toFloat()
                else (950f + targetSpeed * gearRatio).coerceIn(1100f, 6400f)

            val accel = if (phase in 3.0..10.0) 1f else if (phase >= 18.0) -0.5f else 0.25f
            val throttle = when {
                targetSpeed < 1f -> 11f
                accel > 0.5f -> (55f + 25f * sin(t * 1.4).toFloat()).coerceIn(20f, 92f)
                accel < 0f -> 8f
                else -> (24f + 8f * sin(t * 0.8).toFloat()).coerceIn(12f, 45f)
            }
            val boostPsi = when {
                throttle > 50f -> ((throttle - 40f) * 0.32f).coerceIn(0f, 16.5f)
                accel < 0f -> -9.5f
                else -> (-6.5f + throttle * 0.14f).coerceIn(-10f, 4f)
            }
            val load = (throttle * 0.85f + (rpm / 6500f) * 20f).coerceIn(14f, 98f)
            val coolant = (86f + 4f * sin(t * 0.08).toFloat()).coerceIn(82f, 92f)
            val intake = (28f + 5f * sin(t * 0.12).toFloat()).coerceIn(22f, 38f)
            val volts = 14.1f + (sin(t * 0.5) * 0.15f).toFloat()
            val mafGs = (2.6f + (rpm / 1000f) * (load / 100f) * 11.5f).coerceIn(2.2f, 120f)
            simFuel = (simFuel - 0.0008f).coerceAtLeast(12f)

            d = d.copy(
                state = "OBD Simulator",
                speedKmh = targetSpeed,
                rpm = rpm,
                throttle = throttle,
                boostPsi = boostPsi,
                coolantC = coolant,
                intakeC = intake,
                load = load,
                fuel = simFuel,
                volts = volts
            )
            d = updateTripAndAlerts(d, mafGs)
            publish(d)
            t += 0.2
            sleepQuiet(200)
        }
    }

    private fun updateTripAndAlerts(d: CarData, mafGs: Float?): CarData {
        val now = SystemClock.uptimeMillis()
        val dtSec = ((now - lastSampleMs).coerceIn(0L, 5000L)) / 1000.0
        lastSampleMs = now

        val spd = if (d.speedKmh.isNaN()) 0f else d.speedKmh
        if (spd > maxSpeedKmh) maxSpeedKmh = spd
        if (dtSec > 0.0 && spd > 0.5f) {
            tripKm += spd * (dtSec / 3600.0)
        }

        // Stoichiometric gasoline fuel rate from MAF (14.7:1 AFR, 745 g/L density)
        val effMaf = mafGs ?: if (!d.rpm.isNaN() && !d.load.isNaN()) {
            ((d.rpm / 1000f) * (d.load / 100f) * 9.5f).coerceAtLeast(1.8f)
        } else null

        var instMpg = Float.NaN
        if (effMaf != null && effMaf > 0.5f && dtSec > 0.0) {
            val fuelLPerSec = effMaf / (14.7 * 745.0)
            tripFuelL += fuelLPerSec * dtSec
            if (spd >= 5f) {
                val kmPerL = (spd / 3600.0) / fuelLPerSec
                instMpg = (kmPerL * 2.352146).toFloat().coerceIn(1f, 99.9f)
            }
        }

        val elapsedSec = ((now - tripStartMs) / 1000L).coerceAtLeast(1L)
        val avgSpeed = if (tripKm > 0.01) (tripKm / (elapsedSec / 3600.0)).toFloat() else Float.NaN
        val avgMpg = if (tripKm > 0.05 && tripFuelL > 0.001) {
            ((tripKm / tripFuelL) * 2.352146).toFloat().coerceIn(1f, 99.9f)
        } else Float.NaN

        val updated = d.copy(
            instMpg = instMpg,
            avgMpg = avgMpg,
            tripKm = tripKm.toFloat(),
            tripSec = elapsedSec,
            maxSpeedKmh = maxSpeedKmh,
            avgSpeedKmh = avgSpeed
        )
        return updated.copy(alerts = CarBus.computeAlerts(updated))
    }

    private fun sleepQuiet(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) {}
    }

    private inline fun pid(i: InputStream, o: OutputStream, c: String, f: (IntArray) -> Float): Float? {
        val size = if (c == "010C" || c == "0110") 2 else 1
        val bytes = ObdReport.response(cmd(i, o, c), c, size) ?: return null
        return f(bytes)
    }

    private fun cmd(i: InputStream, o: OutputStream, c: String): String {
        if (!running) throw InterruptedException()
        o.write((c + "\r").toByteArray()); o.flush()
        val sb = StringBuilder()
        val deadline = SystemClock.uptimeMillis() + (if (c == "0100") 12000L else CMD_TIMEOUT_MS)
        while (running) {
            if (SystemClock.uptimeMillis() > deadline || sb.length > 4096) throw Exception("timeout: $c")
            if (i.available() == 0) {
                Thread.sleep(15)
                continue
            }
            val b = i.read(); if (b < 0) throw Exception("socket closed")
            if (b.toChar() == '>') break
            sb.append(b.toChar())
        }
        val reply = sb.toString().replace("SEARCHING...", "").trim()
        return if (c.startsWith("01")) reply else reply.replace("\r", "").replace("\n", "")
    }

    companion object {
        private const val CMD_TIMEOUT_MS = 3000L
        private val SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        fun restart(c: Context) {
            c.stopService(Intent(c, ObdService::class.java))
            c.startService(Intent(c, ObdService::class.java))
        }
    }
}
