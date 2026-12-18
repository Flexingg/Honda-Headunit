package com.civic.discovery

import com.civic.shared.*
import org.junit.Assert.*
import org.junit.Test

class DashboardTest {
    private val state = DashboardState()
    @Test fun combinations() {
        for (maps in listOf(false,true)) for (music in listOf(false,true)) {
            state.guidance(maps)
            state.playback(music,music,0)
            val layout = state.layout(0)
            assertTrue(layout.car)
            assertEquals(maps || music, layout.side)
            assertEquals(maps && music, layout.stacked)
            assertEquals(maps, layout.maps)
            assertEquals(music, layout.music)
        }
    }

    @Test fun backRestoresLiveLayout() {
        state.guidance(true)
        state.playback(true,true,0)
        for (panel in Panel.values()) {
            state.open(panel)
            val layout = state.layout(0)
            assertEquals(panel == Panel.CAR, layout.car)
            assertEquals(panel == Panel.MAPS, layout.maps)
            assertEquals(panel == Panel.MUSIC, layout.music)
            state.open(null)
            assertTrue(state.layout(0).stacked)
        }
        state.open(Panel.CAR)
        state.guidance(false)
        assertEquals(Panel.CAR, state.layout(0).focus)
        state.open(null)
        assertEquals(Dashboard(null,false,true), state.layout(0))
    }

    @Test fun sourceEndsWhileExpanded() {
        state.guidance(true)
        state.playback(true,true,0)
        state.open(Panel.MUSIC)
        state.playback(false,false,100)
        assertEquals(Dashboard(null,true,false),state.layout(100))
        state.open(Panel.MAPS)
        state.guidance(false)
        assertEquals(Dashboard(null,false,false),state.layout(100))
    }

    @Test fun pauseDoesNotLingerForever() {
        state.playback(false,true,0)
        assertFalse(state.layout(0).music)
        state.playback(true,true,100)
        state.playback(false,true,200)
        state.playback(false,true,30000)
        assertTrue(state.layout(30199).music)
        assertFalse(state.layout(30200).music)
        state.open(Panel.MUSIC)
        assertTrue(state.layout(40200).music)
        state.open(null)
        assertFalse(state.layout(40200).music)
    }

    @Test fun resumeCancelsExpiry() {
        state.playback(true,true,0)
        state.playback(false,true,100)
        state.playback(true,true,200)
        assertTrue(state.layout(50000).music)
        assertEquals(0L,state.remaining(50000))
    }
}
