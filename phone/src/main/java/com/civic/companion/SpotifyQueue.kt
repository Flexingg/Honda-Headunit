package com.civic.companion

import android.app.*
import com.civic.shared.Reply
import com.civic.shared.ListItem
import android.content.*
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import android.widget.EditText
import com.civic.shared.*
import java.io.IOException
import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread
import org.json.JSONObject

/** Optional phone-only OAuth. The head unit never receives tokens or the client ID. */
object SpotifyQueue {
    private const val REDIRECT = "http://127.0.0.1:43827/callback"
    private val authorizing = AtomicBoolean()
    private val fetching = AtomicBoolean()
    private fun prefs(c: Context) = c.getSharedPreferences("spotify_read_only",Context.MODE_PRIVATE)
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes,Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    private fun random() = encode(ByteArray(48).also { SecureRandom().nextBytes(it) })
    @Volatile private var message = ""
    @Volatile private var backoff = 0L
    @Volatile private var revision = 0
    fun linked(c: Context) = prefs(c).contains("access")
    fun status(c: Context) = message.ifEmpty {
        if (linked(c)) (if (prefs(c).getBoolean("library",false)) "Spotify linked · Library and playback" else "Queue only · Disconnect and relink to enable Library") else "Uses the Android media queue when available."
    }
    fun configure(a: Activity) {
        if (authorizing.get()) return
        if (linked(a)) {
            AlertDialog.Builder(a).setTitle("Disconnect Spotify?")
                .setMessage("Remove saved tokens from this phone. Normal music sharing stays available.")
                .setPositiveButton("Disconnect") { _,_ ->
                    synchronized(this) {
                        revision++
                        prefs(a).edit().clear().apply()
                        message = ""
                    }
                }.setNegativeButton("Cancel",null).show()
            return
        }
        val id = EditText(a).apply { hint = "Spotify app Client ID"; setSingleLine() }
        AlertDialog.Builder(a).setTitle("Link Spotify")
            .setMessage("Optional • Register this redirect in your Spotify developer app.\n\n"+REDIRECT+
                "\n\nEnter only the public Client ID. Choose Queue only or Library for private playlists, starting playback and saving tracks from the paired Honda.")
            .setView(id).setNegativeButton("Cancel",null)
            .setNeutralButton("Queue only") { _,_ ->
                val client=id.text.toString().trim()
                if (client.matches(Regex("[0-9a-fA-F]{32}"))) authorize(a,client,false)
                else message="Check the 32-character Client ID."
            }.setPositiveButton("Library") { _,_ ->
                val client = id.text.toString().trim()
                if (client.matches(Regex("[0-9a-fA-F]{32}"))) authorize(a,client,true)
                else message = "Check the 32-character Client ID."
            }.show()
    }

    private fun authorize(a: Activity,client: String,library:Boolean) {
        if (!authorizing.compareAndSet(false,true)) return
        val app = a.applicationContext
        message = "Waiting for Spotify sign-in…"
        thread(name="SpotifyLogin",isDaemon=true) {
            try {
                val state = random()
                val verifier = random()
                val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
                val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
                    .appendQueryParameter("response_type","code").appendQueryParameter("client_id",client)
                    .appendQueryParameter("state",state).appendQueryParameter("redirect_uri",REDIRECT)
                    .appendQueryParameter("scope",if (library) "user-read-playback-state user-read-currently-playing playlist-read-private playlist-read-collaborative user-library-modify user-modify-playback-state" else "user-read-playback-state")
                    .appendQueryParameter("code_challenge_method","S256")
                    .appendQueryParameter("code_challenge",challenge).build()
                val server = ServerSocket(43827,4,InetAddress.getByName("127.0.0.1"))
                var code: String? = null
                server.use {
                    val until = SystemClock.elapsedRealtime()+150000
                    a.runOnUiThread {
                        runCatching { a.startActivity(Intent(Intent.ACTION_VIEW,url)) }
                            .onFailure { server.close() }
                    }
                    while (code == null) {
                        val left = until-SystemClock.elapsedRealtime()
                        if (left <= 0) throw IOException()
                        server.soTimeout = left.toInt()
                        server.accept().use clientSocket@{ socket ->
                            socket.soTimeout = 2500
                            val reader = socket.getInputStream().bufferedReader()
                            val path = try { reader.readLine()?.split(" ")?.getOrNull(1) }
                                catch (_: SocketTimeoutException) { null }
                            if (path == null || !path.startsWith("/callback?")) return@clientSocket
                            val uri = Uri.parse(path)
                            if (uri.getQueryParameter("state") != state) return@clientSocket
                            code = uri.getQueryParameter("code")
                            val reply = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nConnection: close\r\n\r\nReturn to Civic Companion to check the result."
                            runCatching { socket.getOutputStream().write(reply.toByteArray()) }
                            if (code.isNullOrEmpty()) throw IOException()
                        }
                    }
                }
                token(app,client,mapOf("grant_type" to "authorization_code","code" to requireNotNull(code),
                    "redirect_uri" to REDIRECT,"code_verifier" to verifier),revision)
                prefs(app).edit().putBoolean("library",library).apply()
                message = ""
            } catch (_: Exception) { message = "Sign-in failed or expired. Check the redirect and try again." }
            finally { authorizing.set(false) }
        }
    }

