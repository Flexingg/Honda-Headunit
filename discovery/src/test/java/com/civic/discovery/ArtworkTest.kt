package com.civic.discovery

import com.civic.shared.Artwork
import org.junit.Assert.*
import org.junit.Test

class ArtworkTest {
    @Test fun legacyAndNativeSizes() {
        assertEquals(112,Artwork.edge(600,500,false))
        assertEquals(16384,Artwork.budget(false))
        assertEquals(352,Artwork.edge(640,640,true))
        assertEquals(96,Artwork.edge(96,160,true))
        assertEquals(57344,Artwork.budget(true))
    }
    @Test fun validateBeforeDecode() {
        assertTrue(Artwork.fits(352,352))
        assertFalse(Artwork.fits(353,1))
        assertFalse(Artwork.fits(1,Int.MAX_VALUE))
        assertFalse(Artwork.fits(0,112))
    }
}
