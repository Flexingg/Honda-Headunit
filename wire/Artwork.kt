package com.civic.shared

object Artwork {
    // Only sent in the ignored target field of a NONE frame. Legacy receivers send 0.
    const val REQUEST = 0x41525432
    const val MAX_BYTES = 56 * 1024
    const val EDGE = 352
    fun edge(width:Int, height:Int, hd:Boolean) = minOf(width,height,if(hd) EDGE else 112)
    fun fits(width:Int,height:Int) = width in 1..EDGE && height in 1..EDGE
    fun budget(hd:Boolean) = if(hd) MAX_BYTES else 16384
}
