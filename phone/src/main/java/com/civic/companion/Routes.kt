package com.civic.companion

import android.app.*
import android.content.*
import android.net.Uri
import android.widget.*
import java.net.URL
import org.json.JSONObject
import kotlin.concurrent.thread

object Routes {
    val apps = linkedMapOf("com.google.android.apps.maps" to "Google Maps","net.osmand" to "OsmAnd",
        "net.osmand.plus" to "OsmAnd+","app.organicmaps" to "Organic Maps")
    private fun prefs(c: Context) = c.getSharedPreferences("link",0)
    fun selected(c: Context) = prefs(c).getString("provider",apps.keys.first()).orEmpty()
    fun label(c: Context) = apps[selected(c)] ?: "Google Maps"
    fun choose(a: Activity) {
        AlertDialog.Builder(a).setTitle("Phone navigation")
            .setItems(apps.values.toTypedArray()) { _,i ->
                prefs(a).edit().putString("provider",apps.keys.elementAt(i)).apply()
            }.show()
    }
    fun navigate(a: Activity,query: String,parked: Boolean=false) {
        val pkg = selected(a)
        val uri = when {
            parked -> "geo:"+query+"?q="+Uri.encode(query)
            pkg == apps.keys.first() -> "google.navigation:q="+Uri.encode(query)
            else -> "geo:0,0?q="+Uri.encode(query)
        }
        runCatching { a.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(uri)).setPackage(pkg)) }
            .onSuccess { if (!parked) Logbook.remember(a,query) }
            .onFailure { Toast.makeText(a,"Install "+label(a)+" or choose another app",Toast.LENGTH_LONG).show() }
    }
    fun destination(a: Activity, weather: Boolean) {
        val query = EditText(a).apply {
            hint = if (weather) "City or postal code" else "Address or place"
            setSingleLine()
        }
        val builder = AlertDialog.Builder(a).setTitle(if (weather) "Destination weather" else label(a))
        if (weather) builder.setMessage("Send the town you enter to Open-Meteo. Selected conditions are shared with your paired Honda for one hour.")
        builder.setView(query).setNegativeButton("Cancel",null).setPositiveButton("Search") { _,_ ->
            val q = query.text.toString().trim().take(180)
            if (q.isNotEmpty()) {
                if (weather) search(a,q) else navigate(a,q)
            }
        }.show()
    }

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as javax.net.ssl.HttpsURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        c.instanceFollowRedirects = false
        return try { JSONObject(c.inputStream.bufferedReader().use { it.readText() }) }
        finally { c.disconnect() }
    }
    private var epoch = 0
    fun clear(c: Context) {
        epoch++
        prefs(c).edit().remove("conditions").remove("expiry").apply()
    }
    fun weather(c: Context): String {
        val p = prefs(c)
        return if (p.getLong("expiry",0)>System.currentTimeMillis()) p.getString("conditions","").orEmpty() else ""
    }
    private fun search(a: Activity,q: String) {
        val ticket = ++epoch
        Toast.makeText(a,"Looking up town…",Toast.LENGTH_SHORT).show()
        thread {
            val list = runCatching {
                val items = get("https://geocoding-api.open-meteo.com/v1/search?count=6&name="+Uri.encode(q)).getJSONArray("results")
                (0 until items.length()).map { items.getJSONObject(it) }
            }.getOrDefault(emptyList())
            a.runOnUiThread {
                if (a.isFinishing || a.isDestroyed || ticket!=epoch) return@runOnUiThread
                if (list.isEmpty()) Toast.makeText(a,"Check town and internet connection",Toast.LENGTH_LONG).show()
                else AlertDialog.Builder(a).setTitle("Choose town").setItems(list.map {
                    listOf(it.optString("name"),it.optString("admin1"),it.optString("country_code")).filter(String::isNotBlank).joinToString(", ")
                }.toTypedArray()) { _,i -> conditions(a,list[i],ticket) }.show()
            }
        }
    }
    private fun conditions(a: Activity,city: JSONObject,ticket: Int) {
        thread {
            val line = runCatching {
                val url = "https://api.open-meteo.com/v1/forecast?latitude="+city.getDouble("latitude")+
                    "&longitude="+city.getDouble("longitude")+"&current=temperature_2m,weather_code&temperature_unit=fahrenheit"
                val current = get(url).getJSONObject("current")
                val sky = when (current.getInt("weather_code")) {
                    0 -> "Clear"
                    1,2 -> "Partly cloudy"
                    3 -> "Overcast"
                    45,48 -> "Fog"
                    in 51..55 -> "Drizzle"
                    56,57,66,67 -> "Freezing precipitation"
                    in 61..65, in 80..82 -> "Rain"
                    in 71..77,85,86 -> "Snow"
                    in 95..99 -> "Thunderstorms"
                    else -> ""
                }
                city.getString("name").take(40)+"  ·  "+Math.round(current.getDouble("temperature_2m"))+"°F  "+sky+"  ·  Open-Meteo"
            }.getOrNull()
            a.runOnUiThread {
                if (ticket != epoch) return@runOnUiThread
                if (line == null) Toast.makeText(a,"Weather unavailable",Toast.LENGTH_LONG).show()
                else prefs(a).edit().putString("conditions",line).putLong("expiry",System.currentTimeMillis()+3600000).apply()
            }
        }
    }
}
