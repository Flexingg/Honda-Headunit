package com.civic.launcher

import com.civic.shared.Dashboard
import com.civic.shared.DashboardState
import com.civic.shared.Panel
import com.civic.shared.NavMode
import com.civic.shared.Maneuver
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeActivity : Activity() {
    private lateinit var navTitle: TextView
    private lateinit var navDetail: TextView
    private val options by lazy { getSharedPreferences("dashboard",0) }
    private val navMode get() = NavMode.values().getOrNull(options.getInt("nav",0)) ?: NavMode.MINIMAL
    private lateinit var banner: View
    private lateinit var instruction: TextView
    private lateinit var secondary: TextView
    private lateinit var arrow: TextView
    private lateinit var bannerClock: TextView
    private val dashboard = DashboardState()
    private var rendered: Dashboard? = null
    private val expirePause = Runnable { renderLayout() }
    private lateinit var top: View
    private lateinit var focusBar: View
    private lateinit var focusClock: TextView
    private lateinit var focusTitle: TextView
    private lateinit var cluster: View
    private lateinit var side: View
    private lateinit var sideGap: View
    private lateinit var middleGap: View
    private lateinit var maps: View
    private lateinit var music: Sleeve
    private lateinit var carArt: StudioCar
    private lateinit var briefGuide: View
    private lateinit var mapImage: ImageView
    private lateinit var fullGuide: android.widget.ScrollView
    private lateinit var guideHeading: TextView
    private lateinit var guideBody: TextView
    private lateinit var shortcuts: View
    private lateinit var bottomGap: View
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var rpm: TextView
    private lateinit var rpmBar: RpmBarView
    private lateinit var speed: TextView
    private lateinit var speedUnit: TextView
    private lateinit var carLine: TextView
    private lateinit var obdState: TextView
    private lateinit var nightBtn: TextView
    private lateinit var dock: LinearLayout
    private var nightScrim: View? = null
    private var lastPinnedKey = ""
    private val content by lazy { build() }

    private lateinit var gauges:Instruments
    private lateinit var gaugeKey:TextView
    private lateinit var carBody:View
    private lateinit var scenery:Horizon
    private lateinit var routeLine:android.widget.ProgressBar
    private lateinit var tripLine:android.widget.ProgressBar
    private val progress=com.civic.shared.RouteProgress()
    private var percent:Int?=null
    private var accent=0
    private lateinit var badgeText:TextView
    private fun instrumentPanel() {
        val full=rendered?.focus==Panel.CAR
        val active=full && options.getBoolean("gauges",false)
        gaugeKey.visible(full)
        gaugeKey.text=if(active) "Car" else "Dials"
        gauges.visible(active)
        carBody.visible(!active)
        gauges.speed=speed.text.toString()
        gauges.unit=speedUnit.text.toString().trim()
        gauges.source=obdState.text.toString()
        val miles=options.getBoolean("miles",false)
        gauges.leftLabel=if (miles) "TRIP MI" else "PHONE %"
        gauges.left=if(miles) CompanionLink.drive.trip.substringBefore(" mi").takeIf {
            it.toFloatOrNull()!=null
        } ?: "--" else CompanionLink.battery?.toString() ?: "--"
        val useRevs=options.getBoolean("revs",false)
        gauges.rightLabel=if(useRevs) "RPM" else "ROUTE %"
        gauges.right=if(useRevs) rpm.text.toString().substringBefore(" ").toIntOrNull()?.toString() ?: "--"
            else percent?.toString() ?: "--"
        gauges.invalidate()
    }
    private fun appearance(t:MediaBridge.Track?=CompanionLink.track) {
        val tone=if(options.getBoolean("album",false) && t?.art!=null) music.tone else mode.accent
        if(tone==accent)return
        accent=tone
        gauges.accent=tone
        gauges.invalidate()
        for(v in listOf(badgeText,focusTitle,rpm,arrow,guideHeading,navTitle)) v.setTextColor(tone)
        if(mode==DisplayMode.RACE) speed.setTextColor(tone)
        for (section in listOf(shortcuts,top,focusBar)) {
            val group=section as android.view.ViewGroup
            for(i in 0 until group.childCount) (group.getChildAt(i) as? TextView)?.let { v ->
                if(v.isClickable && i!=0) v.setTextColor(tone)
            }
        }
        val panelColor=if(options.getBoolean("album",false)) android.graphics.Color.rgb(
            android.graphics.Color.red(tone)/10,android.graphics.Color.green(tone)/10,android.graphics.Color.blue(tone)/10) else mode.panel
        cluster.background=mode.surface(panelColor,px(1).coerceAtLeast(1))
        maps.background=mode.surface(panelColor,px(1).coerceAtLeast(1))
    }
    private fun optionsDialog() {
        val names=arrayOf("Startup lights and dial sweep","Dynamic skyline","Match dashboard to album","Show RPM on right dial","Show trip miles on left dial")
        val keys=arrayOf("welcome","sky","album","revs","miles")
        AlertDialog.Builder(this).setTitle("Appearance").setMultiChoiceItems(names,
            BooleanArray(keys.size){options.getBoolean(keys[it],it==0)}) { _,i,checked ->
                options.edit().putBoolean(keys[i],checked).apply()
                scenery.visible(options.getBoolean("sky",false))
                scenery.refresh()
                accent=0
                appearance()
                instrumentPanel()
            }.setPositiveButton("Done",null).show()
    }
    private val nativeData: NativeData by lazy { NativeData(this) { showNative() } }
    private fun showNative() {
        val data = nativeData
        carArt.speed(data.speed)
        speed.text = CarBus.speedValue(this, data.speed ?: Float.NaN)
        obdState.text = data.source
        carLine.setTextColor(0xFFBCD0E5.toInt())
        carLine.text = data.detail
        rpmBar.visibility = View.GONE
        val trip = CompanionLink.drive.trip
        rpm.text = if (options.getBoolean("trip",true) && trip.isNotEmpty()) trip else "Course   ${data.heading}       Altitude   ${data.altitude}"
        instrumentPanel()
    }

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            updateClock()
            NightMode.apply(this@HomeActivity, nightScrim)
            nightBtn.text = NightMode.glyph(this@HomeActivity)
        }
    }
    private val carListener: (CarData) -> Unit = listener@ { d ->
        rpmBar.visibility = View.VISIBLE
        obdState.text = d.state
        val connected = d.state == "OBD connected" || d.state == "OBD Simulator"
        carArt.speed(if (connected) d.speedKmh else null)
        val revs = if (connected) d.rpm else Float.NaN
        rpmBar.setRpm(revs)
        rpm.text = if (revs.isNaN()) "-- RPM" else "${revs.toInt()} RPM"
        instrumentPanel()
        if (!connected) {
            speed.text = "--"
            instrumentPanel()
            carLine.text = "Car stats unavailable"
            carLine.setTextColor(0xFFBCD0E5.toInt())
            return@listener
        }
        speed.text = CarBus.speed(this, d)
        instrumentPanel()
        speedUnit.text = " " + CarBus.speedUnit(this)
        if (d.alerts.isNotEmpty()) {
            carLine.text = "⚠ " + d.alerts.first()
            carLine.setTextColor(0xFFFFD43B.toInt())
        } else {
            carLine.text = "${CarBus.temp(this, d.coolantC)} coolant  ·  " +
                (if (d.volts.isNaN()) "--" else "%.1fV".format(d.volts))
            carLine.setTextColor(0xFFFFFFFF.toInt())
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        MediaBridge.register(this)
        if (!NativeData.enabled(this)) startService(Intent(this, ObdService::class.java))
        nightScrim = glassScreen(content)
        if(b==null && !welcomed && options.getBoolean("welcome",true)) {
            welcomed=true
            val intro=Welcome(this,mode)
            intro.setOnClickListener { intro.visibility=View.GONE }
            addContentView(intro,android.view.ViewGroup.LayoutParams(-1,-1))
            intro.postDelayed({ intro.visibility=View.GONE },1450)
        }
    }

    companion object { private var welcomed=false }
    private val mode by lazy { Prefs.displayMode(this) }
    private var themeId = -1
    private var lastWallpaper: String? = null
    private var resumedOnce = false

    override fun onResume() {
        super.onResume()
        val curWallpaper = Prefs.wallpaperPath(this)
        if (resumedOnce && (mode != Prefs.displayMode(this) || themeId != Prefs.theme(this) || lastWallpaper != curWallpaper)) {
            recreate(); return
        }
        resumedOnce = true
        themeId = Prefs.theme(this)
        lastWallpaper = curWallpaper
        NightMode.apply(this, nightScrim)
        nightBtn.text = NightMode.glyph(this)
        speedUnit.text = " " + CarBus.speedUnit(this)
        refreshDock()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(tick, f)
        updateClock()
        CompanionLink.onReply = ::reply
        CompanionLink.onBands = music::spectrum
        CompanionLink.onGuidance = ::showGuide
        showGuide()
        MediaBridge.listener = ::showTrack; showTrack(CompanionLink.track ?: MediaBridge.last)
        if (NativeData.enabled(this)) nativeData.start()
        else {
            CompanionLink.start(this)
            CarBus.add(carListener)
        }
    }

    override fun onPause() {
        content.removeCallbacks(expirePause)
        CompanionLink.wantPreview = false
        CompanionLink.onReply = null
        CompanionLink.onBands = null
        music.spectrum(ByteArray(0))
        CompanionLink.onGuidance = null
        carArt.speed(null)
        queueDialog?.dismiss()
        nativeData.stop()
        super.onPause()
        runCatching { unregisterReceiver(tick) }; MediaBridge.listener = null; CarBus.remove(carListener)
    }

    override fun onBackPressed() {
        if (rendered?.full == true) focus(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        focus(null)
    }

    private fun focus(panel: Panel?) {
        dashboard.open(panel)
        renderLayout()
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun TextView.resize(size: Int) {
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * scale)
    }

    private fun renderLayout() {
        val layout = dashboard.layout(android.os.SystemClock.elapsedRealtime())
        if (layout == rendered) return
        rendered = layout
        val full = layout.full
        top.visible(!full && !layout.banner)
        banner.visible(layout.banner)
        focusBar.visible(full)
        focusTitle.text = when (layout.focus) {
            Panel.CAR -> "Vehicle"
            Panel.MAPS -> "Route guidance"
            Panel.MUSIC -> "Now playing"
            null -> ""
        }
        shortcuts.visible(!full)
        bottomGap.visible(!full)
        dock.visible(!full && dock.childCount > 0)

        cluster.visible(layout.car)
        side.visible(layout.side)
        sideGap.visible(layout.side && layout.car)
        middleGap.visible(layout.stacked)
        maps.visible(layout.maps)
        music.visible(layout.music)

        instrumentPanel()
        val wideCar = !layout.side
        speed.resize(if (wideCar) 108 else 69)
        speedUnit.resize(if (wideCar) 23 else 16)
        carLine.resize(if (wideCar) 21 else 16)
        rpm.resize(if (wideCar) 20 else 16)

        val largeGuide = layout.focus == Panel.MAPS
        briefGuide.visible(!largeGuide)
        updateImage(largeGuide)
        fullGuide.visible(largeGuide)
        navTitle.resize(if (layout.stacked) 19 else 26)
        navDetail.resize(if (layout.stacked) 15 else 19)
        navTitle.maxLines = if (layout.stacked) 2 else 4
        navDetail.maxLines = if (layout.stacked) 2 else 4

        val largePlayer = layout.focus == Panel.MUSIC
        music.format(largePlayer,layout.stacked)
        queueKey.visible(largePlayer)
        listsKey.visible(largePlayer)
        saveKey.visible(largePlayer)
        if (!largePlayer) queueDialog?.dismiss()
    }

    private fun modeMenu() {
        AlertDialog.Builder(this).setTitle("Civic").setItems(arrayOf("Vehicle style","Wireless update","Appearance")) { _,i ->
            when(i) { 0 -> chooseDisplayMode { recreate() }; 1 -> Wireless.listen(this); else -> optionsDialog() }
        }.show()
    }

    private fun navOptions() {
        AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK).setTitle("Show guidance on Honda")
            .setSingleChoiceItems(NavMode.values().map { it.label }.toTypedArray(),navMode.ordinal) { dialog,i ->
                options.edit().putInt("nav",i).apply()
                dialog.dismiss()
                showGuide()
            }.show()
    }

    private fun layoutOptions() {
        val choices = arrayOf("Balanced","Larger car","Larger music & maps","Media on the left")
        AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK).setTitle("Dashboard layout")
            .setSingleChoiceItems(choices,options.getInt("layout",0)) { dialog,i ->
                options.edit().putInt("layout",i).apply()
                dialog.dismiss()
                recreate()
            }.show()
    }

    private fun driveInfo() {
        val d = CompanionLink.drive
        AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK).setTitle("Phone trip & weather")
            .setMessage(d.trip.ifBlank { "Enable trip recording and GPS in Companion." } + "\n\n" +
                d.weather.ifBlank { "Choose a destination town in Companion." })
            .setPositiveButton("Close",null).show()
    }

    private fun navigationMenu() {
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Navigation")
            .setItems(arrayOf("Guidance   /   "+navMode.label, "Dashboard layout", "Trip & destination weather",
                if (options.getBoolean("trip",true)) "Show course and altitude" else "Show phone trip in car panel",
                "Open maps app on Honda", "Home", "Work", "Saved places")) { _, i ->
                when (i) {
                    0 -> navOptions()
                    1 -> layoutOptions()
                    2 -> driveInfo()
                    3 -> options.edit().putBoolean("trip",!options.getBoolean("trip",true)).apply()
                    4 -> openMaps()
                    5 -> navigate(Prefs.home(this))
                    6 -> navigate(Prefs.work(this))
                    else -> showPlaces()
                }
            }.show()
    }



    private fun updateClock() {
        val now = Date()
        clock.text = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm", Locale.getDefault()).format(now)
        focusClock.text = clock.text
        bannerClock.text = clock.text
        scenery.refresh()
        date.text = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(now)
    }

    private fun updateImage(expanded: Boolean) {
        val preview = expanded && CompanionLink.previewLive && navMode != NavMode.PHONE
        CompanionLink.wantPreview = preview
        mapImage.visible(preview)
        mapImage.setImageBitmap(if (preview) CompanionLink.picture else null)
        guideHeading.resize(if (preview) 24 else 36)
        guideBody.resize(if (preview) 17 else 24)
    }

    private fun showGuide() {
        val guide = CompanionLink.guidance ?: if (CompanionLink.previewLive)
            ("Map preview" to "Tap for the shared phone view") else null
        val primary = guide?.first.orEmpty()
        val detail = guide?.second.orEmpty()
        scenery.refresh()
        percent=progress.update(CompanionLink.drive.source,CompanionLink.guidance?.first.orEmpty(),detail)
        for(line in listOf(routeLine,tripLine)) {
            line.visible(percent!=null)
            line.progress=percent ?: 0
        }
        instrumentPanel()
        val icon = Maneuver.icon(primary+" "+detail)
        arrow.visible(icon.isNotEmpty())
        arrow.text = icon
        instruction.text = primary
        secondary.text = detail
        secondary.visible(detail.isNotBlank())
        navTitle.text = if (icon.isEmpty()) primary else "$icon  $primary"
        navDetail.text = guide?.second.orEmpty()
        navDetail.visibility = if (guide?.second.isNullOrBlank()) View.GONE else View.VISIBLE
        val changed = guideHeading.text.toString() != guide?.first.orEmpty()
        guideHeading.text = guide?.first.orEmpty()
        val status = if (CompanionLink.previewLive) "Delayed preview  ·  Follow phone guidance" else ""
        guideBody.text = listOf(if (CompanionLink.guidance == null) "" else detail,percent?.let { "$it% since guidance began" }.orEmpty(),status,CompanionLink.drive.source,CompanionLink.drive.weather)
            .filter { it.isNotBlank() }.joinToString("\n\n")
        guideBody.visible(guideBody.text.isNotBlank())
        if (changed) fullGuide.scrollTo(0, 0)
        dashboard.guidance(!guide?.first.isNullOrBlank(),navMode)
        renderLayout()
        updateImage(rendered?.focus == Panel.MAPS)
    }

    private fun showTrack(t: MediaBridge.Track) {
        music.bind(t)
        appearance(t)
        val now = android.os.SystemClock.elapsedRealtime()
        dashboard.playback(t.playing, t !== MediaBridge.empty, now)
        content.removeCallbacks(expirePause)
        val delay = dashboard.remaining(now)
        if (delay > 0) content.postDelayed(expirePause, delay)
        renderLayout()
    }

    private fun toggleNightMode() {
        val next = when (Prefs.nightMode(this)) {
            NightMode.AUTO -> if (NightMode.isNight(this)) NightMode.DAY else NightMode.NIGHT
            NightMode.NIGHT -> NightMode.DAY
            else -> NightMode.NIGHT
        }
        Prefs.setNightMode(this, next)
        NightMode.apply(this, nightScrim)
        nightBtn.text = NightMode.glyph(this)
        Toast.makeText(this, NightMode.label(next) + " mode", Toast.LENGTH_SHORT).show()
    }

    private fun refreshDock() {
        val pkgs = Prefs.pinnedApps(this)
        val key = pkgs.joinToString(",")
        if (key == lastPinnedKey && dock.childCount == pkgs.size) return
        lastPinnedKey = key
        dock.removeAllViews()
        val pm = packageManager
        for (pkg in pkgs) {
            val intent = pm.getLaunchIntentForPackage(pkg) ?: continue
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            val label = pm.getApplicationLabel(info).toString()
            val icon = pm.getApplicationIcon(info)
            val iv = ImageView(this).apply {
                setImageDrawable(icon)
                layoutParams = LinearLayout.LayoutParams(px(26), px(26)).apply { rightMargin = px(8) }
            }
            val item = panel(row(iv, this.label(label, 14), gravity = Gravity.CENTER)) {
                runCatching { startActivity(intent) }.onFailure {
                    Toast.makeText(this, "Can't open $label", Toast.LENGTH_SHORT).show()
                }
            }
            dock.addView(item.weight(1f, true, 2))
        }
        dock.visible(dock.childCount > 0 && rendered?.full != true)
    }

    // Scale against the landscape display, including units with a non-mdpi density.
    private val scale by lazy {
        val m = resources.displayMetrics
        minOf(m.widthPixels / 800f, m.heightPixels / 480f)
    }

    private fun px(n: Int) = (n * scale + 0.5f).toInt()

    private fun label(value: String, size: Int, color: Int = -1) =
        text(value, face = MEDIUM).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * scale)
            setTextColor(color)
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun panel(child: View, action: () -> Unit) = android.widget.FrameLayout(this).apply {
        background = mode.surface(mode.panel, px(1).coerceAtLeast(1))
        setPadding(px(14), px(8), px(14), px(8))
        addView(child, android.widget.FrameLayout.LayoutParams(-1, -1))
        setOnClickListener { action() }
    }

    private fun key(caption: String, weight: Float = 1f, primary: Boolean = false,
                    action: () -> Unit): TextView {
        val button = label(caption, 16)
        button.gravity = Gravity.CENTER
        button.background = android.graphics.drawable.StateListDrawable().apply {
            val active = android.graphics.drawable.ColorDrawable(0xFF1166CA.toInt())
            addState(intArrayOf(android.R.attr.state_pressed), active)
            addState(intArrayOf(android.R.attr.state_focused),
                android.graphics.drawable.ColorDrawable(0xFF1166CA.toInt()))
            addState(intArrayOf(), mode.surface(
                if (primary) mode.primary else mode.keyFill, px(1).coerceAtLeast(1)))
        }
        button.setOnClickListener { action() }
        button.isFocusable = true
        button.weight(weight)
        (button.layoutParams as LinearLayout.LayoutParams).setMargins(px(2), 0, px(2), 0)
        return button
    }

    private fun View.band(height: Int): View = apply {
        layoutParams = LinearLayout.LayoutParams(-1, px(height))
    }

    private fun phoneAction(action:String) {
        Toast.makeText(this,if(CompanionLink.request(action)) "Request sent" else "Connect Companion or retry",Toast.LENGTH_SHORT).show()
    }
    private fun reply(r:com.civic.shared.Reply) {
        if(r.offset<0) { Toast.makeText(this,r.note,Toast.LENGTH_LONG).show(); return }
        if(r.entries.isEmpty() && !r.more) { Toast.makeText(this,"No playlists found",Toast.LENGTH_LONG).show(); return }
        val dialog=AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK)
            .setTitle("Spotify playlists  /  "+(r.offset/20+1))
            .setItems(r.entries.map { it.name }.toTypedArray()) { _,i ->
                val selected=r.entries[i]
                AlertDialog.Builder(this).setTitle(selected.name)
                    .setMessage("Play on the active Spotify device?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Play") { _,_-> phoneAction("play:"+selected.id) }.show()
            }.setNegativeButton("Close",null)
        if(r.more) dialog.setPositiveButton("Next") { _,_-> phoneAction("list:"+(r.offset+20)) }
        if(r.offset>0) dialog.setNeutralButton("Previous") { _,_-> phoneAction("list:"+(r.offset-20)) }
        dialog.show()
    }
    private lateinit var listsKey:TextView
    private lateinit var saveKey:TextView
    private lateinit var queueKey: TextView
    private var queueDialog: AlertDialog? = null

    private fun openQueue() {
        if (queueDialog != null) return
        val rows = col()
        val scroll = android.widget.ScrollView(this).apply {
            setBackgroundColor(0xff090f1a.toInt())
            addView(rows)
        }
        var previous: com.civic.shared.UpNext? = null
        fun render(list: com.civic.shared.UpNext) {
            if (previous == list) return
            previous = list
            rows.removeAllViews()
            rows.addView(label(list.note,17,mode.accent).apply {
                setSingleLine(false)
                setPadding(px(20),px(14),px(20),px(14))
            })
            list.rows.forEachIndexed { i,item ->
                rows.addView(row(label((i+1).toString(),18,mode.accent).apply {
                    gravity = Gravity.CENTER
                }.weight(1f),col(label(item.title,20),label(item.artist,16,0xffbed0e2.toInt()),
                    gravity=Gravity.CENTER_VERTICAL).weight(9f)).apply {
                    setPadding(0,0,px(14),0)
                    if (i%2 == 0) setBackgroundColor(0xff132136.toInt())
                }.band(64))
            }
            scroll.scrollTo(0,0)
        }
        val dialog = AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK)
            .setTitle("Up next").setView(scroll).setNegativeButton("Back",null).create()
        queueDialog = dialog
        dialog.setOnDismissListener {
            CompanionLink.onQueue = null
            queueDialog = null
        }
        render(com.civic.shared.UpNext(if (CompanionLink.track == null)
            "Connect Civic Companion and enable music sharing." else "Checking the phone queue…"))
        CompanionLink.onQueue = ::render
        dialog.show()
        dialog.window?.setLayout(px(690),px(430))
    }

    private fun build(): View {
        val blue = mode.accent
        val muted = 0xFFBCD0E5.toInt()
        clock = label("--:--", 29)
        date = label("", 15, muted)
        nightBtn = key(NightMode.glyph(this)) { toggleNightMode() }
        nightBtn.contentDescription = "Toggle day or night"
        focusTitle = label("", 20, blue).apply { gravity = Gravity.CENTER }
        focusClock = label("--:--", 23).apply { gravity = Gravity.CENTER }
        queueKey = key("Up next",1.35f) { openQueue() }
        listsKey=key("Playlists",1.45f) { phoneAction("list:0") }
        saveKey=key("Save",1.05f) { phoneAction("save:"+CompanionLink.track?.generation) }
        gaugeKey=key("Dials",1.3f) {
            options.edit().putBoolean("gauges",!options.getBoolean("gauges",false)).apply()
            instrumentPanel()
        }
        focusBar = row(
            key("Back", 1.3f, true) { focus(null) },
            focusTitle.weight(4.6f),
            listsKey,saveKey,queueKey,gaugeKey,
            focusClock.weight(1.3f)
        ).band(50)
        focusBar.visible(false)
        top = row(
            clock.weight(1.5f), date.weight(2.8f),
            key("Mode") { modeMenu() },
            nightBtn,
            key("Settings", 1.4f) { startActivity(Intent(this, SettingsActivity::class.java)) }
        ).band(50)

        arrow = label("",35,blue).apply { gravity = Gravity.CENTER }
        instruction = label("",21)
        secondary = label("",16,muted)
        bannerClock = label("",21).apply { gravity = Gravity.CENTER }
        fun progressLine() = android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max=100
            progressDrawable=android.graphics.drawable.ClipDrawable(android.graphics.drawable.ColorDrawable(blue),Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL)
            band(4)
            visibility=View.GONE
        }
        routeLine=progressLine()
        tripLine=progressLine()
        banner = row(arrow.weight(.65f),col(instruction,secondary,routeLine,gravity=Gravity.CENTER_VERTICAL).weight(6f),
            bannerClock.weight(1f)).apply {
            background = mode.surface(0xff0c2138.toInt(),px(1))
            setPadding(px(10),0,px(6),0)
            setOnClickListener { focus(Panel.MAPS) }
        }.band(50)
        banner.visible(false)

        val badge = label(mode.badge, 19, blue).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            if (mode != DisplayMode.PORSCHE) paint.textSkewX = -0.18f
        }
        badgeText=badge
        obdState = label("", 14, muted).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        carArt = StudioCar(this,mode)
        speed = label("--", 69).apply {
            gravity = Gravity.CENTER
            if (mode == DisplayMode.RACE) {
                paint.textSkewX = -0.12f
                setTextColor(blue)
            }
        }
        speedUnit = label("", 16, muted).apply { gravity = Gravity.CENTER }
        rpm = label("-- RPM", 16, blue)
        rpmBar = RpmBarView(this)
        carLine = label("", 16)
        carBody=row(col(speed,speedUnit,gravity=Gravity.CENTER).weight(1f),carArt.weight(2.1f))
        gauges=Instruments(this)
        scenery=Horizon(this).apply { refresh(); visible(options.getBoolean("sky",false)) }
        val body=android.widget.FrameLayout(this).apply {
            for (v in listOf(scenery,carBody,gauges)) addView(v,android.widget.FrameLayout.LayoutParams(-1,-1))
        }
        cluster = panel(col(
            row(badge.weight(1f), obdState.weight(1.35f)).band(28),
            body.weight(1f,false),
            row(rpm.weight(1f), rpmBar.weight(3f)).band(26),
            carLine.band(36)
        )) { focus(Panel.CAR) }
        cluster.setOnLongClickListener {
            startActivity(Intent(this, HudActivity::class.java))
            true
        }

        navTitle = label("", 19, blue).apply {
            setSingleLine(false)
            maxLines = 2
        }
        navDetail = label("", 15, muted).apply {
            setSingleLine(false)
            maxLines = 2
        }
        briefGuide = col(navTitle, navDetail, tripLine, gravity = Gravity.CENTER_VERTICAL)
        guideHeading = label("", 36, blue).apply { setSingleLine(false) }
        guideBody = label("", 24, muted).apply {
            setSingleLine(false)
            setPadding(0, px(16), 0, 0)
        }
        fullGuide = android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(col(guideHeading, guideBody, gravity = Gravity.CENTER_VERTICAL).apply {
                setPadding(px(24), px(12), px(24), px(12))
            })
        }
        mapImage = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        maps = panel(row(briefGuide.weight(1f),mapImage.weight(1.4f), fullGuide.weight(1f))) {
            focus(Panel.MAPS)
        }

        music = Sleeve(this,blue) { focus(Panel.MUSIC) }

        middleGap = View(this).band(6)
        side = col(maps.weight(1f, false), middleGap, music.weight(1.5f, false))
        sideGap = View(this).apply { layoutParams = LinearLayout.LayoutParams(px(6), -1) }
        val layout = options.getInt("layout",0)
        cluster.weight(when (layout) { 1 -> 1.55f; 2 -> .92f; else -> 1.32f })
        side.weight(1f)
        val center = (if (layout == 3) row(side,sideGap,cluster) else row(cluster,sideGap,side)).weight(1f,false)
        bottomGap = View(this).band(6)
        shortcuts = row(
            key("Drive HUD", primary = true) { startActivity(Intent(this, HudActivity::class.java)) },
            key("Car stats") { if (NativeData.enabled(this)) NativeData.show(this) else startActivity(Intent(this, StatsActivity::class.java)) },
            key("Maps") { navigationMenu() },
            key("Music") {
                if (CompanionLink.track != null || MediaBridge.last !== MediaBridge.empty) focus(Panel.MUSIC)
                else openMusic()
            },
            key("Phone", 1f) { PhoneLinks.show(this) },
            key("Assistant",1.15f) { phoneAction("voice") },
            key("Apps", 0.75f) { startActivity(Intent(this, AppsActivity::class.java)) }
        ).band(56)
        dock = row(gravity = Gravity.CENTER).apply {
            band(56)
            visibility = View.GONE
        }
        return col(top, banner, focusBar, View(this).band(6), center, bottomGap, shortcuts, dock).apply {
            setPadding(px(10), px(8), px(10), px(8))
            setBackgroundColor(if (mode == DisplayMode.RACE) android.graphics.Color.BLACK else 0xBF030810.toInt())
        }
    }

    private fun showPlaces() {
        val places = Prefs.places(this)
        val labels = places.map { "${it.first}  (${it.second})" }.toTypedArray() + arrayOf("+ Add saved place…")
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Saved places")
            .setItems(labels) { _, i ->
                if (i < places.size) navigate(places[i].second)
                else promptAddPlace()
            }
            .show()
    }

    private fun promptAddPlace() {
        val nameEdit = EditText(this).apply { hint = "Label (e.g. Gas, Gym, Coffee)" }
        val addrEdit = EditText(this).apply { hint = "Address or search query" }
        val box = col(nameEdit, addrEdit).apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
            .setTitle("Add saved place")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val name = nameEdit.text.toString().trim()
                val addr = addrEdit.text.toString().trim()
                if (name.isNotBlank() && addr.isNotBlank()) {
                    Prefs.setPlaces(this, Prefs.places(this) + (name to addr))
                    Toast.makeText(this, "Saved $name", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun navigate(addr: String) {
        if (addr.isBlank()) {
            Toast.makeText(this, "Set this address in Settings", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, SettingsActivity::class.java)); return
        }
        if (CompanionLink.status == "Phone connected") {
            AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle("Open destination")
                .setMessage(addr).setPositiveButton("Send to phone") { _,_ ->
                    Toast.makeText(this,if (CompanionLink.route(addr)) "Confirm in Civic Companion" else "Unable to send",Toast.LENGTH_LONG).show()
                }.setNegativeButton("On Honda") { _,_ -> localRoute(addr) }.show()
        } else localRoute(addr)
    }

    private fun localRoute(addr: String) {
        launchUri("google.navigation:q=" + Uri.encode(addr)) ?: launchUri("geo:0,0?q=" + Uri.encode(addr))
    }

    private fun openMaps() {
        val custom = Prefs.navApp(this)
        if (custom != null && launch(custom) != null) return
        launch("com.google.android.apps.maps") ?: launchUri("geo:0,0")
    }

    private fun openMusic() {
        val custom = Prefs.musicApp(this)
        if (custom != null && launch(custom) != null) return
        launch("com.spotify.music") ?: launch("com.google.android.music")
            ?: runCatching { startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)) }
    }

    private fun launch(pkg: String): Unit? =
        packageManager.getLaunchIntentForPackage(pkg)?.let {
            runCatching { startActivity(it) }.getOrNull()
        }

    private fun launchUri(uri: String): Unit? = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) { null }
}
