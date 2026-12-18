package com.civic.discovery

import com.civic.shared.*
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class QueueTest {
    private val a = Upcoming("One","A")
    private val b = Upcoming("Two","B")
    private val items = listOf(1L to a, 2L to b, 3L to a)
    @Test fun identifiedCurrent() {
        assertEquals(listOf(a),UpNext.afterCurrent(items,2L,"",""))
        assertEquals(listOf(a),UpNext.afterCurrent(items,-1L,"Two","B"))
        assertEquals(listOf(b,a),UpNext.afterCurrent(items,1L,"",""))
    }
    @Test fun ambiguousOrStale() {
        assertTrue(UpNext.afterCurrent(items,-1L,"One","A").isEmpty())
        assertTrue(UpNext.afterCurrent(items,12L,"Two","B").isEmpty())
        assertTrue(UpNext.afterCurrent(items,3L,"One","A").isEmpty())
    }
    @Test fun framing() {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        UpNext("Live",List(20) { Upcoming("♥".repeat(130),"B") }).write(out)
        UpNext("Empty").write(out)
        val input = DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        val list = UpNext.read(input)
        assertEquals(10,list.rows.size)
        assertEquals(90,list.rows.first().title.length)
        assertEquals(UpNext("Empty"),UpNext.read(input))
        assertEquals(-1,input.read())
    }
    @Test(expected=IOException::class) fun rejectOversize() {
        UpNext.read(DataInputStream(ByteArrayInputStream(byteArrayOf(0,0,11))))
    }
}
