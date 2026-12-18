package com.civic.companion

import android.app.*
import android.os.*
import android.content.*
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.widget.Toast
import com.civic.shared.*
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*

class VoiceActivity: Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try { startActivity(Intent(Intent.ACTION_VOICE_COMMAND)) }
        catch (_:Exception) {
            runCatching { startActivity(Intent(Intent.ACTION_ASSIST)) }.onFailure {
                Toast.makeText(this,"Choose a default phone assistant",Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
    companion object {
        var foreground: PhoneActivity?=null
        fun request(c:Context): String {
            val intent=Intent(c,VoiceActivity::class.java)
            foreground?.let { it.startActivity(intent); return "Opening phone assistant" }
            val nm=c.getSystemService(NotificationManager::class.java)!!
            if (!nm.areNotificationsEnabled()) return "Allow phone notifications or open Companion"
            nm.createNotificationChannel(NotificationChannel("voice","Voice assistant",NotificationManager.IMPORTANCE_HIGH))
            val action=PendingIntent.getActivity(c,63,intent,PendingIntent.FLAG_IMMUTABLE)
            nm.notify(63,Notification.Builder(c,"voice").setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Open phone assistant").setContentText("Request from Civic")
                .setContentIntent(action).setTimeoutAfter(30000).setAutoCancel(true).build())
            return "Tap the assistant notification on your phone while parked"
        }
    }
}

/** Android playback mix only. No AudioRecord and no waveform persistence. */
class Spectrum(private val c:Context) {
    private var tap: Visualizer? = null
    private var attempted=false
    private val samples=ByteArray(256)
    fun stop() {
        runCatching { tap?.release() }
        tap=null
        attempted=false
    }
    fun read(playing:Boolean):ByteArray {
        if(!playing) { stop(); return ByteArray(0) }
        if(!attempted) {
            attempted=true
            if(!c.getSharedPreferences("link",0).getBoolean("fft",false) ||
                c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                return ByteArray(0)
            try {
                val v=Visualizer(0)
                tap=v
                v.captureSize=samples.size
                v.enabled=true
            } catch (_:Exception) { runCatching { tap?.release() }; tap=null }
        }
        val v=tap ?: return ByteArray(0)
        return runCatching {
            if (v.getFft(samples)!=Visualizer.SUCCESS) return ByteArray(0)
            val result=ByteArray(16)
            for (i in 1..127) {
                val bin=(sqrt((i-1)/128.0)*16).toInt().coerceIn(0,15)
                val size=abs(samples[i*2].toInt())+abs(samples[i*2+1].toInt())
                result[bin]=max(result[bin].toInt(),(ln(1.0+size)*21).toInt().coerceAtMost(100)).toByte()
            }
            result
        }.getOrDefault(ByteArray(0))
    }
}
