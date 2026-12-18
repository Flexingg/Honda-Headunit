package com.civic.discovery

import org.junit.Assert.*
import org.junit.Test

class ComparisonTest {
    private fun run(vararg v: Int) = Comparison.compare(v.map { mapOf("x" to it.toFloat()) }, emptyMap())
    @Test fun digitalAndInverted() {
        assertTrue(run(0,1,0,1,0).single().repeatable)
        assertTrue(run(1,0,1,0,1).single().repeatable)
    }
    @Test fun rejectsDriftAndFailedReturn() {
        assertFalse(run(1,2,3,4,5).single().repeatable)
        assertFalse(run(0,1,0,1,1).single().repeatable)
        assertTrue(run(1,1,1,1,1).isEmpty())
    }
    @Test fun missingIsNotClosed() {
        val full = mapOf("door" to 1f)
        assertTrue(Comparison.compare(listOf(emptyMap(), full, emptyMap(), full, emptyMap()), emptyMap()).isEmpty())
        assertTrue(Comparison.stable(listOf(full, emptyMap()), emptyMap()).isEmpty())
    }
    @Test fun rejectsNoise() {
        assertTrue(Comparison.stable(listOf(mapOf("x" to Float.NaN)), emptyMap()).isEmpty())
        assertTrue(Comparison.stable(listOf(mapOf("x" to 2f), mapOf("x" to 4f)), mapOf("x" to 1f)).isEmpty())
    }
    @Test fun allowsSmallVariation() {
        val holds = listOf(1f,50f,2f,49f,1f).map { mapOf("x" to it) }
        assertTrue(Comparison.compare(holds, mapOf("x" to 1f)).single().repeatable)
    }
}
