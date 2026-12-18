package com.civic.launcher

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
    private lateinit var shortcutsRow: View
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var cover: ImageView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var playBtn: Transport
    private lateinit var timeline: Timeline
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

    private val nativeData: NativeData by lazy { NativeData(this) { showNative() } }
    private fun showNative() {
        val data = nativeData
        speed.text = CarBus.speedValue(this, data.speed ?: Float.NaN)
        obdState.text = data.source
        carLine.setTextColor(0xFFBCD0E5.toInt())
        carLine.text = data.detail
        rpmBar.visibility = View.GONE
        rpm.text = "Course   ${data.heading}       Altitude   ${data.altitude}"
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
        val revs = if (connected) d.rpm else Float.NaN
        rpmBar.setRpm(revs)
        rpm.text = if (revs.isNaN()) "-- RPM" else "${revs.toInt()} RPM"
        if (!connected) {
            speed.text = "--"
            carLine.text = "Car stats unavailable"
            carLine.setTextColor(0xFFBCD0E5.toInt())
            return@listener
        }
        speed.text = CarBus.speed(this, d)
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
    }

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
        CompanionLink.onGuidance = null
        nativeData.stop()
        super.onPause()
        runCatching { unregisterReceiver(tick) }; MediaBridge.listener = null; CarBus.remove(carListener)
    }

    override fun onBackPressed() { /* launcher: swallow */ }

    private fun updateClock() {
        val now = Date()
        clock.text = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm", Locale.getDefault()).format(now)
        date.text = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(now)
    }

    private fun showGuide() {
        val guide = CompanionLink.guidance
        navTitle.text = guide?.first ?: "NAVIGATION   /   Maps"
        navDetail.text = guide?.second.orEmpty()
        navDetail.visibility = if (guide?.second.isNullOrBlank()) View.GONE else View.VISIBLE
        shortcutsRow.visibility = if (guide == null) View.VISIBLE else View.GONE
    }

    private fun showTrack(t: MediaBridge.Track) {
        if (title.text.toString() != t.title) title.text = t.title
        if (artist.text.toString() != t.artist) artist.text = t.artist
        if (cover.tag !== t.art) { cover.setImageBitmap(t.art); cover.tag = t.art }
        cover.visibility = if (t.art == null) View.GONE else View.VISIBLE
        playBtn.playing = t.playing
        timeline.bind(t)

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
        dock.visibility = if (dock.childCount > 0) View.VISIBLE else View.GONE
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

    private fun build(): View {
        val blue = mode.accent
        val muted = 0xFFBCD0E5.toInt()
        clock = label("--:--", 29)
        date = label("", 15, muted)
        nightBtn = key(NightMode.glyph(this)) { toggleNightMode() }
        nightBtn.contentDescription = "Toggle day or night"
        val top = row(
            clock.weight(1.5f), date.weight(2.8f),
            key("Mode") { chooseDisplayMode { recreate() } },
            nightBtn,
            key("Settings", 1.4f) { startActivity(Intent(this, SettingsActivity::class.java)) }
        ).band(50)

        val badge = label(mode.badge, 19, blue).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            if (mode != DisplayMode.PORSCHE) paint.textSkewX = -0.18f
        }
        obdState = label("", 14, muted).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val carArt = ImageView(this).apply {
            setImageResource(mode.artwork)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = mode.title
        }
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
        val cluster = panel(col(
            row(badge.weight(1f), obdState.weight(1.35f)).band(28),
            row(col(speed, speedUnit, gravity = Gravity.CENTER).weight(1f),
                carArt.weight(2.1f)).weight(1f, false),
            row(rpm.weight(1f), rpmBar.weight(3f)).band(26),
            carLine.band(36)
        )) { if (NativeData.enabled(this)) NativeData.show(this) else startActivity(Intent(this, StatsActivity::class.java)) }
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
        shortcutsRow = row(
                key("Home") { navigate(Prefs.home(this)) },
                key("Work") { navigate(Prefs.work(this)) },
                key("Places") { showPlaces() }
            ).band(48)
        val maps = panel(col(
            col(navTitle, navDetail, gravity = Gravity.CENTER_VERTICAL).weight(1f, false),
            shortcutsRow
        )) {
            val guide = CompanionLink.guidance
            if (guide == null) openMaps()
            else AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
                .setTitle("Google Maps • phone")
                .setMessage(guide.first + "\n" + guide.second)
                .setPositiveButton("Close", null).show()
        }

        title = label("", 20)
        artist = label("", 15, muted)
        cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(px(64), -1).apply { rightMargin = px(12) }
        }
        playBtn = Transport(this, 0, blue) { MediaBridge.playPause(this) }
        timeline = Timeline(this, blue, true)
        val music = panel(col(
            row(cover, col(title, artist, gravity = Gravity.CENTER_VERTICAL).weight(1f)).weight(1f, false),
            timeline.band(42),
            row(Transport(this, -1, blue) { MediaBridge.prev(this) }.weight(1f), playBtn.weight(1f),
                Transport(this, 1, blue) { MediaBridge.next(this) }.weight(1f)).band(48)
        )) { openMusic() }

        val side = col(maps.weight(1f, false), View(this).band(6), music.weight(1.5f, false))
        val center = row(cluster.weight(1.32f), View(this).apply {
            layoutParams = LinearLayout.LayoutParams(px(6), -1)
        }, side.weight(1f)).weight(1f, false)
        val shortcuts = row(
            key("DRIVE HUD", primary = true) { startActivity(Intent(this, HudActivity::class.java)) },
            key("Car stats") { if (NativeData.enabled(this)) NativeData.show(this) else startActivity(Intent(this, StatsActivity::class.java)) },
            key("Phone & audio") { PhoneLinks.show(this) },
            key("Apps") { startActivity(Intent(this, AppsActivity::class.java)) }
        ).band(56)
        dock = row(gravity = Gravity.CENTER).apply {
            band(56)
            visibility = View.GONE
        }
        return col(top, View(this).band(6), center, View(this).band(6), shortcuts, dock).apply {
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
