package com.civic.shared

import android.graphics.Bitmap
import android.graphics.Color

fun albumAccent(b: Bitmap, fallback: Int): Int {
    val hsv = FloatArray(3)
    var best = .10f
    var result = fallback
    for (i in 1..8) for (j in 1..8) {
        Color.colorToHSV(b.getPixel(b.width*i/9,b.height*j/9),hsv)
        val weight = hsv[1]*hsv[2]
        if (weight > best) {
            best = weight
            hsv[1] = .48f
            hsv[2] = 1f
            result = Color.HSVToColor(hsv)
        }
    }
    return result
}