    private class Http(val status: Int): IOException()
    private fun request(url: String, form: Map<String,String>?=null, bearer: String?=null,put:String?=null): JSONObject {
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5500
            conn.readTimeout = 6000
            conn.useCaches = false
            if (bearer != null) conn.setRequestProperty("Authorization","Bearer "+bearer)
            if (form != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
                val bytes = form.entries.joinToString("&") { it.key+"="+URLEncoder.encode(it.value,"UTF-8") }.toByteArray()
                conn.outputStream.use { it.write(bytes) }
            }
            if (put!=null) {
                conn.requestMethod="PUT"
                conn.setRequestProperty("Content-Type","application/json")
                conn.doOutput=true
                conn.outputStream.use { it.write(put.toByteArray()) }
            }
            val status = conn.responseCode
            if (put!=null && status in 200..299) return JSONObject()
            if (status == 429) backoff = SystemClock.elapsedRealtime()+
                (conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L).coerceIn(1,86400)*1000
            if (status != 200) throw Http(status)
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }
    private fun token(c: Context,client: String,params: Map<String,String>,rev: Int): String {
        val json = request("https://accounts.spotify.com/api/token",params+("client_id" to client))
        val access = json.getString("access_token")
        synchronized(this) {
            if (rev != revision) throw IOException()
            val edit = prefs(c).edit().putString("client",client).putString("access",access)
                .putLong("until",System.currentTimeMillis()+json.optLong("expires_in",3600)*1000)
            if (json.has("refresh_token")) edit.putString("refresh",json.getString("refresh_token"))
            edit.apply()
        }
        return access
    }

    fun load(c: Context,title: String,artist: String,done: (UpNext)->Unit): Boolean {
        if (!fetching.compareAndSet(false,true)) return false
        val rev = revision
        thread(name="SpotifyRead",isDaemon=true) {
            val result = try {
                if (SystemClock.elapsedRealtime() < backoff) throw Http(429)
                val access=access(c,rev)
                val json = request("https://api.spotify.com/v1/me/player/queue",bearer=access)
                val current = json.optJSONObject("currently_playing")
                val performers = current?.optJSONArray("artists")
                val first = performers?.optJSONObject(0)?.optString("name").orEmpty()
                if (title.isBlank() || current?.optString("name")?.equals(title,true) != true ||
                    (artist.isNotBlank() && first.isNotBlank() && !artist.contains(first,true)))
                    UpNext("Spotify playback differs from this phone. Check the active device.")
                else {
                    val list = json.getJSONArray("queue")
                    val items = (0 until minOf(list.length(),UpNext.LIMIT)).mapNotNull { i ->
                        val track = list.optJSONObject(i) ?: return@mapNotNull null
                        val name = track.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val names = track.optJSONArray("artists")
                        val by = if (names == null) track.optJSONObject("show")?.optString("name").orEmpty()
                            else (0 until names.length()).joinToString(", ") { names.getJSONObject(it).optString("name") }
                        Upcoming(name,by)
                    }
                    UpNext(if (items.isEmpty()) "Spotify queue is empty" else "Spotify  •  Next tracks",items)
                }
            } catch (e: Http) {
                UpNext(when(e.status) {
                    400,401 -> "Reconnect Spotify in Companion."
                    403 -> "Spotify denied queue access. Check app access in the Spotify dashboard."
                    429 -> "Spotify request limit reached. Try later."
                    204 -> "No active Spotify playback."
                    else -> "Spotify queue unavailable."
                })
            } catch (_: Exception) { UpNext("Spotify unavailable. Check phone internet and sign-in.") }
            finally { fetching.set(false) }
            if (revision == rev) done(result)
        }
        return true
    }
    private val tokenLock=Any()
    private fun access(c:Context,rev:Int):String = synchronized(tokenLock) {
        check(rev==revision)
        val p=prefs(c)
        if (p.getLong("until",0)>System.currentTimeMillis()+60000)
            requireNotNull(p.getString("access",null))
        else token(c,requireNotNull(p.getString("client",null)),mapOf(
            "grant_type" to "refresh_token","refresh_token" to requireNotNull(p.getString("refresh",null))),rev)
    }

