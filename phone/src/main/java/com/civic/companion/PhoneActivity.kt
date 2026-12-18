package com.civic.companion

import android.Manifest.permission.*
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.*
import android.provider.Settings
import android.widget.*

class PhoneActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("link", MODE_PRIVATE) }
    private lateinit var status: TextView
    private val refresh = object : Runnable {
        override fun run() {
            status.text = LinkService.status
            status.postDelayed(this, 1000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.rgb(6, 15, 29))
        }
        fun line(value: String, size: Float = 16f) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(if (size > 16) 0xff66caff.toInt() else Color.WHITE)
            setPadding(0, pad / 2, 0, pad / 2)
            body.addView(this)
        }
        fun button(label: String, action: () -> Unit) {
            body.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }, -1, -2)
        }
        line("CIVIC   /   Companion", 26f)
        status = line(LinkService.status, 19f)
        line("While parked, pair with Honda. On the launcher open Phone & audio → Companion and select this phone. Then select Honda below.")
        button("Connect to paired Honda") { connect() }
        button("Stop sharing") { stopService(Intent(this, LinkService::class.java)) }
        line("Shares battery level while connected. Optional settings apply on the next connection. Only enable sharing with your own car. The app never sends GPS coordinates.")
        fun option(key: String, label: String, enable: () -> Unit) {
            body.addView(Switch(this).apply {
                text = label
                setPadding(0, pad, 0, pad)
                isChecked = prefs.getBoolean(key, false)
                setOnCheckedChangeListener { _, on ->
                    prefs.edit().putBoolean(key, on).apply()
                    if (!on) stopService(Intent(this@PhoneActivity, LinkService::class.java))
                    if (on) enable()
                }
            })
        }
        option("gps", "Share GPS speed") {
            requestPermissions(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION), 2)
        }
        line("Android notification access is broad. The app uses it for media sessions and, if enabled, Google Maps navigation text, which may include addresses. No messages are forwarded. Audio stays on Honda Bluetooth or Android Auto.")
        option("maps", "Share Google Maps directions") {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        option("music", "Share music • prefer Spotify") {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        button("Review notification access") {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        setContentView(ScrollView(this).apply { addView(body) })
    }

    override fun onResume() { super.onResume(); refresh.run() }
    override fun onPause() { status.removeCallbacks(refresh); super.onPause() }

    private fun connect() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(BLUETOOTH_CONNECT, POST_NOTIFICATIONS)
                else arrayOf(BLUETOOTH_CONNECT), 1)
            return
        }
        val devices = runCatching {
            getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.toList()
        }.getOrNull().orEmpty()
        if (devices.isEmpty()) {
            Toast.makeText(this, "Enable Bluetooth and pair Honda first", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Choose your Honda")
            .setItems(devices.map { "${it.name}   •   ${it.address.takeLast(5)}" }.toTypedArray()) { _, i ->
                startForegroundService(Intent(this, LinkService::class.java).putExtra("address", devices[i].address))
            }.show()
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, names, results)
        if (code == 1 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) connect()
    }
}
