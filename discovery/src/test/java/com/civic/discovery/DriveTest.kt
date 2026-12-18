package com.civic.discovery

import com.civic.shared.*
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class DriveTest {
    @Test fun navigationModes() {
        val state = DashboardState()
        state.playback(true,true,0)
        for (mode in NavMode.values()) {
            state.guidance(true,mode)
            val dash = state.layout(0)
            assertEquals(mode == NavMode.MINIMAL,dash.banner)
            assertEquals(mode == NavMode.EXPANDED,dash.stacked)
            state.open(Panel.MAPS)
            assertFalse(state.layout(0).banner)
            assertEquals(mode != NavMode.PHONE,state.layout(0).maps)
            state.guidance(false,mode)
            assertEquals(Dashboard(null,false,true),state.layout(0))
        }
    }
    @Test fun maneuvers() {
        assertEquals("←",Maneuver.icon("0.2 mi • Turn left onto Main"))
        assertEquals("↗",Maneuver.icon("Keep right"))
        assertEquals("",Maneuver.icon("Right Lane Road"))
        assertEquals("",Maneuver.icon("Rerouting"))
    }
    @Test fun noStationaryTrip() {
        val t = TripMeter()
        t.sample(0,0f)
        t.sample(5000,2f)
        assertFalse(t.parked(5000))
        assertEquals(-1L,t.started)
    }
    @Test fun ignoreGaps() {
        val t = TripMeter()
        t.sample(0,36f)
        t.sample(1000,36f)
        t.sample(11000,36f)
        t.sample(12000,null)
        t.sample(13000,36f)
        assertEquals(10.0,t.metres,.001)
        t.motion(Float.NaN)
        t.motion(.4f)
        assertEquals(.4f,t.peakG,.001f)
    }
    @Test fun parkingNeedsFreshStop() {
        val t = TripMeter()
        t.sample(1000,20f)
        for (ms in 2000L..7000L step 1000L) t.sample(ms,0f)
        assertTrue(t.parked(7001))
        assertFalse(t.parked(12000))
        t.gap()
        assertFalse(t.parked(7001))
    }
    @Test fun frames() {
        val out = ByteArrayOutputStream()
        val first = DriveInfo("Trip","Weather","OsmAnd")
        first.write(DataOutputStream(out))
        DriveInfo().write(DataOutputStream(out))
        val input = DataInputStream(ByteArrayInputStream(out.toByteArray()))
        assertEquals(first,DriveInfo.read(input))
        assertEquals(DriveInfo(),DriveInfo.read(input))
        assertEquals(-1,input.read())
    }
    @Test fun previewStates() {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        PreviewFrame.write(out,null)
        PreviewFrame.write(out,byteArrayOf())
        PreviewFrame.write(out,byteArrayOf(1,2,3))
        val input = DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertNull(PreviewFrame.read(input))
        assertTrue(PreviewFrame.read(input)!!.isEmpty())
        assertArrayEquals(byteArrayOf(1,2,3),PreviewFrame.read(input))
        assertEquals(-1,input.read())
    }
    @Test(expected=IOException::class) fun rejectBadImage() {
        PreviewFrame.read(DataInputStream(ByteArrayInputStream(byteArrayOf(1,0,0,0))))
    }
}