    private val working=AtomicBoolean()
    fun library(c:Context,action:String,title:String,artist:String,valid:()->Boolean,done:(Reply)->Unit) {
        if(!linked(c) || !prefs(c).getBoolean("library",false)) {
            done(Reply("Link Spotify with Library access in Companion.")); return
        }
        if(!working.compareAndSet(false,true)) { done(Reply("Spotify busy. Try again.")); return }
        val rev=revision
        thread(name="CivicLibrary",isDaemon=true) {
            val result=try {
                if (SystemClock.elapsedRealtime()<backoff) throw Http(429)
                val key=access(c,rev)
                val base="https://api.spotify.com/v1/me/"
                val arg=action.substringAfter(':')
                when {
                    action.startsWith("list:") -> {
                        val offset=arg.toInt().also { require(it in 0..99980) }
                        val data=request(base+"playlists?limit=20&offset="+offset,bearer=key)
                        val items=data.getJSONArray("items")
                        val rows=(0 until items.length()).mapNotNull { i ->
                            val p=items.optJSONObject(i) ?: return@mapNotNull null
                            val id=p.optString("id")
                            if(id.matches(Regex("[a-zA-Z0-9]{22}"))) ListItem(id,p.optString("name").ifBlank { "Playlist" }) else null
                        }
                        Reply("Spotify playlists",rows,offset,!data.isNull("next"))
                    }
                    action.startsWith("play:") && arg.matches(Regex("[a-zA-Z0-9]{22}")) -> {
                        check(revision==rev && valid())
                        request(base+"player/play",bearer=key,put=JSONObject().put("context_uri","spotify:playlist:"+arg).toString())
                        Reply("Playlist started on active Spotify device")
                    }
                    action.startsWith("save:") -> {
                        val track=request(base+"player/currently-playing",bearer=key).optJSONObject("item")
                        val uri=track?.optString("uri").orEmpty()
                        val by=track?.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
                        if (track==null || !uri.matches(Regex("spotify:track:[a-zA-Z0-9]{22}")) ||
                            title.isBlank() || !track.optString("name").equals(title,true) ||
                            by.isBlank() || !artist.contains(by,true) || rev!=revision || !valid())
                            Reply("Track changed or active device differs. Try again.")
                        else {
                            request(base+"library?uris="+Uri.encode(uri),bearer=key,put="")
                            Reply("Saved to Spotify • "+title)
                        }
                    }
                    else -> Reply("Unknown music action")
                }
            } catch (e:Http) {
                Reply(when(e.status) {
                    401,403 -> "Check Spotify permissions and relink Library access."
                    429 -> "Spotify request limit reached. Try later."
                    404,204 -> "Start Spotify on your phone first."
                    else -> "Spotify unavailable ("+e.status+")"
                })
            } catch (_:Exception) { Reply("Spotify unavailable or track changed") }
            finally { working.set(false) }
            if(rev==revision) done(result)
        }
    }
}
