package com.civic.shared

import java.io.*

/** One bounded chunk per Bluetooth exchange. Completion is acknowledged after phone storage. */
class Transfer(private val bytes: ByteArray) {
    companion object {
        const val MAX = 262144
        const val BLOCK = 4096
    }
    init { require(bytes.size in 1..MAX) }
    private var sent = 0
    val complete get() = sent == bytes.size
    fun write(out: DataOutputStream) {
        val size = minOf(BLOCK, bytes.size - sent)
        out.writeInt(bytes.size)
        out.writeInt(sent)
        out.write(bytes, sent, size)
        sent += size
    }

    class Reader {
        private var bytes = ByteArray(0)
        private var received = 0
        fun read(input: DataInputStream): ByteArray? {
            val total = input.readInt()
            if (total == 0) return null
            if (total !in 1..MAX) throw IOException("Invalid size")
            val offset = input.readInt()
            if (offset == 0) { bytes = ByteArray(total); received = 0 }
            if (bytes.size != total || offset != received || offset !in 0 until total) throw IOException("Invalid chunk")
            val size = minOf(BLOCK, total - offset)
            input.readFully(bytes, offset, size)
            received += size
            return if (received == total) bytes else null
        }
    }
}

object PlaybackTime {
    fun estimate(position: Long, duration: Long, age: Long, rate: Float): Long {
        if (position < 0 || duration <= 0 || !rate.isFinite()) return -1
        return (position + (age.coerceAtLeast(0L) * rate).toLong()).coerceIn(0L, duration)
    }
}
