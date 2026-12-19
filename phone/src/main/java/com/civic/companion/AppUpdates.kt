package com.civic.companion

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import com.civic.shared.ReleasePair as R
import com.civic.shared.UpdatePipe
import java.io.*
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread
import org.json.JSONObject

@Suppress("DEPRECATION")
object AppUpdates {
    data class Asset(val code:Int,val name:String,val url:String,val digest:String,val size:Int)
    private fun prefs(a:Activity)=a.getSharedPreferences("link",0)
    private var checking=false
    private var downloading=false
    private var message=""
    fun summary(a:Activity,own:Int):String {
        if(checking) return "Checking GitHub…"
        if(downloading) return "Verifying Companion download…"
        if(message.isNotEmpty()) return message
        val latest=prefs(a).getInt("stable",0)
        if(latest==0) return "Updates use signed GitHub Releases."
        return "Last check  ·  build $latest\nPhone  ·  "+R.label(own,latest)+"\nHonda  ·  "+R.label(LinkService.launcherBuild,latest)
    }
    fun daily(a:Activity) {
        val p=prefs(a)
        if(p.getBoolean("dailyUpdates",false) && System.currentTimeMillis()-p.getLong("checked",0)>86400000L) check(a,false)
    }
    private fun connect(url:String)=(URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout=9000
        readTimeout=25000
        setRequestProperty("User-Agent","Civic-Companion")
    }
    private fun fetch():List<Asset> {
        val api=connect("https://api.github.com/repos/${R.REPO}/releases/latest")
        val json=try {
            if(api.responseCode==404) throw FileNotFoundException()
            check(api.responseCode==200)
            JSONObject(api.inputStream.bufferedReader().use { it.readText() })
        } finally { api.disconnect() }
        require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
        val code=requireNotNull(R.version(json.getString("tag_name")))
        val files=json.getJSONArray("assets")
        return listOf(R.PHONE,R.CAR).map { name ->
            val obj=(0 until files.length()).map { files.getJSONObject(it) }.single { it.getString("name")==name }
            val url=obj.getString("browser_download_url")
            val hash=obj.getString("digest")
            val size=obj.getLong("size")
            require(size in 1L..UpdatePipe.LIMIT.toLong() && R.validAsset(code,name,url,hash))
            Asset(code,name,url,hash,size.toInt())
        }
    }
    fun check(a:Activity,manual:Boolean) {
        if(checking || downloading) return
        checking=true
        message=""
        prefs(a).edit().putLong("checked",System.currentTimeMillis()).apply()
        thread {
            val result=runCatching { fetch() }
            a.runOnUiThread {
                checking=false
                val pair=result.getOrNull()
                if(pair==null) {
                    message=if(result.exceptionOrNull() is FileNotFoundException)
                        "No public signed release yet. Test builds are separate."
                    else "Could not verify a release pair. Check the connection or retry later."
                } else prefs(a).edit().putInt("stable",pair.first().code).apply()
                if(!manual || a.isFinishing || a.isDestroyed)return@runOnUiThread
                val own=a.packageManager.getPackageInfo(a.packageName,0).versionCode
                val dialog=AlertDialog.Builder(a).setTitle("Civic updates").setMessage(summary(a,own))
                    .setNegativeButton("Close",null)
                if(pair!=null) {
                    val code=pair.first().code
                    if(code>own) dialog.setPositiveButton("Update phone") { _,_-> install(a,pair[0]) }
                    if(code>(LinkService.launcherBuild ?: 0)) dialog.setNeutralButton("Send to Honda") { _,_->
                        UpdateSender.prepare(a,null,pair[1])
                    }
                }
                dialog.show()
            }
        }
    }
    fun download(asset:Asset,file:File) {
        require(R.validAsset(asset.code,asset.name,asset.url,asset.digest))
        val conn=connect(asset.url)
        val hash=MessageDigest.getInstance("SHA-256")
        try {
            check(conn.responseCode==200)
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf=ByteArray(16384)
                    var done=0
                    while(true) {
                        val n=input.read(buf)
                        if(n<0) break
                        done+=n
                        require(done<=asset.size)
                        hash.update(buf,0,n)
                        out.write(buf,0,n)
                    }
                    require(done==asset.size)
                }
            }
        } finally { conn.disconnect() }
        require("sha256:"+hash.digest().joinToString("") { "%02x".format(it) }==asset.digest)
    }
    private fun install(a:Activity,asset:Asset) {
        if(downloading)return
        downloading=true
        thread {
            var failure="Could not verify Companion. Keep your installed copy."
            val apk=runCatching {
                val dir=File(a.cacheDir,"verified-updates")
                dir.mkdirs()
                val file=File(dir,"companion-${asset.code}.apk")
                dir.listFiles()?.filter { it!=file }?.forEach { it.delete() }
                val tmp=File.createTempFile("download",".apk",a.cacheDir)
                try {
                    download(asset,tmp)
                    val pm=a.packageManager
                    val flags=PackageManager.GET_SIGNATURES
                    val old=pm.getPackageInfo(a.packageName,flags)
                    val next=requireNotNull(pm.getPackageArchiveInfo(tmp.path,flags))
                    require(next.packageName==a.packageName && next.versionCode==asset.code && next.versionCode>old.versionCode)
                    if(next.signatures.isNullOrEmpty() || !next.signatures.contentEquals(old.signatures)) {
                        failure="Different signing key. Keep the installed app. This APK cannot update it."
                        error("Certificate mismatch")
                    }
                    check(tmp.renameTo(file))
                    file
                } finally { tmp.delete() }
            }.getOrNull()
            a.runOnUiThread {
                downloading=false
                if(a.isFinishing || a.isDestroyed)return@runOnUiThread
                if(apk==null) {
                    AlertDialog.Builder(a).setTitle("Update stopped").setMessage(failure).setPositiveButton("OK",null).show()
                    return@runOnUiThread
                }
                runCatching {
                    if(!a.packageManager.canRequestPackageInstalls()) {
                        AlertDialog.Builder(a).setTitle("Install Companion update")
                            .setMessage("Allow installs from Civic Companion in Android settings, then choose Update phone again.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Settings") { _,_->
                                runCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.packageName))) }
                            }.show()
                    } else {
                        val uri=FileProvider.getUriForFile(a,a.packageName+".updates",apk)
                        a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }.onFailure { Toast.makeText(a,"Android installer unavailable",Toast.LENGTH_LONG).show() }
            }
        }
    }
}
