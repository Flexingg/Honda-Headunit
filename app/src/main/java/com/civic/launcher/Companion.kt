package com.civic.launcher
import com.civic.shared.Artwork

import android.app.*
import android.bluetooth.*
import android.content.Context
import android.os.*
import android.view.KeyEvent
import android.widget.Toast
import com.civic.shared.*
import com.civic.discovery.ReportLink
import android.graphics.BitmapFactory
import java.util.concurrent.atomic.AtomicReference
import java.io.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Only a bonded device explicitly chosen on this head unit may send frames. */
object CompanionLink {
    private val ui = Handler(Looper.getMainLooper())
    private var worker: Receiver? = null
    var status = "Phone link off"
        private set
    var battery: Int? = null
        private set
    var speed: Float? = null
        private set
    var track: MediaBridge.Track? = null
        private set
    @Volatile var wantPreview = false
    var previewLive = false
        private set
    var picture: android.graphics.Bitmap? = null
        private set
    var drive = DriveInfo()
        private set
    var engine=EngineFrame()
        private set
    var onEngine:(()->Unit)?=null
    private val expire=Runnable { engine=EngineFrame(); onEngine?.invoke() }
    var onReply: ((Reply)->Unit)?=null
    var onBands: ((ByteArray)->Unit)?=null
    private val extra=AtomicReference("")
    fun request(action:String):Boolean = status=="Phone connected" && extra.compareAndSet("",action)
    private val destination = AtomicReference("")
    fun route(address: String): Boolean {
        if (status != "Phone connected" || address.length !in 1..240) return false
        return destination.compareAndSet("",address)
    }
    var guidance: Pair<String, String>? = null
        private set
    @Volatile var onQueue: ((UpNext) -> Unit)? = null
    var onGuidance: (() -> Unit)? = null
    private val command = AtomicInteger()
    private val seek = AtomicReference<Pair<Int, Long>?>(null)
    private val transfer = AtomicReference<Transfer?>(null)
    private var lastFrame = 0L

    fun seekTo(generation: Int, ms: Long) {
        if (track?.generation == generation && track?.seekable == true) seek.set(generation to ms)
    }

    private fun queue(text: String): String {
        if (status != "Phone connected") return "Connect Civic Companion first"
        val bytes = text.toByteArray()
        if (bytes.size > Transfer.MAX) return "Report too large • use Save TXT"
        if (!transfer.compareAndSet(null, Transfer(bytes))) return "Already sending"
        ReportLink.status = "Sending to phone…"
        return ReportLink.status
    }
    private fun prefs(c: Context) = c.getSharedPreferences("companion", 0)

