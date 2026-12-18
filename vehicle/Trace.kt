package com.civic.discovery

/** Bounded event trace for MY16ADA. One event may contain several unverified fields. */
class Trace(private val start: Long) {
    private class Field(val first: Float, var lastAt: Long) {
        var low = first
        var high = first
        var last = first
        var changed = -10000L
        var flips = 0
        var count = 0
    }
    private val fields = linkedMapOf<String, Field>()
    private val counts = mutableMapOf<Int, Int>()
    private val history = StringBuilder()
    private val pairs = StringBuilder()
    private val marks = StringBuilder()
    private var lastPair = -1000L
    private var truncated = false

    fun mark(now: Long, label: String) { marks.append("${now-start} $label\n") }

    fun event(now: Long, type: Int, values: FloatArray) {
        if (type != 65536 && type != 65537 && type != 65541) return
        counts[type] = (counts[type] ?: 0) + 1
        values.forEachIndexed { i, value ->
            if (!value.isFinite()) return@forEachIndexed
            val key = "$type[$i]"
            val f = fields.getOrPut(key) { Field(value, now) }
            f.count++
            f.lastAt = now
            if (f.last != value) {
                f.low = minOf(value, f.low)
                f.high = maxOf(value, f.high)
                f.last = value
                f.changed = now
                f.flips++
                if (history.length < 6000) history.append("${now-start} $key $value\n")
                else truncated = true
            }
        }
    }

    fun tick(now: Long, gps: Float?) {
        val ms = now - start
        if (ms - lastPair < 1000 || pairs.length >= 4200) return
        lastPair = ms
        val pulse = fields["65536[0]"]
        val raw = pulse?.takeIf { now - it.lastAt <= 1500 }?.last
        pairs.append("$ms ${raw ?: "-"} ${gps ?: "-"}\n")
    }

    fun summary(now: Long) = buildString {
        for (type in listOf(65537, 65536, 65541)) {
            val name = when (type) { 65537 -> "Signal"; 65536 -> "Pulse"; else -> "GPS accuracy" }
            append("$name $type   •   ${counts[type] ?: 0} events\n")
            for ((id, f) in fields) if (id.startsWith("$type[")) {
                val age = now - f.lastAt
                val flag = when {
                    age > 2000 -> "quiet ${age/1000}s"
                    now - f.changed < 1200 -> "CHANGED"
                    f.flips == 0 -> "constant"
                    else -> ""
                }
                append("$id  ${f.last}   min ${f.low}   max ${f.high}   changes ${f.flips}  $flag\n")
            }
        }
    }

    fun report(now: Long) = buildString {
        append("Elapsed ${now-start} ms. Raw fields, unknown units. Quiet may mean on-change.\n")
        append(summary(now))
        append("Markers (ms)\n$marks")
        append("Transitions (ms field value)\n$history")
        if (truncated) append("Transition log capped. Counts cover full recording.\n")
        append("First paired samples: ms pulse[0] phone_km/h (approximate receipt time)\n$pairs")
    }
}
