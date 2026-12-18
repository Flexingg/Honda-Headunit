package com.civic.discovery

import kotlin.math.abs
import kotlin.math.max

typealias Snapshot = Map<String, Float>

data class Result(val id: String, val values: List<Float>, val repeatable: Boolean)

/** Five stable holds: rest, changed, rest, changed, rest. Missing samples are never zeros. */
object Comparison {
    fun stable(samples: List<Snapshot>, tolerance: Map<String, Float>): Snapshot {
        if (samples.isEmpty()) return emptyMap()
        return samples.first().keys.mapNotNull { key ->
            val v = samples.mapNotNull { it[key]?.takeIf(Float::isFinite) }.sorted()
            if (v.size != samples.size || v.last() - v.first() > (tolerance[key] ?: 0f)) null
            else key to v[v.size / 2]
        }.toMap()
    }

    fun compare(holds: List<Snapshot>, tolerance: Map<String, Float>): List<Result> {
        require(holds.size == 5)
        return holds.first().keys.mapNotNull { id ->
            val v = holds.mapNotNull { it[id]?.takeIf(Float::isFinite) }
            if (v.size != 5) return@mapNotNull null
            val t = max(0f, tolerance[id] ?: 0f)
            val rest = listOf(v[0], v[2], v[4])
            val changed = listOf(v[1], v[3])
            if (v.maxOrNull()!! - v.minOrNull()!! <= t) return@mapNotNull null
            val repeated = rest.maxOrNull()!! - rest.minOrNull()!! <= t &&
                abs(v[1] - v[3]) <= t &&
                (changed.minOrNull()!! - rest.maxOrNull()!! > 2*t ||
                    rest.minOrNull()!! - changed.maxOrNull()!! > 2*t)
            Result(id, v, repeated)
        }.sortedByDescending { it.repeatable }
    }
}
