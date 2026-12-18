package com.civic.discovery

import com.civic.shared.*
import org.junit.Test
import org.junit.Assert.*
import java.io.*

class LiveTest {
    @Test fun briefPulseSurvives() {
        val trace = Trace(10)
        trace.event(12,65537,floatArrayOf(0f))
        trace.event(15,65537,floatArrayOf(1f))
        trace.event(18,65537,floatArrayOf(0f))
        val text = trace.report(3000)
        assertTrue(text.contains("5 65537[0] 1.0"))
        assertTrue(text.contains("changes 2"))
        assertTrue(text.contains("quiet"))
    }
    @Test fun refusesStalePulse() {
        val trace = Trace(0)
        trace.event(12,65536,floatArrayOf(8f))
        trace.tick(100, 12f)
        trace.tick(3000, null)
        assertTrue(trace.report(3000).contains("100 8.0 12.0\n3000 - -"))
    }
    @Test fun partialAndFullChunks() {
        for (size in listOf(1,4096,4097,Transfer.MAX)) {
            val original = ByteArray(size) { it.toByte() }
            val sender = Transfer(original)
            val receiver = Transfer.Reader()
            while (!sender.complete) {
                val out = ByteArrayOutputStream()
                sender.write(DataOutputStream(out))
                val result = receiver.read(DataInputStream(ByteArrayInputStream(out.toByteArray())))
                if (!sender.complete) assertNull(result) else assertArrayEquals(original, result)
            }
        }
    }
    @Test(expected = IOException::class) fun invalidSize() {
        Transfer.Reader().read(DataInputStream(ByteArrayInputStream(byteArrayOf(1,0,0,0))))
    }
    @Test(expected = IOException::class) fun outOfSequence() {
        Transfer.Reader().read(DataInputStream(ByteArrayInputStream(byteArrayOf(0,0,0,8,0,0,0,4))))
    }
    @Test fun position() {
        assertEquals(5500L, PlaybackTime.estimate(5000,10000,500,1f))
        assertEquals(5000L, PlaybackTime.estimate(5000,10000,500,0f))
        assertEquals(10000L, PlaybackTime.estimate(9999,10000,500,1f))
        assertEquals(-1L, PlaybackTime.estimate(-1,10000,500,1f))
    }
}
