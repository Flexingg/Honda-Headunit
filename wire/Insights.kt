package com.civic.shared

import kotlin.math.*

class Smoothness {
    private var total=0
    private var penalty=0.0
    // One GPS interval per observation. Damp single sample vibration with interval RMS.
    fun sample(kmh:Float?,rms:Double) {
        if(kmh==null || kmh !in 5f..400f || !rms.isFinite() || rms<0) return
        total++
        penalty+=((rms-.07)/.24).coerceIn(0.0,1.0)
    }
    fun score():Int? = if(total<30) null else (100*(1-penalty/total)).roundToInt()
}

data class Visit(val place:String,val day:Int,val hour:Int)
fun suggest(visits:List<Visit>,day:Int,hour:Int):String? {
    fun weekend(n:Int)=n==1 || n==7
    val scores=visits.groupBy { it.place }.filter { it.value.size>=2 && it.key.isNotBlank() }
        .mapValues { (_,values)-> values.sumOf {
            val diff=abs(hour-it.hour)
            val near=min(diff,24-diff)
            (if(day==it.day) 3.0 else if(weekend(day)==weekend(it.day)) 1.5 else .6)*
                (if(near<=1) 4.0 else if(near<=3) 2.0 else .35)
        } }
    return scores.maxByOrNull { it.value }?.key
}
