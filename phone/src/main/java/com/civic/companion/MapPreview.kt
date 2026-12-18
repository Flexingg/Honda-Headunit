package com.civic.companion

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.*
import android.media.ImageReader
import android.media.projection.*
import android.os.*
import com.civic.shared.PreviewFrame
import java.io.ByteArrayOutputStream

/** Android's user-approved capture only. Nothing is written to storage. */
@android.annotation.TargetApi(34)
class MapPreview : Service() {
    companion object {
        const val REQUEST = 751
        @Volatile var active = false
            private set
        @Volatile var frame: ByteArray? = null
            private set
        @Volatile var requested = false
        fun ask(a: Activity) {
            AlertDialog.Builder(a).setTitle("Share a map while parked")
                .setMessage("Choose A single app and select your map on the next screen. Cancel if only entire screen is offered. Whatever you select can appear on your Honda, including addresses. Preview is delayed. Use your phone for live guidance.")
                .setNegativeButton("Cancel",null).setPositiveButton("Choose app") { _,_ ->
                    val mgr = a.getSystemService(MediaProjectionManager::class.java)
                    mgr?.let { a.startActivityForResult(it.createScreenCaptureIntent(),REQUEST) }
                }.show()
        }
    }
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("MapPreview")
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    @Volatile private var closed = false
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if (projection != null) return START_NOT_STICKY
        try {
            val nm = getSystemService(NotificationManager::class.java)!!
            nm.createNotificationChannel(NotificationChannel("map","Map preview",NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this,42,Intent(this,PhoneActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
            val note = Notification.Builder(this,"map").setContentTitle("Sharing a preview with Honda")
                .setContentText("Open Companion to stop").setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentIntent(open).setOngoing(true).build()
            startForeground(42,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            check(LinkService.preview != null && Build.VERSION.SDK_INT >= 34)
            val data = requireNotNull(intent?.getParcelableExtra("consent",Intent::class.java))
            val session = getSystemService(MediaProjectionManager::class.java)!!
                .getMediaProjection(Activity.RESULT_OK,data) ?: error("No consent")
            projection = session
            session.registerCallback(object: MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            },main)
            val sink = ImageReader.newInstance(480,480,PixelFormat.RGBA_8888,3)
            reader = sink
            worker.start()
            var next = 0L
            sink.setOnImageAvailableListener({ stream ->
                runCatching {
                    stream.acquireLatestImage()?.use { image ->
                        val now = SystemClock.elapsedRealtime()
                        if (closed || now < next || (!requested && frame != null)) return@use
                        next = now + 1500
                        val plane = image.planes.first()
                        if (plane.pixelStride != 4) return@use
                        val padded = Bitmap.createBitmap(plane.rowStride/4,480,Bitmap.Config.ARGB_8888)
                        try {
                            padded.copyPixelsFromBuffer(plane.buffer)
                            val square = Bitmap.createBitmap(padded,0,0,480,480)
                            try {
                                val out = ByteArrayOutputStream()
                                for (q in intArrayOf(78,55,32)) {
                                    out.reset()
                                    if (square.compress(Bitmap.CompressFormat.JPEG,q,out) && out.size()<=PreviewFrame.MAX) {
                                        val jpeg = out.toByteArray()
                                        main.post { if (!closed) frame = jpeg }
                                        break
                                    }
                                }
                            } finally { if (square !== padded) square.recycle() }
                        } finally { padded.recycle() }
                    }
                }.onFailure { if (!closed) main.post { stopSelf() } }
            },Handler(worker.looper))
            display = session.createVirtualDisplay("Civic map preview",480,480,
                resources.configuration.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                sink.surface,null,main)
            check(display != null)
            active = true
        } catch (_: Exception) { stopSelf() }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        closed = true
        active = false
        requested = false
        frame = null
        display?.release()
        reader?.close()
        projection?.stop()
        if (worker.isAlive) worker.quitSafely()
        super.onDestroy()
    }
}
