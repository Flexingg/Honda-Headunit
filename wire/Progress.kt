package com.civic.shared

class RouteProgress {
    private val distance=Regex("""(?i)(\d+(?:[.,]\d+)?)\s*(mi|km|ft|m)\b""")
    private var start=0.0
    private var provider=""
    fun update(source:String,primary:String,detail:String):Int? {
        if(primary.isBlank() || source!=provider) { start=0.0; provider=source }
        if(primary.isBlank()) return null
        // A turn distance on its own is not a route total. Require a duration/ETA field.
        val parts=detail.split('•','·','|','\n').map { it.trim() }
        if(parts.none { Regex("""(?i)\b(?:ETA|\d+\s*(?:min|mins|hr|h|hours?))\b""").containsMatchIn(it) }) return null
        val match=parts.mapNotNull { distance.matchEntire(it) }.singleOrNull() ?: return null
        val v=match.groupValues[1].replace(',','.').toDoubleOrNull() ?: return null
        val m=v*when(match.groupValues[2].lowercase()) {"mi"->1609.344; "km"->1000.0; "ft"->.3048; else->1.0}
        if(!m.isFinite()) return null
        if (m>start) start=m
        return if(start>0) ((1-m/start)*100).toInt().coerceIn(0,100) else null
    }
}
