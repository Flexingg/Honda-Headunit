package com.civic.shared

enum class NavMode(val label: String) { MINIMAL("Minimal"), EXPANDED("Expanded"), PHONE("Phone only") }

object Maneuver {
    // Avoid inventing turns from street names like "Right Lane Road".
    private val instructions = Regex("""\b(turn(?: slightly| sharp)?|keep|bear|stay|slight|sharp|exit) (?:to the )?(left|right)\b|\b(?:make a |take a )?u[- ]turn\b|\b(?:continue|go) straight\b""",RegexOption.IGNORE_CASE)
    fun icon(prompt: String): String {
        val match = instructions.find(prompt) ?: return ""
        val dir = match.groupValues[2]
        if (dir.isBlank()) return if (match.value.contains("straight",true)) "↑" else "↶"
        val straightTurn = match.groupValues[1].equals("turn",true) || match.groupValues[1].contains("sharp",true)
        return if (dir.equals("left",true)) (if (straightTurn) "←" else "↖") else (if (straightTurn) "→" else "↗")
    }
}

class TripMeter {
    var metres = 0.0
        private set
    var started = -1L
        private set
    var peakG = 0f
        private set
    var stoppedAt = -1L
        private set
    private var last = -1L
    private var previous = 0f
    fun sample(ms: Long, kmh: Float?) {
        if (kmh == null || kmh !in 0f..400f) { gap(); return }
        if (started < 0 && kmh < 5f) return
        if (started < 0) started = ms
        val speed = if (kmh < 3f) 0f else kmh
        val dt = ms - last
        if (last >= 0 && dt in 1..4000) metres += (speed+previous)*dt/7200.0
        else stoppedAt = -1
        previous = speed
        last = ms
        if (speed > 0) stoppedAt = -1 else if (stoppedAt < 0) stoppedAt = ms
    }
    fun motion(g: Float) {
        if (started >= 0 && g in 0f..8f) peakG = maxOf(peakG,g)
    }
    fun parked(ms: Long) = stoppedAt >= 0 && ms-stoppedAt >= 5000 && ms-last in 0..4000
    fun gap() { last = -1; stoppedAt = -1 }
}

data class DriveInfo(val trip: String="", val weather: String="", val source: String="") {
    fun write(out: java.io.DataOutputStream) {
        out.writeUTF(trip.take(140))
        out.writeUTF(weather.take(140))
        out.writeUTF(source.take(32))
    }
    companion object {
        fun read(input: java.io.DataInputStream) = DriveInfo(input.readUTF().take(140),
            input.readUTF().take(140), input.readUTF().take(32))
    }
}

/** Null ends a preview. Zero bytes keeps the current picture. */
object PreviewFrame {
    const val MAX = 32768
    fun write(out: java.io.DataOutputStream, bytes: ByteArray?) {
        require(bytes == null || bytes.size <= MAX)
        out.writeInt(bytes?.size ?: -1)
        if (bytes != null) out.write(bytes)
    }
    fun read(input: java.io.DataInputStream): ByteArray? {
        val size = input.readInt()
        if (size == -1) return null
        if (size !in 0..MAX) throw java.io.IOException("Invalid preview length")
        return ByteArray(size).also { input.readFully(it) }
    }
}
