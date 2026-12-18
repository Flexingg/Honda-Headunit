package com.civic.discovery
import com.civic.shared.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*

class ExtraTest {
    @Test fun progress() {
        val p=RouteProgress()
        assertNull(p.update("Maps","0.2 mi","Turn right in 500 ft"))
        assertEquals(0,p.update("Maps","Turn left","7 min • 4 mi • 8:30"))
        assertEquals(50,p.update("Maps","Turn right","3 min · 2 mi"))
        assertNull(p.update("Maps","",""))
        assertEquals(0,p.update("Maps","Turn right","3 min · 2 mi"))
    }
    @Test fun lists() {
        val r=Reply("Spotify",listOf(ListItem("id","My playlist")),20,true)
        val bytes=ByteArrayOutputStream()
        r.write(DataOutputStream(bytes))
        assertEquals(r,Reply.read(DataInputStream(bytes.toByteArray().inputStream())))
    }
}
