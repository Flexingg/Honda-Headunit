package com.civic.launcher

import com.civic.shared.Dashboard
import com.civic.shared.DashboardState
import com.civic.shared.Metric.*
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
    private var panorama:Panorama?=null
    private lateinit var classic:View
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
        panorama?.vehicle(speed.text,speedUnit.text,obdState.text,rpm.text,carLine.text)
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
        val trip=CompanionLink.drive.trip.substringBefore(" mi").takeIf { it.toFloatOrNull()!=null }
        val battery=CompanionLink.battery?.toString()
        val useTrip=trip!=null && (miles || battery==null)
        gauges.leftLabel=if(useTrip) "TRIP MI" else "PHONE %"
        gauges.left=(if(useTrip) trip else battery).orEmpty()
        val revs=rpm.text.toString().takeIf { it.endsWith(" RPM") }?.substringBefore(" ")?.toIntOrNull()
        val useRevs=revs!=null && (options.getBoolean("revs",false) || percent==null)
        gauges.rightLabel=when { useRevs -> "RPM"; percent!=null -> "ROUTE %"; else -> "TIME" }
        gauges.right=if(useRevs) revs.toString() else percent?.toString() ?: clock.text.toString()
        gauges.raceRpm=null
        if(mode==DisplayMode.RACE && NativeData.enabled(this)) {
            val frame=CompanionLink.engine
            gauges.raceRpm=frame[RPM]
            frame[LOAD]?.let { gauges.leftLabel="LOAD %"; gauges.left=it.toString() }
            frame[THROTTLE]?.let { gauges.rightLabel="THROTTLE %"; gauges.right=it.toString() }
            if(gauges.rightLabel=="RPM" && gauges.raceRpm!=null) {
                gauges.rightLabel="TIME"
                gauges.right=clock.text.toString()
            }
        }
        gauges.invalidate()
    }
    private fun appearance(t:MediaBridge.Track?=CompanionLink.track) {
        val tone=if(options.getBoolean("album",false) && t?.art!=null) music.tone else mode.accent
        if(tone==accent)return
        accent=tone
        gauges.accent=tone
        gauges.invalidate()
        for(v in listOf(badgeText,arrow,guideHeading)) v.setTextColor(tone)
        if(mode==DisplayMode.RACE) speed.setTextColor(tone)
        for (section in listOf(shortcuts,top,focusBar)) {
            val group=section as android.view.ViewGroup
            for(i in 0 until group.childCount) (group.getChildAt(i) as? TextView)?.let { v ->
                if(v.isClickable || v===focusTitle) v.setTextColor(-1)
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
        val frame=CompanionLink.engine
        if(frame.readings.isNotEmpty()) {
            val velocity=frame[SPEED]?.toFloat()
            val current=velocity ?: data.speed
            carArt.speed(current)
            speed.text=CarBus.speedValue(this,current ?: Float.NaN)
            obdState.text=if(velocity!=null) "Phone OBD" else data.source
            val revs=frame[RPM]
            rpm.text=revs?.let { "$it RPM" }.orEmpty()
            rpmBar.setRpm(revs?.toFloat() ?: Float.NaN)
            rpmBar.visible(revs!=null)
            (rpm.parent as View).visible(revs!=null)
            val coolant=frame[COOLANT]
            carLine.setTextColor(if(coolant!=null && coolant<60) 0xff80dcff.toInt() else -1)
            carLine.text=listOfNotNull(
                coolant?.let { CarBus.temp(this,it.toFloat())+" coolant" },
                frame[LOAD]?.let { "Load $it%" },
                frame[THROTTLE]?.let { "Thr $it%" },
                frame[INTAKE]?.let { CarBus.temp(this,it.toFloat())+" intake" },
                frame[FUEL]?.let { "Fuel $it%" },
                frame[PRESSURE]?.let { "$it kPa" },
                frame[VOLTS]?.let { "%.1f V".format(it/1000f) }
            ).take(if(rendered?.focus==Panel.CAR) 4 else 2).joinToString("  ·  ").ifBlank { data.detail }
            instrumentPanel()
            return
        }
        carArt.speed(data.speed)
        speed.text = CarBus.speedValue(this, data.speed ?: Float.NaN)
        obdState.text = data.source
        carLine.setTextColor(0xFFBCD0E5.toInt())
        carLine.text = data.detail
        rpmBar.visibility = View.GONE
        val trip = CompanionLink.drive.trip
        rpm.text = if (options.getBoolean("trip",true) && trip.isNotEmpty()) trip else
            listOf("Course" to data.heading,"Altitude" to data.altitude)
                .filter { it.second.any { ch -> ch.isLetterOrDigit() } }
                .joinToString("     ") { it.first+"  "+it.second }
        (rpm.parent as View).visible(rpm.text.isNotBlank())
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
        (rpm.parent as View).visible(true)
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
        if (NativeData.enabled(this)) { CompanionLink.onEngine=::showNative; nativeData.start() }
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
        CompanionLink.onEngine=null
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
        panorama?.navigation(layout,navTitle.text,navDetail.text)
        if (layout == rendered) return
        rendered = layout
        val full = layout.full
        panorama?.let { scene ->
            classic.visible(full)
            scene.visible(!full)
            fun move(child:View,host:android.view.ViewGroup,weight:Float,horizontal:Boolean) {
                if(child.parent===host) return
                (child.parent as? android.view.ViewGroup)?.removeView(child)
                if(full) host.addView(child.weight(weight,horizontal))
                else host.addView(child,android.widget.FrameLayout.LayoutParams(-1,-1))
            }
            move(carArt,if(full) carBody as LinearLayout else scene.carHost,2.1f,true)
            move(music,if(full) side as LinearLayout else scene.playerHost,1.5f,false)
        }
        top.visible(!full && !layout.banner)
        banner.visible(layout.banner)
        focusBar.visible(full)
        focusTitle.text = when (layout.focus) {
            Panel.CAR -> "Vehicle"
            Panel.MAPS -> "Route guidance"
            Panel.MUSIC -> "Music"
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
        val ribbon=panorama!=null && !full
        music.format(largePlayer,layout.stacked || ribbon,ribbon)
        queueKey.visible(largePlayer)
        listsKey.visible(largePlayer)
        saveKey.visible(largePlayer)
        if (!largePlayer) queueDialog?.dismiss()
    }

    private fun modeMenu() {
        AlertDialog.Builder(this).setTitle("Civic").setItems(arrayOf("Vehicle style","Wireless update","Appearance","Dashboard layout")) { _,i ->
            when(i) { 0 -> chooseDisplayMode { recreate() }; 1 -> Wireless.listen(this); 2 -> optionsDialog(); else -> layoutOptions() }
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
        val choices = arrayOf("Balanced","Larger car","Larger music & maps","Media on the left","Panorama")
        AlertDialog.Builder(this,AlertDialog.THEME_HOLO_DARK).setTitle("Dashboard layout")
            .setSingleChoiceItems(choices,options.getInt("layout",4)) { dialog,i ->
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
        instrumentPanel()
        bannerClock.text = clock.text
        scenery.refresh()
        date.text = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(now)
        panorama?.updateClock(clock.text,date.text)
        rendered?.let { panorama?.navigation(it,navTitle.text,navDetail.text) }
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
        refreshSleeve?.invoke(t)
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
        val button = label(caption, 17)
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
    private lateinit var listsKey:TextView
    private lateinit var saveKey:TextView
    private lateinit var queueKey:TextView
    private var queueDialog: android.app.Dialog? = null
    private var refreshSleeve: ((MediaBridge.Track) -> Unit)? = null

    private fun reply(r:com.civic.shared.Reply) {
        if(r.offset<0) { Toast.makeText(this,r.note,Toast.LENGTH_LONG).show(); return }
        if(rendered?.focus!=Panel.MUSIC || queueDialog!=null) return
        if(r.entries.isEmpty() && !r.more) { Toast.makeText(this,"No playlists found",Toast.LENGTH_LONG).show(); return }
        library(r)
    }

    private fun openQueue() = library(null)

    private fun library(page:com.civic.shared.Reply?) {
        if(queueDialog!=null) return
        val dialog=android.app.Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val muted=0xffbed0e2.toInt()
        val tone=music.tone
        val rows=col()
        val scroll=android.widget.ScrollView(this).apply {
            addView(rows)
            isVerticalScrollBarEnabled=true
        }
        val title=label(if(page==null) "Up next" else "Spotify playlists",24).apply {
            setPadding(px(18),0,0,0)
        }
        val header=row(key("Back",1.4f) { dialog.dismiss() },title.weight(4.2f))
        if(page!=null) {
            header.addView(label("Page "+(page.offset/20+1),16,muted).weight(1.3f))
            fun navigate(offset:Int) {
                dialog.dismiss()
                phoneAction("list:"+offset)
            }
            if(page.offset>0) header.addView(key("Previous",1.35f) { navigate(page.offset-20) })
            if(page.more) header.addView(key("Next",1.2f) { navigate(page.offset+20) })
        }
        val cover=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP
            layoutParams=LinearLayout.LayoutParams(px(196),px(196)).apply {
                gravity=Gravity.CENTER_HORIZONTAL
                bottomMargin=px(14)
            }
        }
        val state=label("",14,tone)
        val track=label("",21).apply { setSingleLine(false); maxLines=2 }
        val artist=label("",16,muted)
        var last:MediaBridge.Track?=null
        fun bind(t:MediaBridge.Track) {
            if(last?.art!==t.art || last==null) {
                cover.setImageBitmap(t.art)
                cover.visible(t.art!=null)
            }
            if(last?.title!=t.title) track.text=t.title
            if(last?.artist!=t.artist) artist.text=t.artist
            if(last?.playing!=t.playing) state.text=if(t.playing) "NOW PLAYING" else "PAUSED"
            last=t
        }
        refreshSleeve=::bind
        bind(CompanionLink.track ?: MediaBridge.last)
        val rail=col(cover,state.band(28),track,artist.band(30),gravity=Gravity.CENTER_VERTICAL).apply {
            setPadding(px(16),0,px(16),0)
            background=android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(android.graphics.Color.rgb(android.graphics.Color.red(tone)/3,
                    android.graphics.Color.green(tone)/3,android.graphics.Color.blue(tone)/3),0xff101927.toInt())
            ).apply { cornerRadius=px(18).toFloat() }
        }
        val pane=col(scroll.weight(1f,false)).apply { setPadding(px(12),0,0,0) }
        val body=row(rail.weight(31f),pane.weight(69f)).apply { setPadding(0,px(12),0,0) }
        val root=col(header.band(54),body.weight(1f,false)).apply {
            setPadding(px(14),px(10),px(14),px(12))
            setBackgroundColor(0xff070d17.toInt())
        }
        fun entry(n:Int,name:String,sub:String,action:(()->Unit)?=null) {
            val primary=label(name,21)
            val metadata=col(primary,gravity=Gravity.CENTER_VERTICAL)
            if(sub.isNotBlank()) metadata.addView(label(sub,16,muted))
            val number=label(n.toString().padStart(2,'0'),17,tone).apply { gravity=Gravity.CENTER }
            val item=row(number.weight(1.25f),metadata.weight(8f)).apply {
                setPadding(0,0,px(12),0)
                background=mode.surface(if(action==null && n==1) 0xff203249.toInt() else 0xff101927.toInt(),0)
                if(action!=null) {
                    addView(label("›",30,tone).apply { gravity=Gravity.CENTER }.weight(.8f))
                    setOnClickListener { action() }
                }
            }
            rows.addView(item,LinearLayout.LayoutParams(-1,px(if(action==null) 74 else 60)).apply { bottomMargin=px(5) })
        }
        if(page!=null) {
            page.entries.forEachIndexed { i,item ->
                entry(page.offset+i+1,item.name,"") {
                    if(pane.childCount>1) pane.removeViewAt(1)
                    val prompt=label(item.name,20).apply { setSingleLine(false); maxLines=3 }
                    val confirm=col(label("PLAY ON SPOTIFY?",15,tone).band(32),prompt,
                        row(key("Cancel") { pane.removeViewAt(1); scroll.visible(true) },
                            key("Play",1f,true) { dialog.dismiss(); phoneAction("play:"+item.id) }).band(60),
                        gravity=Gravity.CENTER_VERTICAL)
                    scroll.visible(false)
                    pane.addView(confirm.weight(1f,false))
                }
            }
        } else {
            var previous:com.civic.shared.UpNext?=null
            fun render(list:com.civic.shared.UpNext) {
                if(previous==list)return
                previous=list
                rows.removeAllViews()
                if(list.rows.isEmpty()) rows.addView(label(list.note,20,muted).apply {
                    setSingleLine(false)
                    setPadding(px(16),px(22),px(16),0)
                })
                list.rows.forEachIndexed { i,item -> entry(i+1,item.title,item.artist) }
                scroll.scrollTo(0,0)
            }
            render(com.civic.shared.UpNext(if(CompanionLink.track==null)
                "Connect Civic Companion and enable music sharing." else "Checking the phone queue…"))
            CompanionLink.onQueue=::render
        }
        queueDialog=dialog
        dialog.setOnDismissListener {
            CompanionLink.onQueue=null
            refreshSleeve=null
            queueDialog=null
        }
        dialog.setContentView(root)
        dialog.show()
        dialog.window?.setLayout(-1,-1)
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
            focusTitle.weight(2.7f),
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
        rpm = label("-- RPM", 16)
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

        navTitle = label("", 19).apply {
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
        val layout = options.getInt("layout",4)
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
        classic=col(top, banner, focusBar, View(this).band(6), center, bottomGap, shortcuts).apply {
            setPadding(px(10), px(8), px(10), px(8))
            setBackgroundColor(if (mode == DisplayMode.RACE) android.graphics.Color.BLACK else 0xBF030810.toInt())
        }
        if(layout!=4) return col(classic.weight(1f,false),dock)
        val scene=Panorama(this,mode,
            { focus(Panel.CAR) },{ startActivity(Intent(this,HudActivity::class.java)) },
            { focus(Panel.MAPS) },{ driveInfo() },{ modeMenu() },
            { (shortcuts as LinearLayout).getChildAt(3).performClick() },
            { navigationMenu() },{ PhoneLinks.show(this) },{ startActivity(Intent(this,AppsActivity::class.java)) },
            { panoramaMenu() })
        panorama=scene
        val stage=android.widget.FrameLayout(this).apply {
            addView(classic,android.widget.FrameLayout.LayoutParams(-1,-1))
            addView(scene,android.widget.FrameLayout.LayoutParams(-1,-1))
        }
        return col(stage.weight(1f,false),dock)
    }

    private fun panoramaMenu() {
        AlertDialog.Builder(this).setTitle("Civic").setItems(arrayOf(
            "Mode & layout","Day / night","Car stats","Drive HUD","Assistant","Music","Settings")) { _,i ->
            when(i) {
                0 -> modeMenu()
                1 -> toggleNightMode()
                2 -> (shortcuts as LinearLayout).getChildAt(1).performClick()
                3 -> startActivity(Intent(this,HudActivity::class.java))
                4 -> phoneAction("voice")
                5 -> (shortcuts as LinearLayout).getChildAt(3).performClick()
                else -> startActivity(Intent(this,SettingsActivity::class.java))
            }
        }.show()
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
