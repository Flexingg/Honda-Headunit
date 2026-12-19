package com.civic.companion

import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.*
import android.location.*
import android.media.MediaMetadata
import android.media.session.*
import android.os.*
import android.service.notification.NotificationListenerService
import com.civic.shared.*
import android.graphics.Bitmap
import android.util.AtomicFile
import java.io.*
import kotlin.concurrent.thread

class SessionAccess : NotificationListenerService() {
    companion object {
        @Volatile var listener: SessionAccess? = null
            private set
    }

    override fun onListenerConnected() { listener = this }
    override fun onListenerDisconnected() { if (listener === this) listener = null }
    override fun onDestroy() {
        if (listener === this) listener = null
        super.onDestroy()
    }

    // Query only while a trusted peer is connected and guidance sharing is on.
    // Re-reading active state also covers a route started before the connection.
    fun guidance(pkg: String): Pair<String, String>? = runCatching {
        val item = activeNotifications.orEmpty().asSequence()
            .filter { it.packageName == pkg && pkg in Routes.apps && it.isOngoing }
            .filter { it.notification.category == Notification.CATEGORY_NAVIGATION ||
                it.notification.channelId.orEmpty().contains("navigation", ignoreCase = true) ||
                it.notification.channelId.orEmpty().contains("guidance", ignoreCase = true) }
            .maxByOrNull { it.postTime } ?: return null
        val extras = item.notification.extras
        fun field(key: String) = extras.getCharSequence(key)?.toString()?.trim()?.take(150).orEmpty()
        val title = field(Notification.EXTRA_TITLE)
        val detail = field(Notification.EXTRA_TEXT).ifBlank { field(Notification.EXTRA_BIG_TEXT) }
        val lines = listOf(title, detail, field(Notification.EXTRA_SUB_TEXT))
            .filter { it.isNotBlank() }.distinct()
        if (lines.isEmpty()) null else lines.first() to lines.drop(1).joinToString(" • ").take(180)
    }.getOrNull()
}

class LinkService : Service(), LocationListener {
    data class Snapshot(val title: String?, val artist: String?, val playing: Boolean,
        val position: Long, val duration: Long, val cover: ByteArray?, val guide: Pair<String,String>?,
        val speed: Float?, val gpsEnabled: Boolean, val mediaEnabled: Boolean, val mapsEnabled: Boolean)
    companion object {
        @Volatile var launcherBuild:Int?=null
        @Volatile var tripLine = ""
        @Volatile var pending: String? = null
        @Volatile var status = "Disconnected"
        @Volatile var preview: Snapshot? = null
            private set
    }
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var socket: BluetoothSocket? = null
    private var gps: LocationManager? = null
    @Volatile private var fix: Location? = null
    private var music = false
    private var maps = false
    private val timeout = Runnable { runCatching { socket?.close() } }
    private var destroyed = false
    private var failures = 0
    private val journey by lazy { Journey(this) }
    private val options by lazy { getSharedPreferences("link",MODE_PRIVATE) }
    private fun dial(device: BluetoothDevice) {
        if (destroyed) return
        status = if (failures == 0) "Connecting to Honda…" else "Reconnecting to Honda…"
        val link = runCatching { device.createRfcommSocketToServiceRecord(CivicWire.id) }.getOrNull()
        if (link == null) { retry(device); return }
        socket = link
        handler.postDelayed(timeout,25000)
        thread(name="CivicLink") {
            try { exchange(link) }
            catch (_: Exception) { /* stale links are closed before retry */ }
            finally {
                runCatching { link.close() }
                handler.post {
                    if (!destroyed && socket === link) {
                        handler.removeCallbacks(timeout)
                        socket = null
                        launcherBuild=null
                        preview = null
                        EngineReader.stop("Honda disconnected")
                        journey.pause()
                        tripLine = ""
                        runCatching { gps?.removeUpdates(this) }
                        fix = null
                        clearRoute()
                        retry(device)
                    }
                }
            }
        }
    }
    private fun retry(device: BluetoothDevice) {
        val delays = longArrayOf(2000,4000,8000,15000,30000,60000)
        if (!options.getBoolean("retry",true) || failures >= delays.size) {
            status = "Disconnected • check Honda companion selection"
            stopSelf()
            return
        }
        val delay = delays[failures++]
        status = "Reconnecting in "+delay/1000+" s…"
        handler.postDelayed({ dial(device) },delay)
    }
    private fun clearRoute() {
        pending = null
        MapPreview.requested = false
        stopService(Intent(this,MapPreview::class.java))
        getSystemService(NotificationManager::class.java)?.cancel(27)
    }
    private val dismissRoute = Runnable { clearRoute() }
    private fun offer(address: String) {
        pending = address
        handler.removeCallbacks(dismissRoute)
        handler.postDelayed(dismissRoute,120000)
        val open = PendingIntent.getActivity(this,27,Intent(this,PhoneActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this,"link").setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle("Destination from Honda").setContentText("Review in Civic Companion while parked")
            .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(120000).build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(27,note) }
    }


