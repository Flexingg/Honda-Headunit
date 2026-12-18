package com.civic.companion

import android.app.*
import android.content.*
import android.location.Location
import android.os.*
import android.util.AtomicFile
import android.widget.*
import com.civic.shared.*
import java.io.File
import java.text.DateFormat
import java.util.*
import kotlin.math.sqrt
import org.json.*

/** Session details stay in private files and are never part of a discovery report. */
class Logbook(private val c:Context) {
    private val prefs=c.getSharedPreferences("link",0)
    private val points=JSONArray()
    private val songs=JSONArray()
    private val smooth=Smoothness()
    private var energy=0.0
    private var count=0
    private var last= -1L
    private var lastSong=""
    private var stop=0L
    private var pin=""
    private var conditions=""
    fun music(s: LinkService.Snapshot) {
        if(!s.playing || s.title.isNullOrBlank() || !prefs.getBoolean("songs",false)) return
        val name=listOfNotNull(s.title,s.artist).filter { it.isNotBlank() }.joinToString(" — ")
        if(name!=lastSong && songs.length()<200) { songs.put(name); lastSong=name }
    }
    fun acceleration(g:Float) { energy+=g*g; count++ }
    fun reset() { energy=0.0; count=0; last= -1L }
    fun sample(fix:Location,speed:Float?,start:Long) {
        if(count>=3) smooth.sample(speed,sqrt(energy/count))
        energy=0.0; count=0
        if(start<0 || speed==null || fix.accuracy>35 || !prefs.getBoolean("trace",false)) return
        val elapsed=fix.elapsedRealtimeNanos/1000000-start
        if(elapsed<0 || (last>=0 && elapsed-last<3000) || points.length()>=6000) return
        points.put(JSONArray().put(fix.latitude).put(fix.longitude).put(elapsed/1000)
            .put((speed/1.609344).toInt()).put(last<0 || elapsed-last>12000))
        last=elapsed
    }
    fun stopped(savedPin:String) {
        stop=SystemClock.elapsedRealtime()
        pin=savedPin
        conditions=Routes.weather(c)
        reset()
    }
    fun elapsed(start:Long)=((stop-start).coerceAtLeast(0)/60000)
    fun save(summary:String?) {
        val keepSongs=prefs.getBoolean("songs",false)
        if(summary==null && (!keepSongs || songs.length()==0)) return
        val route=summary!=null && prefs.getBoolean("trace",false)
        val title=summary ?: DateFormat.getDateTimeInstance().format(Date())+"  ·  Listening session"
        val rows=mutableListOf(title)
        if(summary!=null) {
            if(prefs.getBoolean("motion",false)) rows+=smooth.score()?.let { "Smoothness  $it / 100  ·  phone estimate" } ?: "Smoothness unavailable · need 30 moving samples"
            if(conditions.isNotEmpty()) rows+=conditions
            if(pin.isNotEmpty()) rows+="Possible parking spot saved on phone"
        }
        if(keepSongs && songs.length()>0) rows+="Music  ·  "+songs.length()+" tracks"
        val info=rows.joinToString("\n")
        val dir=folder(c)
        dir.mkdirs()
        val file=AtomicFile(File(dir,System.currentTimeMillis().toString()+".json"))
        val record=JSONObject().put("title",title).put("info",info)
            .put("songs",if(keepSongs) songs else JSONArray()).put("points",if(route) points else JSONArray())
        runCatching {
            val out=file.startWrite()
            try { out.write(record.toString().toByteArray()); file.finishWrite(out) }
            catch(e:Exception) { file.failWrite(out); throw e }
            files(c).drop(20).forEach { it.delete() }
            prefs.edit().putString("lastDrive",info).apply()
        }
    }
    companion object {
        private fun folder(c:Context)=File(c.filesDir,"drives")
        private fun files(c:Context)=folder(c).listFiles().orEmpty().filter { it.extension=="json" }.sortedByDescending { it.name }
        fun browse(a:Activity) {
            val p=a.getSharedPreferences("link",0)
            val items=files(a).mapNotNull { f->runCatching {
                f to JSONObject(f.bufferedReader().use { it.readText() }).getString("title")
            }.getOrNull() }
            val old=p.getString("history","").orEmpty().lines().filter(String::isNotBlank)
            val dialog=AlertDialog.Builder(a).setTitle("Drive journal")
            if(items.isEmpty() && old.isEmpty()) dialog.setMessage("Enable trip recording or listening history and end a session to see it here.")
            else dialog.setItems((items.map { it.second } + old).toTypedArray()) { _,i ->
                if(i<items.size) details(a,items[i].first)
                else AlertDialog.Builder(a).setMessage(old[i-items.size]).setPositiveButton("Close",null).show()
            }
            dialog.setPositiveButton("Close",null).setNegativeButton("Clear saved drives") { _,_ ->
                AlertDialog.Builder(a).setMessage("Delete saved summaries, routes and listening history?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ ->
                        folder(a).deleteRecursively()
                        p.edit().remove("history").remove("lastDrive").apply()
                    }.show()
            }.show()
        }
        private fun details(a:Activity,f:File) {
            val item=runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
            val songs=item.getJSONArray("songs")
            val points=item.getJSONArray("points")
            val text=item.getString("info")+(if(songs.length()>0) "\n\n"+(0 until songs.length()).joinToString("\n") { songs.getString(it) } else "")
            val dialog=AlertDialog.Builder(a).setTitle("Drive summary").setMessage(text).setNegativeButton("Close",null)
            if(points.length()>1) dialog.setPositiveButton("Replay route") { _,_ -> Replay.open(a,points) }
            dialog.show()
        }
        private fun stamp(q:String):Visit {
            val cal=Calendar.getInstance()
            return Visit(q,cal.get(Calendar.DAY_OF_WEEK),cal.get(Calendar.HOUR_OF_DAY))
        }
        fun remember(a:Activity,q:String) {
            val p=a.getSharedPreferences("link",0)
            if(!p.getBoolean("predict",false)) return
            val old=JSONArray(p.getString("recentPlaces","[]"))
            val v=stamp(q)
            val new=JSONArray().put(JSONArray().put(q).put(v.day).put(v.hour))
            for(i in 0 until minOf(old.length(),79)) new.put(old.get(i))
            p.edit().putString("recentPlaces",new.toString()).apply()
        }
        fun suggested(a:Activity):String? {
            val p=a.getSharedPreferences("link",0)
            if(!p.getBoolean("predict",false)) return null
            val old=JSONArray(p.getString("recentPlaces","[]"))
            val now=stamp("")
            return suggest((0 until old.length()).map { i->
                val v=old.getJSONArray(i)
                Visit(v.getString(0),v.getInt(1),v.getInt(2))
            },now.day,now.hour)
        }
    }
}
