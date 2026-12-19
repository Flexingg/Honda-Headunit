package com.civic.companion

import android.app.*
import android.bluetooth.*
import android.content.Context
import android.os.*
import android.widget.Toast
import com.civic.shared.*
import com.civic.shared.Metric.*
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

/** One explicit, read-only session per Honda connection. No automatic adapter reconnect. */
object EngineReader {
    private val main=Handler(Looper.getMainLooper())
    private val spp=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    @Volatile private var active:BluetoothSocket?=null
    @Volatile private var latest=EngineFrame()
    @Volatile private var updated=0L
    var note="Connect to Honda first. Park and disconnect Torque before scanning."
        private set
    val running get()=active!=null
    fun frame()=if(running && SystemClock.elapsedRealtime()-updated in 0L..3000L) latest else EngineFrame()
    fun stop(reason:String="Reader stopped") {
        val old=active ?: return
        active=null
        latest=EngineFrame()
        note=reason
        thread { runCatching { old.close() } }
    }
    fun choose(a:Activity) {
        if(running) { stop(); return }
        if(LinkService.preview==null) {
            Toast.makeText(a,"Connect to the Honda first",Toast.LENGTH_LONG).show()
            return
        }
        val prefs=a.getSharedPreferences("link",Context.MODE_PRIVATE)
        val devices=runCatching {
            a.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .filter { it.address!=prefs.getString("updatePeer","") && it.type!=BluetoothDevice.DEVICE_TYPE_LE }
                .map { it to (it.name.orEmpty()+" · "+it.address.takeLast(5)) }
        }.getOrNull().orEmpty()
        if(devices.isEmpty()) { note="Pair a Bluetooth Classic ELM327 in phone settings first."; return }
        AlertDialog.Builder(a).setTitle("Choose your OBD adapter while parked")
            .setItems(devices.map { it.second }.toTypedArray()) { _,i ->
                if(LinkService.preview!=null && !running) {
                    val link=runCatching { devices[i].first.createRfcommSocketToServiceRecord(spp) }.getOrNull()
                    if(link==null) note="Unable to open Bluetooth adapter"
                    else {
                        active=link
                        note="Connecting to adapter…"
                        thread(name="EngineReader") { scan(link,prefs) }
                    }
                }
            }.setNegativeButton("Cancel",null).show()
    }
    private fun scan(link:BluetoothSocket,prefs:android.content.SharedPreferences) {
        val deadline=Runnable { if(active===link) stop("Adapter timed out. Check power and close Torque.") }
        fun arm(ms:Long) {
            main.removeCallbacks(deadline)
            main.postDelayed(deadline,ms)
        }
        var reason="Connection lost. Check adapter and close Torque."
        try {
            arm(15000)
            link.connect()
            val input=link.inputStream
            val output=link.outputStream
            fun ask(command:String):String {
                if(active!==link) throw IOException()
                arm(if(command=="0100") 12000 else 4500)
                output.write((command+"\r").toByteArray(Charsets.US_ASCII))
                output.flush()
                val answer=StringBuilder()
                while(answer.length<1024) {
                    val b=input.read()
                    if(b<0)throw IOException()
                    if(b==62) { main.removeCallbacks(deadline); return answer.toString() }
                    answer.append(b.toChar())
                }
                throw IOException()
            }
            main.post { if(active===link) note="Checking current engine data…" }
            // Only configure the adapter and ask for standard Mode 01 data.
            for(cmd in listOf("ATZ","ATE0","ATL0","ATH0","ATS0","ATSP0")) ask(cmd)
            val advertised=mutableSetOf<Int>()
            for(base in listOf(0,32,64)) {
                if(base!=0 && base !in advertised) break
                val ids=Metric.supported(ask("01"+Metric.hex(base)),base) ?: break
                advertised.addAll(ids)
            }
            val samples=EngineSamples()
            fun read(k:Metric):Boolean {
                val value=k.read(ask(k.command))
                samples.record(k,SystemClock.elapsedRealtime(),value)
                return value!=null
            }
            val valid=Metric.values().filter { read(it) }
            if(active!==link)return
            val report=buildString {
                appendLine(java.text.DateFormat.getDateTimeInstance().format(java.util.Date()))
                appendLine("Verified ${valid.size} of ${Metric.values().size} dashboard readings")
                for(k in Metric.values()) appendLine(k.command+"  "+k.label+" · "+when {
                    k in valid -> "verified"
                    k.pid in advertised -> "advertised, no reading"
                    else -> "unconfirmed"
                })
            }
            prefs.edit().putString("engineReport",report.trim()).apply()
            if(valid.isEmpty()) { reason="No valid readings. Check ignition and adapter."; return }
            val fast=valid.filter { it==RPM || it==SPEED || it==LOAD || it==THROTTLE }
            val slow=valid-fast.toSet()
            var index=0
            var missing=0
            while(active===link) {
                val cycle=if(slow.isEmpty()) fast else fast+slow[index++ % slow.size]
                for(k in cycle) {
                    missing=if(read(k)) 0 else missing+1
                    if(missing>=valid.size*3) { reason="No live responses. Reader stopped."; return }
                    val now=SystemClock.elapsedRealtime()
                    val snapshot=samples.frame(now)
                    main.post {
                        if(active===link) {
                            latest=snapshot
                            updated=now
                            note="Live · "+snapshot.readings.entries.joinToString("  ·  ") {
                                it.key.label+" "+it.value+it.key.unit
                            }
                        }
                    }
                    Thread.sleep(if(fast.isEmpty()) 220L else 45L)
                }
            }
        } catch(_:Exception) {
            // Disconnection and intentional cancellation both release the socket.
        } finally {
            main.removeCallbacks(deadline)
            runCatching { link.close() }
            main.post { if(active===link) stop(reason) }
        }
    }
}
