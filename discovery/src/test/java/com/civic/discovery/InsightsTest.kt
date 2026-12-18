package com.civic.discovery
import com.civic.shared.*
import org.junit.Assert.*
import org.junit.Test

class InsightsTest {
    @Test fun scores() {
        val s=Smoothness()
        repeat(60) { s.sample(0f,.5); s.sample(35f,Double.NaN) }
        assertNull(s.score())
        repeat(30) { s.sample(20f,.04) }
        assertEquals(100,s.score())
        repeat(30) { s.sample(40f,.5) }
        assertEquals(50,s.score())
    }
    @Test fun routine() {
        val visits=listOf(Visit("Gym",2,23), Visit("Work",2,8))
        assertNull(suggest(visits,2,8))
        assertEquals("Gym",suggest(visits+visits,2,0))
        assertEquals("Work",suggest(visits+visits,3,9))
    }
}
