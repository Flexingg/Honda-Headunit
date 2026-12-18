package com.civic.launcher

import android.app.*
import android.bluetooth.*
import android.content.Context
import android.os.*
import android.view.KeyEvent
import android.widget.Toast
import com.civic.shared.CivicWire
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
    var guidance: Pair<String, String>? = null
        private set
    var onGuidance: (() -> Unit)? = null
    private val command = AtomicInteger()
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
        if (worker != null) return
        val address = prefs(c).getString("peer", null) ?: return
        status = "Waiting for selected phone"
        val next = Receiver(address)
        worker = next
        thread(name = "CompanionReceiver", isDaemon = true) { next.listen() }
    }

    fun send(code: Int): Boolean {
        if (track == null) return false
        command.set(when (code) {
            KeyEvent.KEYCODE_MEDIA_NEXT -> CivicWire.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> CivicWire.PREVIOUS
            else -> CivicWire.TOGGLE
        })
        return true
    }

    private fun clear(message: String) {
        status = message
        speed = null
        battery = null
        command.set(0)
        track = null
        guidance = null
        onGuidance?.invoke()
        MediaBridge.listener?.invoke(MediaBridge.last)
    }

    private class Receiver(val address: String) {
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
                    output.writeByte(command.getAndSet(0))
                    output.flush()
                    ui.removeCallbacks(timeout)
                    ui.postDelayed(timeout, 5000)
                    update {
                        status = "Phone connected"
                        battery = level
                        if (guide != guidance) {
                            guidance = guide
                            onGuidance?.invoke()
                        }
                        speed = kmh
                        val next = if (session) MediaBridge.Track(title.ifBlank { "Phone music" }, artist, playing) else null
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
