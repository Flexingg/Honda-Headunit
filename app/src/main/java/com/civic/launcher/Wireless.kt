package com.civic.launcher

import android.app.*
import android.bluetooth.*
import android.content.*
import android.net.Uri
import android.os.*
import android.widget.*
import com.civic.shared.UpdatePipe
import java.io.*
import kotlin.concurrent.thread

@Suppress("DEPRECATION")
object Wireless {
    fun listen(a: Activity) {
        val peer = a.getSharedPreferences("companion",0).getString("peer",null)
        if (peer == null) { CompanionLink.choose(a); return }
        val label = TextView(a).apply { textSize=19f; setPadding(26,24,26,24); text="Open Wireless update on the paired phone. Waiting up to 2 minutes…" }
        val dialog = AlertDialog.Builder(a).setTitle("Civic update • parked only").setView(label)
            .setNegativeButton("Cancel",null).show()
        val handler = Handler(Looper.getMainLooper())
        val cancelled = java.util.concurrent.atomic.AtomicBoolean()
        val server = java.util.concurrent.atomic.AtomicReference<BluetoothServerSocket>()
        val socket = java.util.concurrent.atomic.AtomicReference<BluetoothSocket>()
        fun cancel() {
            cancelled.set(true)
            runCatching { socket.get()?.close() }
            runCatching { server.get()?.close() }
        }
        dialog.setOnDismissListener { cancel() }
        val timeout = Runnable { label.text="Update timed out"; cancel() }
        handler.postDelayed(timeout,240000)
        thread(name="CivicReceive") {
            val file = File.createTempFile("receive",".apk",a.cacheDir)
            try {
                val listener = BluetoothAdapter.getDefaultAdapter()!!.listenUsingRfcommWithServiceRecord("Civic update",UpdatePipe.uuid)
                server.set(listener)
                check(!cancelled.get())
                val client = listener.accept(120000)
                socket.set(client)
                check(!cancelled.get() && client.remoteDevice.address==peer && client.remoteDevice.bondState==BluetoothDevice.BOND_BONDED)
                var pct = -1
                file.outputStream().use { out ->
                    UpdatePipe.receive(DataInputStream(client.inputStream),out) { v ->
                        if (v!=pct) { pct=v; handler.post { label.text = "Receiving launcher  $v%" } }
                    }
                }
                val pm = a.packageManager
                val flags = android.content.pm.PackageManager.GET_SIGNATURES
                val installed = pm.getPackageInfo(a.packageName,flags)
                val apk = pm.getPackageArchiveInfo(file.path,flags)
                val reason = when {
                    apk==null || apk.packageName!=a.packageName -> "Rejected • wrong package or unreadable APK"
                    apk.signatures.isNullOrEmpty() || !apk.signatures.contentEquals(installed.signatures) -> "Rejected • different signing key. Keep the installed app."
                    apk.versionCode<=installed.versionCode -> "Verified transfer • same or older version. Nothing installed."
                    else -> ""
                }
                if (reason.isNotEmpty()) {
                    handler.post { label.text=reason }
                    DataOutputStream(client.outputStream).apply { writeUTF(reason); flush() }
                    return@thread
                }
                check(!cancelled.get())
                requireNotNull(apk)
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val dest = File.createTempFile("Civic-"+apk.versionCode+"-", ".apk",dir)
                try { file.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } } }
                catch(e:Exception) { dest.delete(); throw e }
                val result="Verified • "+dest.name+" in Downloads"
                handler.post {
                    if (!cancelled.get() && dialog.isShowing && !a.isFinishing) {
                        dialog.dismiss()
                        AlertDialog.Builder(a).setTitle("Update Civic to "+apk.versionName+"?")
                            .setMessage(result+"\nOpen Android installer or select this file with Honda Hack.")
                            .setNegativeButton("Later",null).setPositiveButton("Install") { _,_ ->
                                runCatching { a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(dest),
                                    "application/vnd.android.package-archive")) }.onFailure {
                                    Toast.makeText(a,"Use Honda Hack → Downloads",Toast.LENGTH_LONG).show()
                                }
                            }.show()
                    }
                }
                runCatching { DataOutputStream(client.outputStream).apply { writeUTF(result); flush() } }
            } catch (_:Exception) {
                if (!cancelled.get()) handler.post { label.text="Transfer stopped. Check pairing, storage and APK." }
            } finally {
                handler.removeCallbacks(timeout)
                file.delete()
                runCatching { socket.get()?.close() }; runCatching { server.get()?.close() }
            }
        }
    }
}
