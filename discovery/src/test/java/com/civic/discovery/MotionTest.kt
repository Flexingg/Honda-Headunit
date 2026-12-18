package com.civic.discovery

import com.civic.shared.Motion
import org.junit.Assert.*
import org.junit.Test

class MotionTest {
    @Test fun rates() {
        for (v in listOf(null,Float.NaN,Float.POSITIVE_INFINITY,-1f,0f,2.9f))
            assertEquals(0f,Motion.degreesPerSecond(v),0f)
        assertTrue(Motion.degreesPerSecond(5f) in 1f..100f)
        assertTrue(Motion.degreesPerSecond(80f) in 101f..255f)
    }
}
