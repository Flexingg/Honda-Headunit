package com.civic.shared

import java.io.*
import java.util.Locale

// Only the current-data service is used. Keep this order stable on the wire.
enum class Metric(val pid:Int,val label:String,val range:IntRange,val unit:String) {
    RPM(12,"RPM",0..16383,""),
    SPEED(13,"Speed",0..255,"km/h"),
    LOAD(4,"Engine load",0..100,"%"),
    THROTTLE(17,"Throttle",0..100,"%"),
    COOLANT(5,"Coolant",-40..215,"°C"),
    INTAKE(15,"Intake",-40..215,"°C"),
    FUEL(47,"Fuel",0..100,"%"),
    PRESSURE(11,"Manifold",0..255,"kPa"),
    VOLTS(66,"Module voltage",0..65535,"mV");

    val command get() = "01"+hex(pid)
    fun read(raw:String):Int? {
        val two=this==RPM || this==VOLTS
        val bytes=payload(raw,pid,if(two) 2 else 1) ?: return null
        val a=bytes.take(2).toInt(16)
        return when(this) {
            RPM -> bytes.toInt(16)/4
            VOLTS -> bytes.toInt(16)
            COOLANT,INTAKE -> a-40
            LOAD,THROTTLE,FUEL -> (a*100+127)/255
            else -> a
        }
    }
    companion object {
        fun hex(id:Int)=id.toString(16).uppercase(Locale.US).padStart(2,'0')
        private val space=Regex("[ \t]")
        private val lines=Regex("[\\r\\n>]+")
        private fun responses(raw:String,id:Int,length:Int):List<String> {
            val prefix="41"+hex(id)
            return raw.uppercase(Locale.US).split(lines).map { it.replace(space,"") }
                .filter { it.startsWith(prefix) && it.length==4+length*2 && it.all { c->c in '0'..'9'||c in 'A'..'F' } }
                .map { it.drop(4) }
        }
        private fun payload(raw:String,id:Int,n:Int)=responses(raw,id,n).firstOrNull()
        fun supported(raw:String,base:Int):Set<Int>? {
            val masks=responses(raw,base,4)
            if(masks.isEmpty())return null
            val bits=masks.fold(0L) { acc,s -> acc or s.toLong(16) }
            return (1..32).filter { bits and (1L shl (32-it)) != 0L }.map { base+it }.toSet()
        }
    }
}

data class EngineFrame(val readings:Map<Metric,Int> = emptyMap()) {
    operator fun get(key:Metric)=readings[key]
    fun write(out:DataOutputStream) {
        for(k in Metric.values()) out.writeInt(readings[k] ?: Int.MIN_VALUE)
    }
    companion object {
        // Opt in via the otherwise unused seek position of an idle reply.
        const val REQUEST=0x45583131L
        fun read(input:DataInputStream):EngineFrame {
            val out=mutableMapOf<Metric,Int>()
            for(k in Metric.values()) {
                val v=input.readInt()
                if(v in k.range) out[k]=v else if(v!=Int.MIN_VALUE) throw IOException("Invalid engine value")
            }
            return EngineFrame(out)
        }
    }
}

class EngineSamples {
    private val samples=mutableMapOf<Metric,Pair<Long,Int>>()
    fun record(key:Metric,at:Long,value:Int?) {
        if(value==null || value !in key.range) samples.remove(key) else samples[key]=at to value
    }
    fun frame(now:Long)=EngineFrame(samples.filterValues { now-it.first in 0L..3000L }.mapValues { it.value.second })
}
