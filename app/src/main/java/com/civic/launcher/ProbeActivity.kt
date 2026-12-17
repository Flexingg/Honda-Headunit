package com.civic.launcher

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.text.method.ScrollingMovementMethod
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostic dump for finding the head unit's internal vehicle/climate
 * service once ADB access is available (see docs/HACKING.md).
 *
 * Launch via Settings -> Diagnostic probe, or:
 *   adb shell am start -n com.civic.launcher/.ProbeActivity
 *
 * Everything here is read-only recon: build/vendor props, root check,
 * Honda/Mitsubishi packages with APK paths & exported components,
 * binder services WITH AIDL interface descriptors (via IBinder.getInterfaceDescriptor),
 * /system/framework & /system/app inventory, input devices (steering wheel),
 * running services, /dev nodes, open sockets, and mounts.
 */
class ProbeActivity : Activity() {
    private lateinit var out: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        out = text("Running recon…", 11f, face = android.graphics.Typeface.MONOSPACE).apply {
            setSingleLine(false)
            ellipsize = null
            setTextIsSelectable(true)
            movementMethod = ScrollingMovementMethod()
        }
        val header = row(
            pill("‹", 44) { finish() },
            text("Probe", 22f, face = MEDIUM),
            View(this).weight(1f),
            pill("↻", 44) { run() },
            pill("⤓", 44) { save() }
        )
        glassScreen(col(
            header,
            glass(ScrollView(this).apply { addView(out, LinearLayout.LayoutParams(-1, -2)) }, 10)
                .weight(1f, false, 6)
        ).apply { setPadding(dp(10), dp(10), dp(10), dp(10)) })
        run()
    }

    private fun run() {
        out.text = "Running read-only recon on background thread…"
        Thread({
            val sb = StringBuilder()
            section(sb, "build") { buildProps() }
            section(sb, "vendor / vehicle system props") { vendorProps() }
            section(sb, "root") { rootCheck() }
            section(sb, "packages matching vehicle/climate/CAN keywords (+ APK paths & components)") { packages() }
            section(sb, "binder services + AIDL interface descriptors") { binderServices() }
            section(sb, "/system/framework & /system/app") { systemFiles() }
            section(sb, "input devices (/proc/bus/input/devices)") { procFile("/proc/bus/input/devices") }
            section(sb, "running services (ActivityManager)") { runningServices() }
            section(sb, "/dev nodes") { devNodes() }
            section(sb, "/proc/net/unix") { procFile("/proc/net/unix") }
            section(sb, "/proc/net/tcp") { procFile("/proc/net/tcp") }
            section(sb, "mounts") { mounts() }
            section(sb, "all packages") { allPackages() }
            val result = sb.toString()
            runOnUiThread { out.text = result }
        }, "probe").start()
    }

    private fun section(sb: StringBuilder, title: String, body: () -> String) {
        sb.append("\n== ").append(title).append(" ==\n")
        sb.append(try { body() } catch (e: Throwable) { "error: $e" }).append("\n")
    }

    // ---- individual probes ----

    private fun buildProps(): String {
        val keys = listOf(
            "ro.build.fingerprint", "ro.build.version.release", "ro.build.version.sdk",
            "ro.product.model", "ro.product.manufacturer", "ro.hardware",
            "ro.secure", "ro.debuggable", "service.adb.tcp.port"
        )
        val props = keys.joinToString("\n") { "$it = ${getprop(it)}" }
        return "$props\ngetenforce = ${exec("getenforce")}"
    }

    private fun vendorProps(): String {
        val raw = exec("getprop")
        val propKeys = listOf("honda", "mitsu", "andromeda", "hvac", "can", "vehicle", "car", "mcu", "usb", "adb", "da.", "displayaudio")
        val lines = raw.lines().filter { line ->
            val l = line.lowercase(Locale.US)
            propKeys.any { l.contains(it) }
        }
        return if (lines.isEmpty()) "(no matching props)" else lines.joinToString("\n")
    }

    private fun rootCheck(): String =
        "which su: ${exec("which su")}\nid: ${exec("id")}\nsu -c id: ${exec("su -c id")}"

    private val keywords = listOf(
        "honda", "mitsubishi", "andromeda", "climate", "hvac", "vehicle",
        "can", "diag", "obd", "vci", "body", "ecu", "bus", "audio", "radio", "meter", "camera", "steer"
    )

    private fun packages(): String {
        val flags = PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or
            PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS
        val all = packageManager.getInstalledPackages(flags)
        val hits = all.filter { pkg ->
            val n = pkg.packageName.lowercase(Locale.US)
            keywords.any { n.contains(it) }
        }
        if (hits.isEmpty()) return "(no package name matched — check 'all packages' below)"
        return hits.joinToString("\n\n") { pkg ->
            val sb = StringBuilder()
            sb.append("${pkg.packageName}  (uid=${pkg.applicationInfo?.uid})\n")
            sb.append("  apk: ${pkg.applicationInfo?.sourceDir}\n")
            val svcs = pkg.services?.map { "${it.name} [exp=${it.exported}, perm=${it.permission ?: "none"}]" }.orEmpty()
            if (svcs.isNotEmpty()) sb.append("  services:\n    ").append(svcs.joinToString("\n    ")).append("\n")
            val rcvs = pkg.receivers?.map { "${it.name} [exp=${it.exported}, perm=${it.permission ?: "none"}]" }.orEmpty()
            if (rcvs.isNotEmpty()) sb.append("  receivers:\n    ").append(rcvs.joinToString("\n    ")).append("\n")
            val provs = pkg.providers?.map { "${it.authority} (${it.name}) [exp=${it.exported}]" }.orEmpty()
            if (provs.isNotEmpty()) sb.append("  providers:\n    ").append(provs.joinToString("\n    ")).append("\n")
            val acts = pkg.activities?.filter { it.exported }?.map { it.name }.orEmpty()
            if (acts.isNotEmpty()) sb.append("  exported activities:\n    ").append(acts.joinToString("\n    "))
            sb.toString().trimEnd()
        }
    }

    private fun allPackages(): String =
        packageManager.getInstalledPackages(0).map { it.packageName }.sorted().joinToString("\n")

    /**
     * Full binder service registry via hidden android.os.ServiceManager, plus
     * IBinder.getInterfaceDescriptor() to reveal exact AIDL package/class names
     * without needing root.
     */
    private fun binderServices(): String = try {
        val cls = Class.forName("android.os.ServiceManager")
        val listM = cls.getMethod("listServices")
        val getM = cls.getMethod("getService", String::class.java)
        @Suppress("UNCHECKED_CAST")
        val names = (listM.invoke(null) as Array<String>).sorted()
        names.joinToString("\n") { name ->
            val desc = try {
                val b = getM.invoke(null, name) as? IBinder
                b?.interfaceDescriptor ?: "(null)"
            } catch (e: Throwable) {
                "(err: ${e.javaClass.simpleName})"
            }
            "$name  ->  $desc"
        }
    } catch (e: Throwable) {
        "reflection failed: $e"
    }

    private fun systemFiles(): String {
        fun listDir(path: String): String {
            val f = File(path)
            val list = f.listFiles()?.map { it.name }?.sorted() ?: return "(cannot list $path)"
            return list.joinToString("\n")
        }
        return "-- /system/framework --\n${listDir("/system/framework")}\n\n" +
            "-- /system/app --\n${listDir("/system/app")}"
    }

    private fun runningServices(): String {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        return am.getRunningServices(200).joinToString("\n") {
            "${it.service.packageName}/${it.service.className}  pid=${it.pid}"
        }
    }

    private fun devNodes(): String {
        val f = File("/dev")
        val files = f.listFiles()
            ?: return "(cannot list /dev — ${if (f.canRead()) "empty" else "no read permission"})"
        return files.sortedBy { it.name }.joinToString("\n") {
            "${it.name}  r=${it.canRead()} w=${it.canWrite()}"
        }
    }

    private fun procFile(path: String): String = try {
        File(path).readLines().joinToString("\n")
    } catch (e: Throwable) {
        "error reading $path: $e"
    }

    private fun mounts(): String = procFile("/proc/mounts").ifBlank { exec("mount") }

    private fun getprop(key: String) = exec("getprop $key").trim()

    private fun exec(cmd: String): String = try {
        val p = Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", cmd))
        val stdout = p.inputStream.bufferedReader().readText()
        val stderr = p.errorStream.bufferedReader().readText()
        p.waitFor()
        (stdout + stderr).trim().ifBlank { "(empty)" }
    } catch (e: Throwable) {
        "exec failed: $e"
    }

    private fun save() {
        try {
            val dir = File(Environment.getExternalStorageDirectory(), "civic-probe")
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val file = File(dir, "probe-$stamp.txt")
            file.writeText(out.text.toString())
            Toast.makeText(this, "Saved: ${file.absolutePath}", Toast.LENGTH_LONG).show()
        } catch (e: Throwable) {
            Toast.makeText(this, "Save failed: $e", Toast.LENGTH_LONG).show()
        }
    }
}
