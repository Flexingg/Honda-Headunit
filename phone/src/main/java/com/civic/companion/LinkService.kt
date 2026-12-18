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
import com.civic.shared.CivicWire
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
    fun guidance(): Pair<String, String>? = runCatching {
        val item = activeNotifications.orEmpty().asSequence()
            .filter { it.packageName == "com.google.android.apps.maps" && it.isOngoing }
            .filter { it.notification.category == Notification.CATEGORY_NAVIGATION ||
                it.notification.channelId.orEmpty().contains("navigation", ignoreCase = true) }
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
    companion object { @Volatile var status = "Disconnected" }
    private val handler = Handler(Looper.getMainLooper())
    private var socket: BluetoothSocket? = null
    private var gps: LocationManager? = null
    @Volatile private var fix: Location? = null
    private var music = false
    private var maps = false
    private val timeout = Runnable { stopSelf() }

    override fun onBind(i: Intent?) = null
    override fun onLocationChanged(location: Location) { fix = location }
    override fun onProviderDisabled(provider: String) { fix = null }
    override fun onProviderEnabled(provider: String) {}
    override fun onStatusChanged(provider: String?, value: Int, extras: Bundle?) {}

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (socket != null) return START_NOT_STICKY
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
                gps?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this)
            }
            val address = requireNotNull(intent?.getStringExtra("address"))
            val device = getSystemService(BluetoothManager::class.java)!!.adapter!!.getRemoteDevice(address)
            val link = device.createRfcommSocketToServiceRecord(CivicWire.id)
            socket = link
            status = "Connecting to Honda…"
            handler.postDelayed(timeout, 25000)
            thread(name = "CivicLink") {
                try { exchange(link) }
                catch (_: Exception) { /* Stop releases the socket and location listener. */ }
                finally { handler.post { if (socket === link) stopSelf() } }
            }
        } catch (_: Exception) {
            status = "Check Bluetooth and location permissions"
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun active(): MediaController? = if (!music) null else runCatching {
        val sessions = getSystemService(MediaSessionManager::class.java)!!
            .getActiveSessions(ComponentName(this, SessionAccess::class.java))
        val available = sessions.filter { it.packageName != "com.google.android.apps.maps" }
        available.firstOrNull { it.packageName == "com.spotify.music" }
            ?: available.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: available.firstOrNull()
    }.getOrNull()

    private fun exchange(link: BluetoothSocket) {
        link.connect()
        val input = DataInputStream(link.inputStream)
        val output = DataOutputStream(BufferedOutputStream(link.outputStream))
        check(input.readInt() == CivicWire.HELLO)
        val battery = getSystemService(BatteryManager::class.java)!!
        while (link.isConnected) {
            val guide = if (maps) SessionAccess.listener?.guidance() else null
            val session = active()
            val metadata = session?.metadata
            val playing = session?.playbackState?.state == PlaybackState.STATE_PLAYING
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
            output.flush()
            val command = input.readUnsignedByte()
            handler.removeCallbacks(timeout)
            handler.postDelayed(timeout, 8000)
            status = "Connected • " + (if (speed == null) "No GPS speed" else "GPS ready") +
                (if (session == null) " • No media session" else " • Media ready") +
                when {
                    !maps -> ""
                    SessionAccess.listener == null -> " • Grant notification access"
                    guide == null -> " • Waiting for Maps guidance"
                    else -> " • Maps active"
                }
            val controls = session?.transportControls
            when (command) {
                CivicWire.TOGGLE -> if (playing) controls?.pause() else controls?.play()
                CivicWire.NEXT -> controls?.skipToNext()
                CivicWire.PREVIOUS -> controls?.skipToPrevious()
                CivicWire.NONE -> Unit
                else -> error("Unsupported command")
            }
            Thread.sleep(750)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        if (socket != null) status = "Disconnected • check Honda companion selection"
        runCatching { socket?.close() }
        socket = null
        runCatching { gps?.removeUpdates(this) }
        super.onDestroy()
    }
}