    override fun onBind(i: Intent?) = null
    override fun onLocationChanged(location: Location) { fix = location; journey.sample(location); tripLine = journey.summary }
    override fun onProviderDisabled(provider: String) { fix = null }
    override fun onProviderEnabled(provider: String) {}
    override fun onStatusChanged(provider: String?, value: Int, extras: Bundle?) {}

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (socket != null || failures > 0) return START_NOT_STICKY
        try {
            val prefs = getSharedPreferences("link", MODE_PRIVATE)
            maps = prefs.getBoolean("maps", false)
            music = prefs.getBoolean("music", false)
            val manager = getSystemService(LocationManager::class.java)
            val shareSpeed = prefs.getBoolean("gps", false) &&
                checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                manager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
            getSystemService(NotificationManager::class.java)!!.createNotificationChannel(
                NotificationChannel("link", "Civic connection", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0, Intent(this, PhoneActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val note = Notification.Builder(this, "link").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Civic Companion").setContentText("Tap to review or stop sharing")
                .setContentIntent(open).setOngoing(true).build()
            if (Build.VERSION.SDK_INT >= 29) {
                val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                    (if (shareSpeed) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
                startForeground(1, note, types)
            } else startForeground(1, note)
            if (shareSpeed) {
                gps = manager

            }
            val address = requireNotNull(intent?.getStringExtra("address"))
            prefs.edit().putString("updatePeer",address).apply()
            val device = getSystemService(BluetoothManager::class.java)!!.adapter!!.getRemoteDevice(address)
            dial(device)
        } catch (_: Exception) {
            status = "Check Bluetooth and location permissions"
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun active(): MediaController? = if (!music) null else runCatching {
        val sessions = getSystemService(MediaSessionManager::class.java)!!
            .getActiveSessions(ComponentName(this, SessionAccess::class.java))
        val available = sessions.filter { it.packageName !in Routes.apps }
        available.firstOrNull { it.packageName == "com.spotify.music" }
            ?: available.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: available.firstOrNull()
    }.getOrNull()

    private fun coverSource(metadata: MediaMetadata?): Bitmap? = listOfNotNull(
        metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART),
        metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART),
        metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    ).filterNot { it.isRecycled }.maxByOrNull { minOf(it.width,it.height) }

    private fun thumbnail(image:Bitmap, edge:Int, hd:Boolean):ByteArray = runCatching {
        val side = minOf(image.width,image.height)
        val square = Bitmap.createBitmap(image,(image.width-side)/2,(image.height-side)/2,side,side)
        try {
            val small = Bitmap.createScaledBitmap(square,edge,edge,true)
            try {
                val out = ByteArrayOutputStream()
                for (quality in intArrayOf(93,85,74,58,40)) {
                    out.reset()
                    if (small.compress(Bitmap.CompressFormat.JPEG,quality,out) &&
                        out.size() <= Artwork.budget(hd)) return@runCatching out.toByteArray()
                }
                ByteArray(0)
            } finally { if (small !== square && small !== image) small.recycle() }
        } finally { if (square !== image) square.recycle() }
    }.getOrDefault(ByteArray(0))

    private fun saveReport(data: ByteArray) {
        val file = AtomicFile(File(filesDir, "CivicDiscovery.txt"))
        val stream = file.startWrite()
        try { stream.write(data); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }

    private fun exchange(link: BluetoothSocket) {
        link.connect()
        val input = DataInputStream(link.inputStream)
        val output = DataOutputStream(BufferedOutputStream(link.outputStream))
        check(input.readInt() == CivicWire.HELLO)
        handler.post {
            if (socket === link && !destroyed) {
                journey.resume()
                runCatching { gps?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this) }
            }
        }
        val battery = getSystemService(BatteryManager::class.java)!!
        val receiver = Transfer.Reader()
        val spectrum=Spectrum(applicationContext)
        val reply=java.util.concurrent.atomic.AtomicReference<Reply?>()
        val currentId=java.util.concurrent.atomic.AtomicInteger()
        try {
        val upcoming = SessionQueue(applicationContext)
        var showQueue = false
        var wantPreview = false
        var sentPreview: ByteArray? = null
        var saved = false
        var lastKey: List<Any?> = emptyList()
        var generation = 0
        var lastCover: ByteArray? = null
        var sendEngine=false
        var hd = false
        var attemptedEdge = 0
        while (link.isConnected && socket === link) {
            val provider = Routes.selected(this)
            val guide = if (maps) SessionAccess.listener?.guidance(provider) else null
            val session = active()
            val metadata = session?.metadata
            val state = session?.playbackState
            val playing = state?.state == PlaybackState.STATE_PLAYING
            val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val age = state?.lastPositionUpdateTime?.takeIf { it > 0 }?.let { SystemClock.elapsedRealtime() - it } ?: 0L
            val position = PlaybackTime.estimate(state?.position ?: -1L, duration, age,
                if (playing) state?.playbackSpeed ?: 1f else 0f)
            val canSeek = position >= 0 && ((state?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO) != 0L
            val key = listOf(session?.sessionToken, metadata?.description?.mediaId, metadata?.description?.title?.toString(),
                metadata?.description?.subtitle?.toString(), duration)
            if (lastKey != key) { lastKey = key; generation++; lastCover = null; attemptedEdge = 0 }
            currentId.set(generation)
            val source = if (attemptedEdge < Artwork.EDGE) coverSource(metadata) else null
            val edge = source?.let { Artwork.edge(it.width,it.height,hd) } ?: 0
            val art = if (source != null && edge > attemptedEdge) {
                attemptedEdge = edge
                thumbnail(source,edge,hd)
            } else ByteArray(0)
            if (art.isNotEmpty()) lastCover = art
            val speed = CivicWire.speed(fix)
            output.writeInt(CivicWire.HELLO)
            output.writeInt(battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
            output.writeFloat(speed ?: Float.NaN)
            output.writeBoolean(session != null)
            output.writeBoolean(playing)
            output.writeUTF(metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().take(100))
            output.writeUTF(metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty().take(100))
            output.writeUTF(guide?.first.orEmpty())
            output.writeUTF(guide?.second.orEmpty())
            output.writeInt(generation)
            output.writeLong(duration)
            output.writeLong(position)
            output.writeBoolean(canSeek)
            output.writeInt(art.size)
            output.write(art)
            output.writeBoolean(saved)
            val queue = upcoming.snapshot(showQueue,session,generation,metadata)
            output.writeBoolean(queue != null)
            queue?.write(output)
            DriveInfo(journey.summary,Routes.weather(this),if (guide == null) "" else Routes.apps[provider].orEmpty()).write(output)
            val image = if (MapPreview.active && wantPreview) MapPreview.frame else null
            PreviewFrame.write(output,when {
                !MapPreview.active -> null
                image == null || sentPreview === image -> ByteArray(0)
                else -> image
            })
            val response=reply.getAndSet(null)
            output.writeBoolean(response!=null)
            response?.write(output)
            val bands=spectrum.read(music && playing)
            val engine=if(sendEngine) EngineReader.frame() else null
            val attached=engine!=null && engine.readings.isNotEmpty()
            output.writeByte(bands.size + if(attached) 128 else 0)
            output.write(bands)
            if(attached) engine?.write(output)
            sentPreview = image
            output.flush()
            val command = input.readUnsignedByte()
            val target = input.readInt()
            val seek = input.readLong()
            val report = receiver.read(input)
            showQueue = input.readBoolean()
            wantPreview = input.readBoolean()
            if (socket === link) MapPreview.requested = wantPreview
            val destination = input.readUTF()
            val action=input.readUTF()
            if(action.isNotEmpty() && action.length<=60) {
                val id=generation
                if(action=="voice") handler.post {
                    if(socket===link) reply.set(Reply(if(options.getBoolean("assistant",false))
                        runCatching { VoiceActivity.request(this) }.getOrDefault("Could not open assistant")
                        else "Enable the assistant shortcut in Companion"))
                } else if(!music) reply.set(Reply("Enable music sharing first"))
                else if(action.startsWith("save:") && (session?.packageName!="com.spotify.music" ||
                    action!="save:"+id)) reply.set(Reply("Start Spotify or retry after the track change"))
                else SpotifyQueue.library(applicationContext,action,
                    metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
                    metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
                    { socket===link && link.isConnected && (!action.startsWith("save:") || id==currentId.get()) },
                    { reply.set(it) })
            }
            if (destination.length in 1..240) handler.post { if (socket === link) offer(destination) }
            saved = false
            if (report != null) { saveReport(report); saved = true }
            handler.post {
                if (socket === link) {
                    failures = 0
                    handler.removeCallbacks(timeout)
                    handler.postDelayed(timeout,8000)
                }
            }
            val connection = "Connected • " + (if (speed == null) "No GPS speed" else "GPS ready") +
                (if (session == null) " • No media session" else " • Media ready") +
                when {
                    !maps -> ""
                    SessionAccess.listener == null -> " • Grant notification access"
                    guide == null -> " • Waiting for Maps guidance"
                    else -> " • Maps active"
                }
            // Reuse only the data already shared with the selected Honda.
            val snap = Snapshot(session?.let { metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().take(100) },
                metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.take(100),playing,
                position,duration,lastCover,guide,speed,gps != null,music,maps)
            handler.post { if (socket === link) { status = connection; preview = snap; journey.log.music(snap) } }
            val controls = session?.transportControls
            when (command) {
                CivicWire.SEEK -> if (target == generation && canSeek && seek in 0L..duration) controls?.seekTo(seek)
                CivicWire.TOGGLE -> if (playing) controls?.pause() else controls?.play()
                CivicWire.NEXT -> controls?.skipToNext()
                CivicWire.PREVIOUS -> controls?.skipToPrevious()
                CivicWire.NONE -> {
                    if (target == Artwork.REQUEST) hd = true
                    ReleasePair.reported(seek)?.let { code ->
                        handler.post { if(socket===link) launcherBuild=code }
                    }
                    if (seek == EngineFrame.REQUEST) sendEngine=true
                }
                else -> error("Unsupported command")
            }
            Thread.sleep(if (bands.isEmpty()) 400L else 155L)
        }
        } finally { spectrum.stop() }
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        EngineReader.stop()
        launcherBuild=null
        journey.finish()
        tripLine = ""
        clearRoute()
        if (!status.startsWith("Check")) status = "Disconnected"
        runCatching { socket?.close() }
        socket = null
        preview = null
        runCatching { gps?.removeUpdates(this) }
        super.onDestroy()
    }
}
