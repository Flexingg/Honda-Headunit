package com.civic.shared

import kotlin.math.roundToInt

object Motion {
    // Ignore GPS creep. Limit angular speed so the spokes remain legible at 16 fps.
    fun degreesPerSecond(kmh: Float?): Float =
        if (kmh == null || !kmh.isFinite() || kmh < 3f) 0f
        else 35f + 220f * kmh / (kmh + 40f)

    fun frame(degrees: Float): Int {
        val signed = ((degrees % 360f + 540f) % 360f) - 180f
        val step = (kotlin.math.abs(signed) / 10f).roundToInt()
        return if (signed < 0f) (36 - step) % 36 else step
    }
    fun cell(frame: Int) = minOf(frame, 36 - frame)
}
