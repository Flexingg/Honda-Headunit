package com.civic.discovery

import com.civic.shared.*
import com.civic.shared.Metric.*
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    @Test fun supportedPages() {
        assertEquals(setOf(1,12,32),Metric.supported("0100\r41 00 80 10 00 00\r410000000001>",0))
        assertEquals(setOf(47),Metric.supported("412000020000",32))
        assertNull(Metric.supported("NO DATA",0))
    }
    @Test fun values() {
        assertEquals(1726,RPM.read("010C\r41 0C 1A F8\r>"))
        assertEquals(0,SPEED.read("410D00"))
        assertEquals(-5,COOLANT.read("410523"))
        assertEquals(100,THROTTLE.read("4111ff"))
        assertEquals(50,LOAD.read("410480"))
        assertEquals(14000,VOLTS.read("414236B0"))
        assertNull(RPM.read("410Caa"))
        assertNull(SPEED.read("410CAAAA"))
        assertNull(LOAD.read("NO DATA"))
    }
    @Test fun freshnessAndTransport() {
        val samples=EngineSamples()
        samples.record(RPM,1,850)
        samples.record(LOAD,300,40)
        val frame=samples.frame(3100)
        assertNull(frame[RPM])
        assertEquals(40,frame[LOAD])
        val bytes=ByteArrayOutputStream()
        frame.write(DataOutputStream(bytes))
        assertEquals(frame,EngineFrame.read(DataInputStream(bytes.toByteArray().inputStream())))
        samples.record(LOAD,3101,null)
        assertTrue(samples.frame(3102).readings.isEmpty())
    }
    @Test(expected=IOException::class) fun rejectInvalid() {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).writeInt(99999)
        EngineFrame.read(DataInputStream(bytes.toByteArray().inputStream()))
    }
}
