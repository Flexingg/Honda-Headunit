package com.civic.companion

import android.Manifest.permission.*
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import com.civic.shared.albumAccent
import android.os.*
import android.provider.Settings
import android.widget.*
import android.util.AtomicFile
import java.io.File

class PhoneActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("link", MODE_PRIVATE) }
    private lateinit var status: TextView
    private val report by lazy { File(filesDir, "CivicDiscovery.txt") }
    private lateinit var reportStatus: TextView
    private val ice = 0xff83dcff.toInt()
    private val soft = 0xffb4c6da.toInt()
    private val night = 0xff060b14.toInt()
    private fun dp(n: Int) = (resources.displayMetrics.density*n+.5f).toInt()
    private fun surface(a: Int,b: Int=a,r: Int=24) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(a,b)).apply {
            cornerRadius = dp(r).toFloat()
        }
    private fun stack() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.add(v: View, gap: Int=0) {
        addView(v,LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(gap) })
    }
    private fun LinearLayout.card(top: Int=0xff101d2e.toInt()) = stack().also {
        it.background = surface(top,0xff0e1726.toInt())
        it.setPadding(dp(18),dp(18),dp(18),dp(18))
        add(it,14)
    }
    private fun LinearLayout.line(s: String,size: Int=15,color: Int=Color.WHITE,gap: Int=0,bold: Boolean=false) =
        TextView(this@PhoneActivity).also {
            it.text = s
            it.textSize = size.toFloat()
            it.setTextColor(color)
            if (bold) it.typeface = Typeface.DEFAULT_BOLD
            if (size==12) it.letterSpacing = .11f
            add(it,gap)
        }
    private fun LinearLayout.action(s: String, primary: Boolean=false, click: ()->Unit) =
        Button(this@PhoneActivity).also {
            it.isAllCaps = false
            it.text = s
            it.textSize = 15f
            it.setTextColor(if (primary) night else ice)
            it.backgroundTintList = null
            it.background = RippleDrawable(ColorStateList.valueOf(0x44ffffff),
                surface(if (primary) ice else 0xff1b3047.toInt(),r=16),null)
            it.setPadding(dp(10),dp(12),dp(10),dp(12))
            it.minimumHeight = dp(50)
            it.setOnClickListener { click() }
            add(it,12)
        }
    private lateinit var paintLive: () -> Unit
    private val refresh = object : Runnable {
        override fun run() { paintLive(); status.postDelayed(this,600) }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = night
        window.navigationBarColor = night
        val body = stack().apply { setPadding(dp(18),dp(20),dp(18),dp(40)) }
        body.line("CIVIC   /   COMPANION",12,ice,bold=true)
        val hero = body.card(0xff123b62.toInt())
        status = hero.line("",27,bold=true)
        val details = hero.line("",14,soft,4)
        hero.addView(ImageView(this).apply {
            setImageResource(R.drawable.civic_race)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },-1,dp(132))
        val start = hero.action("Connect to paired Honda",true) { connect() }
        val stop = hero.action("Stop sharing") { stopService(Intent(this,LinkService::class.java)) }
        val request = body.card(0xff104553.toInt())
        request.line("FROM HONDA",12,ice,bold=true)
        val address = request.line("",19,Color.WHITE,8,true)
        fun dismiss() {
            LinkService.pending = null
            getSystemService(NotificationManager::class.java)?.cancel(27)
            request.visibility = View.GONE
        }
        val accept = request.action("Open destination",true) {
            LinkService.pending?.takeIf { it == address.text.toString() }?.let {
                Routes.navigate(this,it)
                dismiss()
            }
        }
        request.action("Dismiss") { dismiss() }
        val recap=body.card()
        recap.line("LAST DRIVE",12,ice,bold=true)
        val brief=recap.line("",16,Color.WHITE,6)
        recap.action("View journal and replay") { Logbook.browse(this) }
        val audio = body.card()
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        audio.add(row)
        val image = ImageView(this).apply {
            background = surface(0xff233449.toInt(),r=14)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        row.addView(image,dp(82),dp(82))
        val meta = stack().apply { setPadding(dp(14),0,0,0) }
        row.addView(meta,LinearLayout.LayoutParams(0,-2,1f))
        val label = meta.line("",12,ice,bold=true)
        val song = meta.line("",20,Color.WHITE,4,true)
        val artist = meta.line("",15,soft,2)
        listOf(song,artist).forEach { it.maxLines = 2; it.ellipsize = android.text.TextUtils.TruncateAt.END }
        val progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        audio.add(progress,12)
        val nav = body.card()
        val provider = nav.line("NAVIGATION",12,ice,bold=true)
        val turn = nav.line("",20,Color.WHITE,6,true)
        val street = nav.line("",15,soft,3)
        val travel = body.card()
        travel.line("Drive",21,bold=true)
        val suggested=travel.action("Suggested destination") {
            Logbook.suggested(this)?.let { Routes.navigate(this,it) }
        }
        val current = travel.line("",16,ice,8,true)
        val weather = travel.line("",15,soft,6)
        val routeApp = travel.action("Navigation app") { Routes.choose(this) }
        travel.action("Find a destination") { Routes.destination(this,false) }
        travel.action("Check destination weather") { Routes.destination(this,true) }
        val stream = travel.action("Share map preview") {
            if (MapPreview.active) stopService(Intent(this,MapPreview::class.java))
            else if (Build.VERSION.SDK_INT >= 34) MapPreview.ask(this)
        }
        val removeWeather = travel.action("Clear weather") { Routes.clear(this) }
        val pin = travel.line("",14,soft,10)
        val find = travel.action("Show parking pin") {
            prefs.getString("pin",null)?.let { Routes.navigate(this,it,true) }
        }
        val removePin = travel.action("Forget parking pin") {
            prefs.edit().remove("pin").remove("pinWhen").apply()
        }
        travel.action("Drive journal") { Logbook.browse(this) }
        val serviceDue=travel.line("",16,0xffffc27d.toInt(),12,true)
        travel.action("Maintenance and odometer") { Maintenance.show(this) }
        val sharing = body.card()
        sharing.line("Sharing",21,bold=true)
        sharing.line("Battery level is shared when connected. Reconnect after enabling an option. Turning one off stops sharing.",14,soft,6)
        fun option(key: String, caption: String,enable: ()->Unit): TextView {
            val toggle = Switch(this).apply {
                text = caption
                textSize = 17f
                setTextColor(Color.WHITE)
                setPadding(0,dp(9),0,dp(5))
                minimumHeight = dp(48)
                switchPadding = dp(8)
                isChecked = prefs.getBoolean(key,key=="retry")
                thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(ice,soft))
                trackTintList = ColorStateList.valueOf(0xff35516c.toInt())
                setOnCheckedChangeListener { _,on ->
                    prefs.edit().putBoolean(key,on).apply()
                    if (!on) stopService(Intent(this@PhoneActivity, LinkService::class.java))
                    else enable()
                    paintLive()
                }
            }
            sharing.add(toggle,5)
            return sharing.line("",14,soft)
        }
        fun access() { runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        val gps = option("gps","GPS speed") {
            requestPermissions(arrayOf(ACCESS_COARSE_LOCATION,ACCESS_FINE_LOCATION),2)
        }
        option("retry","Reconnect after a drop") {}.text = "Retry the chosen Honda up to six times per interruption."
        option("record","Record trips") {}.text = "Requires GPS speed. Keeps 20 summaries locally and shares live distance and time with the Honda."
        option("motion","Acceleration and G-force") {}.text = "Requires trip recording and a mounted phone with linear acceleration. Measures phone motion."
        option("trace","Private route replay") {}.text="Save local GPS points and speed with recorded drives. Clear saved drives in Drive journal."
        option("songs","Listening history") {}.text="Keep track titles and artists with session summaries when sharing music."
        option("predict","Learn destinations") {}.text="Learn from up to 80 places opened in Companion. Suggestions use day and time."
        sharing.action("Forget learned places") { prefs.edit().remove("recentPlaces").apply() }
        option("park","Remember parking") {}.text = "Requires GPS speed. Save a possible parking pin on this phone when the link ends after a stop."
        sharing.line("Notification access is broad. The companion uses it for music and directions from the selected app, which can include addresses. Messages and GPS coordinates stay off the Honda.",14,soft,18)
        option("fft","Playback visualizer") {
            requestPermissions(arrayOf(RECORD_AUDIO),9)
        }.text="Android requires audio permission for the output mix. Only band levels go to the Honda. No microphone input or stored audio."
        option("assistant","Allow Honda assistant shortcut") {}.text="Opens your phone assistant, or shows a notification if Companion is in the background."
        val music = option("music","Music · Spotify first") { access() }
        val maps = option("maps","Navigation directions") { access() }
        sharing.action("Review notification access") { access() }
        val account = body.card()
        account.line("Spotify queue",21,bold=true)
        val info = account.line("",14,soft,6)
        val link = account.action("Link Spotify") { SpotifyQueue.configure(this) }
        val updates=body.card(0xff112b46.toInt())
        updates.line("Civic updates",21,bold=true)
        val versions=updates.line("",15,ice,8)
        val updateNote=updates.line("",14,soft,6)
        updates.action("Check GitHub for both apps",true) { AppUpdates.check(this,true) }
        updates.add(CheckBox(this).apply {
            text="Check daily when Companion opens"
            isChecked=prefs.getBoolean("dailyUpdates",false)
            setOnCheckedChangeListener { _,checked ->
                prefs.edit().putBoolean("dailyUpdates",checked).apply()
                if(checked) AppUpdates.daily(this@PhoneActivity)
            }
        })
        updates.action("Wireless launcher update") { UpdateSender.menu(this) }
        val ownBuild=packageManager.getPackageInfo(packageName,0).versionCode
        val engine=body.card()
        engine.line("OBD discovery",21,bold=true)
        engine.line("Bluetooth Classic ELM327  ·  Read only",14,ice,6)
        val obdStatus=engine.line("",15,soft,10)
        val obdButton=engine.action("Scan adapter") { EngineReader.choose(this) }
        val obdReport=engine.line("",14,soft,10)
        engine.action("Share last scan") {
            val reportText=prefs.getString("engineReport",null)
            if(reportText==null) Toast.makeText(this,"Scan an adapter first",Toast.LENGTH_SHORT).show()
            else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type="text/plain"
                putExtra(Intent.EXTRA_TEXT,reportText)
            },"Share OBD report"))
        }
        val records = body.card()
        records.line("Vehicle discovery",21,bold=true)
        reportStatus = records.line("",14,soft,6)
        val share = records.action("Share latest report") {
            val data = runCatching { AtomicFile(report).readFully() }.getOrNull()
            if (data == null) Toast.makeText(this, "Send a report from Vehicle Discovery first", Toast.LENGTH_LONG).show()
            else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Civic Discovery")
                putExtra(Intent.EXTRA_TEXT, String(data, Charsets.UTF_8))
            }, "Share report"))
        }
        val save = records.action("Save latest report as TXT") {
            if (report.exists()) startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                type = "text/plain"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_TITLE, "CivicDiscovery.txt")
            }, 7) else Toast.makeText(this, "No report received", Toast.LENGTH_SHORT).show()
        }

        body.line("While parked, pair with your own Honda. On the launcher, select this phone under Phone & audio → Companion. Audio uses Honda Bluetooth or Android Auto.",14,soft,20)
        var lastArt: ByteArray? = null
        fun enabled(k: String) = prefs.getBoolean(k,false)
        fun readiness(k: String,active: Boolean?,ready: Boolean,waiting: String): String = when {
            !enabled(k) -> "Off"
            SessionAccess.listener == null -> "Check notification access"
            active != true -> "Ready for next connection"
            ready -> "Sharing now"
            else -> waiting
        }
        var nextRefresh=0L
        paintLive = {
            versions.text="Companion  ·  $ownBuild\nLauncher  ·  "+(LinkService.launcherBuild?.toString() ?: "Connect an updated Honda")
            updateNote.text=AppUpdates.summary(this,ownBuild)
            obdStatus.text=EngineReader.note
            obdButton.text=if(EngineReader.running) "Stop reader" else "Scan adapter"
            obdReport.text=prefs.getString("engineReport","")
            val live = LinkService.preview
            stream.visibility = if (Build.VERSION.SDK_INT >= 34 && live != null) View.VISIBLE else View.GONE
            stream.text = if (MapPreview.active) "Stop map preview" else "Share map preview"
            val chosen = Routes.label(this)
            provider.text = chosen.uppercase()
            routeApp.text = "Navigation  ·  "+chosen
            brief.text=prefs.getString("lastDrive","")
            recap.visibility=if(live==null && brief.text.isNotBlank()) View.VISIBLE else View.GONE
            if(SystemClock.elapsedRealtime()>=nextRefresh) {
                nextRefresh=SystemClock.elapsedRealtime()+2000L
                serviceDue.text=Maintenance.alert(this)
                serviceDue.visibility=if(serviceDue.text.isNotBlank()) View.VISIBLE else View.GONE
                val prediction=Logbook.suggested(this)
                suggested.visibility=if(prediction==null) View.GONE else View.VISIBLE
                suggested.text="Suggested  ·  "+prediction.orEmpty()
            }
            val receivedAddress = LinkService.pending
            request.visibility = if (receivedAddress == null) View.GONE else View.VISIBLE
            address.text = receivedAddress
            accept.text = "Open in "+chosen
            current.text = LinkService.tripLine
            current.visibility = if (current.text.isBlank()) View.GONE else View.VISIBLE
            weather.text = Routes.weather(this)
            weather.visibility = if (weather.text.isBlank()) View.GONE else View.VISIBLE
            removeWeather.visibility = weather.visibility
            pin.visibility = if (prefs.contains("pin")) View.VISIBLE else View.GONE
            find.visibility = pin.visibility
            removePin.visibility = pin.visibility
            if (pin.visibility == View.VISIBLE) pin.text = "Possible parking spot  ·  "+
                java.text.DateFormat.getDateTimeInstance().format(java.util.Date(prefs.getLong("pinWhen",0)))

            info.text = SpotifyQueue.status(this)
            link.text = if (SpotifyQueue.linked(this)) "Disconnect Spotify" else "Link Spotify" 
            val connecting = LinkService.status.startsWith("Connecting") || LinkService.status.startsWith("Reconnecting")
            status.text = when {
                live != null -> "Connected"
                connecting -> LinkService.status
                else -> "My Honda Civic"
            }
            details.text = when {
                live != null -> "●  Bluetooth connected   ·   Sharing with Honda"
                connecting -> "Waiting for the launcher"
                else -> LinkService.status
            }
            details.setTextColor(if (live != null) 0xff8bf2cb.toInt() else soft)
            start.visibility = if (connecting || live != null) View.GONE else View.VISIBLE
            stop.visibility = if (start.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            val media = live?.takeIf { it.title != null && enabled("music") }
            audio.visibility = if (media == null) View.GONE else View.VISIBLE
            if (lastArt !== media?.cover) {
                lastArt = media?.cover
                val bitmap = lastArt?.let { BitmapFactory.decodeByteArray(it,0,it.size) }
                image.setImageBitmap(bitmap)
                val accent = bitmap?.let { albumAccent(it,ice) } ?: ice
                label.setTextColor(accent)
                progress.progressTintList = ColorStateList.valueOf(accent)
                audio.background = surface(Color.rgb(Color.red(accent)/4,Color.green(accent)/4,Color.blue(accent)/4),0xff0d1420.toInt())
            }
            image.visibility = if (lastArt == null) View.GONE else View.VISIBLE
            label.text = if (media?.playing == true) "NOW PLAYING" else "PAUSED"
            song.text = media?.title?.ifBlank { "Phone music" }
            artist.text = media?.artist
            progress.visibility = if (media != null && media.duration>0 && media.position>=0) {
                progress.progress = (1000.0*media.position/media.duration).toInt()
                View.VISIBLE
            } else View.GONE
            val guide = live?.guide?.takeIf { enabled("maps") }
            nav.visibility = if (guide == null) View.GONE else View.VISIBLE
            turn.text = guide?.first
            street.text = guide?.second
            gps.text = when {
                !enabled("gps") -> "Off"
                checkSelfPermission(ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED -> "Precise location required"
                live == null -> "Ready for next connection"
                !live.gpsEnabled -> "Enable location and reconnect"
                live.speed == null -> "Waiting for GPS"
                else -> "Sharing now  ·  %.1f mph".format(live.speed / 1.609344)
            }
            music.text = readiness("music",live?.mediaEnabled,media!=null,"Waiting for music")
            maps.text = readiness("maps",live?.mapsEnabled,guide!=null,"Waiting for a route")
            val received = report.exists()
            reportStatus.text = if (received) "Received " +
                java.text.DateFormat.getDateTimeInstance().format(java.util.Date(report.lastModified()))
                else "Choose Send to phone in Vehicle Discovery to receive a report here."
            share.visibility = if (received) View.VISIBLE else View.GONE
            save.visibility = share.visibility
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(night); addView(body) })
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code == UpdateSender.PICK && result == RESULT_OK) { data?.data?.let { UpdateSender.prepare(this,it) }; return }
        if (code == MapPreview.REQUEST && result == RESULT_OK && data != null &&
            Build.VERSION.SDK_INT >= 34 && LinkService.preview != null) {
            startForegroundService(Intent(this,MapPreview::class.java).putExtra("consent",data))
            return
        }
        if (code != 7 || result != RESULT_OK) return
        val uri = data?.data ?: return
        val msg = runCatching {
            requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(AtomicFile(report).readFully()) }
            "Report saved"
        }.getOrDefault("Unable to save report")
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    override fun onResume() { super.onResume(); VoiceActivity.foreground=this; refresh.run(); AppUpdates.daily(this) }
    override fun onPause() { VoiceActivity.foreground=null; status.removeCallbacks(refresh); super.onPause() }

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
