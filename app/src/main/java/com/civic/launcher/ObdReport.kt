package com.civic.launcher

import java.util.Locale

/** ELM echo off, headers off. Never join a short line to another ECU's reply. */
object ObdReport {
    fun response(raw: String, command: String, count: Int): IntArray? {
        val prefix = "41" + command.takeLast(2)
        for (line in raw.lineSequence()) {
            val s = line.replace(" ", "").trim().uppercase(Locale.US)
            if (!s.startsWith(prefix) || s.length < 4 + count * 2) continue
            val data = s.substring(4, 4 + count * 2)
            if (!data.all { it in '0'..'9' || it in 'A'..'F' }) continue
            return IntArray(count) { data.substring(it * 2, it * 2 + 2).toInt(16) }
        }
        return null
    }

    fun describe(d: CarData): String {
        if (d.state == "OBD Simulator") return "Simulator active. Turn it off for real sensor readings."
        if (d.state != "OBD connected" && d.state != "Adapter only") return d.state
        fun reading(name: String, value: Float, unit: String) =
            name + "   " + if (value.isNaN()) "—" else "%.2f %s".format(Locale.US, value, unit)
        return listOf(
            d.state + "   •   " + d.protocol,
            "Latest poll • — means no valid reply",
            reading("0C  Engine", d.rpm, "rpm"),
            reading("0D  Speed", d.speedKmh, "km/h"),
            reading("05  Coolant", d.coolantC, "°C"),
            reading("0F  Intake air", d.intakeC, "°C"),
            reading("04  Engine load", d.load, "%"),
            reading("11  Throttle", d.throttle, "%"),
            reading("2F  Fuel level", d.fuel, "%"),
            reading("0B  Manifold pressure", d.mapKpa, "kPa"),
            reading("33  Barometric pressure", d.baroKpa, "kPa"),
            reading("10  Airflow", d.mafGs, "g/s"),
            reading("ATRV  Adapter supply", d.volts, "V")
        ).joinToString("\n")
    }
}
