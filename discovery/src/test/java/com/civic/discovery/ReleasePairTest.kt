package com.civic.discovery

import com.civic.shared.ReleasePair as R
import com.civic.shared.EngineFrame
import org.junit.Assert.*
import org.junit.Test

class ReleasePairTest {
    @Test fun notices() {
        assertNull(R.reported(EngineFrame.REQUEST))
        assertNull(R.reported(0L))
        assertEquals(10008,R.reported(R.announcement(10008)))
        assertEquals("Check on Honda",R.label(null,10008))
        assertEquals("Up to date",R.label(10008,10008))
        assertEquals("Update available",R.label(10008,10009))
        assertEquals("Installed build is newer",R.label(10009,10008))
    }
    @Test fun stableOnly() {
        assertNull(R.version("civic-2-beta"))
        assertNull(R.version("2"))
        assertEquals(10008,R.version("civic-10008"))
        val url="https://github.com/${R.REPO}/releases/download/civic-10008/${R.PHONE}"
        val digest="sha256:"+"a".repeat(64)
        assertTrue(R.validAsset(10008,R.PHONE,url,digest))
        assertFalse(R.validAsset(10008,R.CAR,url,digest))
        assertFalse(R.validAsset(10008,R.PHONE,url,""))
        assertFalse(R.validAsset(10008,R.PHONE,url.replace("github.com","example.org"),digest))
    }
}