    fun choose(a: Activity) {
        val devices = runCatching { BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList() }.getOrNull().orEmpty()
        val labels = devices.map { "${it.name}  •  ${it.address.takeLast(5)}" } + listOf("Turn off and forget selection", "Bluetooth settings")
        AlertDialog.Builder(a, AlertDialog.THEME_HOLO_DARK).setTitle(status)
            .setItems(labels.toTypedArray()) { _, i ->
                if (i == devices.size + 1) {
                    runCatching { a.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                        .onFailure { Toast.makeText(a, "Pair on Honda Home first", Toast.LENGTH_LONG).show() }
                } else {
                    prefs(a).edit().putString("peer", devices.getOrNull(i)?.address).apply()
                    worker?.stop()
                    worker = null
                    clear("Phone link off")
                    start(a)
                    Toast.makeText(a, status, Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    fun start(c: Context) {
        ReportLink.send = ::queue
        ReportLink.gps = { speed?.takeIf { SystemClock.elapsedRealtime() - lastFrame < 1800L } }
        if (worker != null) return
        val address = prefs(c).getString("peer", null) ?: return
        status = "Waiting for selected phone"
        val next = Receiver(address,c.packageManager.getPackageInfo(c.packageName,0).versionCode)
        worker = next
        thread(name = "CompanionReceiver", isDaemon = true) { next.listen() }
    }

    fun send(code: Int): Boolean {
        if (track == null) return false
        seek.set(null)
        command.set(when (code) {
            KeyEvent.KEYCODE_MEDIA_NEXT -> CivicWire.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> CivicWire.PREVIOUS
            else -> CivicWire.TOGGLE
        })
        return true
    }

    private fun clear(message: String) {
        onQueue?.invoke(UpNext("Phone disconnected"))
        status = message
        speed = null
        battery = null
        command.set(0)
        seek.set(null)
        if (transfer.getAndSet(null) != null) ReportLink.status = "Transfer interrupted • resend"
        track = null
        extra.set("")
        onBands?.invoke(ByteArray(0))
        destination.set("")
        previewLive = false
        picture = null
        ui.removeCallbacks(expire)
        engine=EngineFrame()
        onEngine?.invoke()
        drive = DriveInfo()
        guidance = null
        onGuidance?.invoke()
        MediaBridge.listener?.invoke(MediaBridge.last)
    }

    private class Receiver(val address: String,val installed:Int) {
        @Volatile var stopped = false
        @Volatile var server: BluetoothServerSocket? = null
        @Volatile var socket: BluetoothSocket? = null
        fun stop() {
            stopped = true
            runCatching { server?.close() }
            runCatching { socket?.close() }
        }
        private fun update(action: () -> Unit) {
            ui.post { if (worker === this && !stopped) action() }
        }
        fun listen() {
            try {
                val bt = BluetoothAdapter.getDefaultAdapter() ?: error("No Bluetooth")
                val listener = bt.listenUsingRfcommWithServiceRecord("Civic Companion", CivicWire.id)
                server = listener
                while (!stopped) {
                    val client = listener.accept()
                    socket = client
                    try {
                        if (!stopped && client.remoteDevice.address == address &&
                            client.remoteDevice.bondState == BluetoothDevice.BOND_BONDED) {
                            read(client)
                        }
                    } catch (_: IOException) {
                        update { clear("Phone disconnected • waiting") }
                    } finally { runCatching { client.close() }; socket = null }
                }
            } catch (_: Exception) {
                update { clear("Check Bluetooth and reselect phone"); worker = null }
            } finally { runCatching { server?.close() } }
        }

        private fun read(client: BluetoothSocket) {
            val input = DataInputStream(client.inputStream)
            val output = DataOutputStream(client.outputStream)
            var album: android.graphics.Bitmap? = null
            var previous = -1
            var announced=false
            val timeout = Runnable { runCatching { client.close() } }
            ui.postDelayed(timeout, 5000)
            try {
                output.writeInt(CivicWire.HELLO)
                output.flush()
                while (!stopped) {
                    if (input.readInt() != CivicWire.HELLO) throw IOException()
                    val level = input.readInt().takeIf { it in 0..100 }
                    val kmh = input.readFloat().takeIf { it in 0f..400f }
                    val session = input.readBoolean()
                    val playing = input.readBoolean()
                    val title = input.readUTF().take(100)
                    val artist = input.readUTF().take(100)
                    val turn = input.readUTF().take(150)
                    val subtitle = input.readUTF().take(180)
                    val guide = if (turn.isBlank()) null else turn to subtitle
                    val generation = input.readInt()
                    val duration = input.readLong().coerceIn(0L, 604800000L)
                    val position = input.readLong().coerceIn(-1L, duration)
                    val allowSeek = input.readBoolean()
                    val size = input.readInt()
                    if (size !in 0..Artwork.MAX_BYTES) throw IOException("Invalid art size")
                    if (previous != generation) { previous = generation; album = null }
                    if (size > 0) {
                        val jpeg = ByteArray(size)
                        input.readFully(jpeg)
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(jpeg, 0, size, bounds)
                        if (Artwork.fits(bounds.outWidth,bounds.outHeight))
                            album = BitmapFactory.decodeByteArray(jpeg, 0, size)
                    }
                    val cover = album
                    val confirmed = input.readBoolean()
                    val queue = if (input.readBoolean()) UpNext.read(input) else null
                    val info = DriveInfo.read(input)
                    val preview = PreviewFrame.read(input)
                    val newImage = if (wantPreview && preview != null && preview.isNotEmpty()) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(preview,0,preview.size,bounds)
                        if (bounds.outWidth != 480 || bounds.outHeight != 480) throw IOException("Bad map size")
                        BitmapFactory.decodeByteArray(preview,0,preview.size)
                    } else null
                    val response=if(input.readBoolean()) Reply.read(input) else null
                    val flags=input.readUnsignedByte()
                    val count=flags and 127
                    if(count!=0 && count!=16) throw IOException()
                    val bands=ByteArray(count).also { input.readFully(it) }
                    val snapshot=if(flags>=128) EngineFrame.read(input) else EngineFrame()
                    val requested = seek.getAndSet(null)
                    val operation = if (requested != null) CivicWire.SEEK else command.getAndSet(0)
                    output.writeByte(operation)
                    output.writeInt(requested?.first ?: if (operation == CivicWire.NONE) Artwork.REQUEST else 0)
                    output.writeLong(when {
                        requested!=null -> requested.second
                        operation!=CivicWire.NONE -> 0L
                        !announced -> { announced=true; ReleasePair.announcement(installed) }
                        else -> EngineFrame.REQUEST
                    })
                    val packet = transfer.get()
                    if (confirmed && packet?.complete == true && transfer.compareAndSet(packet, null)) {
                        update { ReportLink.status = "Saved on phone" }
                    }
                    if (packet == null || packet.complete) output.writeInt(0) else packet.write(output)
                    output.writeBoolean(onQueue != null)
                    output.writeBoolean(wantPreview)
                    output.writeUTF(destination.getAndSet(""))
                    output.writeUTF(extra.getAndSet(""))
                    output.flush()
                    ui.removeCallbacks(timeout)
                    ui.postDelayed(timeout, 5000)
                    update {
                        if(response!=null) onReply?.invoke(response)
                        ui.removeCallbacks(expire)
                        if(snapshot.readings.isNotEmpty()) ui.postDelayed(expire,3000L)
                        if(engine!=snapshot) { engine=snapshot; onEngine?.invoke() }
                        onBands?.invoke(bands)
                        if (queue != null) onQueue?.invoke(queue)
                        status = "Phone connected"
                        battery = level
                        val live = preview != null
                        val changed = live != previewLive || newImage != null || (!wantPreview && picture != null)
                        previewLive = live
                        if (!live || !wantPreview) picture = null else if (newImage != null) picture = newImage
                        if (guide != guidance || drive != info || changed) {
                            drive = info
                            guidance = guide
                            onGuidance?.invoke()
                        }
                        speed = kmh
                        lastFrame = SystemClock.elapsedRealtime()
                        val next = if (session) MediaBridge.Track(title.ifBlank { "Phone music" }, artist, playing, duration, position, allowSeek, generation, cover) else null
                        if (next != track) {
                            track = next
                            MediaBridge.listener?.invoke(next ?: MediaBridge.last)
                        }
                    }
                }
            } finally { ui.removeCallbacks(timeout) }
        }
    }
}
