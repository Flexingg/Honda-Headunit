package com.civic.shared

import android.location.Location
import android.os.SystemClock
import java.util.UUID

object CivicWire {
    val id: UUID = UUID.fromString("0c223d05-116a-461a-bec8-f305c2d74794")
    const val HELLO = 0x43495633
    const val NONE = 0
    const val TOGGLE = 1
    const val NEXT = 2
    const val PREVIOUS = 3
    const val SEEK = 4

    fun recent(fix: Location?): Location? = fix?.takeIf {
        (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) in 0L..4_000_000_000L &&
            it.hasAccuracy() && it.accuracy in 0f..50f
    }

    fun speed(fix: Location?): Float? = recent(fix)?.takeIf { it.hasSpeed() }
        ?.speed?.times(3.6f)?.takeIf { it in 0f..400f }
}
