package com.civic.companion

import android.app.*
import android.bluetooth.*
import android.content.*
import android.net.Uri
import android.os.*
import android.widget.*
import com.civic.shared.UpdatePipe
import java.io.*
import java.net.URL
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread
import org.json.JSONObject

object UpdateSender {
    const val PICK = 742
    private const val REPO="Flexingg/Honda-Headunit"
    fun menu(a: Activity) {
        AlertDialog.Builder(a).setTitle("Wireless launcher update").setItems(arrayOf(
            "Download latest GitHub release","Choose launcher APK or build ZIP","Open GitHub Actions")) { _,i ->
            when(i) {
                0 -> prepare(a,null)
                1 -> a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),PICK)
                else -> a.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/"+REPO+"/actions")))
            }
        }.show()
    }
    private fun copy(input: InputStream,file: File) {
        file.outputStream().use { out ->
            val buf = ByteArray(16384)
            var total = 0
            while(true) {
                val n = input.read(buf)
                if(n<=0) break
                total+=n
                require(total<=UpdatePipe.LIMIT)
                out.write(buf,0,n)
            }
        }
    }
    private fun download(file: File) {
        val api = URL("https://api.github.com/repos/"+REPO+"/releases/latest").openConnection() as HttpsURLConnection
        api.connectTimeout=8000; api.readTimeout=12000
        val assets = try { JSONObject(api.inputStream.bufferedReader().use { it.readText() }).getJSONArray("assets") }
            finally { api.disconnect() }
        val asset=(0 until assets.length()).map { assets.getJSONObject(it) }.first {
            it.getString("name") in listOf("app-release.apk","civic-launcher.apk")
        }
        val url=asset.getString("browser_download_url")
        require(url.startsWith("https://github.com/"+REPO+"/releases/download/"))
        val conn=URL(url).openConnection() as HttpsURLConnection
        conn.connectTimeout=8000; conn.readTimeout=20000
        try { conn.inputStream.use { copy(it,file) } } finally { conn.disconnect() }
        val expected=asset.optString("digest")
        if (expected.startsWith("sha256:")) {
            val hash=java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            require(hash.joinToString("") { "%02x".format(it) }==expected.removePrefix("sha256:"))
        }
    }
    fun prepare(a:Activity,uri:Uri?) {
        val address=a.getSharedPreferences("link",0).getString("updatePeer",null)
        if (address==null) { Toast.makeText(a,"Connect to Honda once first",Toast.LENGTH_LONG).show(); return }
        Toast.makeText(a,"Checking update…",Toast.LENGTH_SHORT).show()
        thread {
            val apk=File.createTempFile("launcher",".apk",a.cacheDir)
            val raw=File.createTempFile("archive",".zip",a.cacheDir)
            try {
                if (uri==null) download(apk)
                else {
                    requireNotNull(a.contentResolver.openInputStream(uri)).use { copy(it,raw) }
                    ZipFile(raw).use { z ->
                        val entry=z.entries().asSequence().firstOrNull { it.name.substringAfterLast('/')=="app-debug.apk" }
                            ?: z.entries().asSequence().firstOrNull { it.name.substringAfterLast('/')=="app-release.apk" }
                        if (entry!=null) z.getInputStream(entry).use { copy(it,apk) }
                        else raw.copyTo(apk,true)
                    }
                }
                val pkg=requireNotNull(a.packageManager.getPackageArchiveInfo(apk.path,0))
                require(pkg.packageName=="com.civic.launcher")
                a.runOnUiThread {
                    if (a.isDestroyed || a.isFinishing) { apk.delete(); return@runOnUiThread }
                    AlertDialog.Builder(a).setTitle("Civic "+pkg.versionName)
                        .setMessage("While parked, open Mode → Wireless update on Honda. Send this build to your selected Honda ending in "+address.takeLast(5)+"? The head unit checks its signing certificate.")
                        .setNegativeButton("Cancel") { _,_ -> apk.delete() }.setOnCancelListener { apk.delete() }
                        .setPositiveButton("Send") { _,_ -> send(a,address,apk) }.show()
                }
            } catch (_:Exception) {
                apk.delete()
                a.runOnUiThread { Toast.makeText(a,if (uri==null) "No accessible release. Choose an Actions ZIP." else "Choose a Civic launcher APK or ZIP.",Toast.LENGTH_LONG).show() }
            } finally { raw.delete() }
        }
    }
    private fun send(a: Activity,address:String,file:File) {
        val text=TextView(a).apply { setPadding(32,28,32,28); text="Connecting…" }
        val dialog=AlertDialog.Builder(a).setTitle("Keep Companion open").setView(text).setNegativeButton("Close",null).show()
        val socket=java.util.concurrent.atomic.AtomicReference<BluetoothSocket>()
        val handler=Handler(Looper.getMainLooper())
        val close=Runnable { runCatching { socket.get()?.close() } }
        dialog.setOnDismissListener { close.run() }
        handler.postDelayed(close,240000)
        thread {
            val result=runCatching {
                val adapter=a.getSystemService(BluetoothManager::class.java)!!.adapter!!
                val peer=adapter.getRemoteDevice(address)
                check(peer.bondState==BluetoothDevice.BOND_BONDED)
                val link=peer.createRfcommSocketToServiceRecord(UpdatePipe.uuid)
                socket.set(link)
                link.connect()
                var pct= -1
                file.inputStream().use { input ->
                    UpdatePipe.send(input,file.length().toInt(),DataOutputStream(link.outputStream)) { v ->
                        if (pct!=v) { pct=v; handler.post { text.text="Sending  $v%" } }
                    }
                }
                DataInputStream(link.inputStream).readUTF().take(250)
            }.getOrDefault("Transfer failed. Open Wireless update on the paired Honda and retry.")
            handler.removeCallbacks(close)
            close.run()
            file.delete()
            handler.post { text.text=result }
        }
    }
}
