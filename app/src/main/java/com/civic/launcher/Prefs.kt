package com.civic.launcher

import android.content.Context

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("civic", Context.MODE_PRIVATE)
    fun obdMac(c: Context): String? = p(c).getString("obd", null)
    fun setObdMac(c: Context, v: String) = p(c).edit().putString("obd", v).apply()
    fun imperial(c: Context) = p(c).getBoolean("imperial", true)
    fun setImperial(c: Context, v: Boolean) = p(c).edit().putBoolean("imperial", v).apply()
    fun displayMode(c: Context): DisplayMode {
        val saved = p(c).getString("display_mode", null)
        return DisplayMode.values().firstOrNull { it.name == saved } ?: DisplayMode.CIVIC
    }
    fun setDisplayMode(c: Context, mode: DisplayMode) =
        p(c).edit().putString("display_mode", mode.name).apply()

    fun theme(c: Context) = p(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) = p(c).edit().putInt("theme", v).apply()
    fun home(c: Context): String = p(c).getString("home", "") ?: ""
    fun work(c: Context): String = p(c).getString("work", "") ?: ""
    fun setHome(c: Context, v: String) = p(c).edit().putString("home", v).apply()
    fun setWork(c: Context, v: String) = p(c).edit().putString("work", v).apply()

    // 0 = Auto (7pm-6:30am), 1 = Day, 2 = Night
    fun nightMode(c: Context) = p(c).getInt("night_mode", 0)
    fun setNightMode(c: Context, v: Int) = p(c).edit().putInt("night_mode", v).apply()

    // Window brightness in night mode (0.05..1.0, or -1f for system default)
    fun nightBrightness(c: Context) = p(c).getFloat("night_brightness", 0.25f)
    fun setNightBrightness(c: Context, v: Float) = p(c).edit().putFloat("night_brightness", v).apply()

    // Ordered list of pinned package names (up to 4)
    fun pinnedApps(c: Context): List<String> =
        (p(c).getString("pinned_apps", "") ?: "").split(',').filter { it.isNotBlank() }
    fun setPinnedApps(c: Context, pkgs: List<String>) =
        p(c).edit().putString("pinned_apps", pkgs.distinct().take(4).joinToString(",")).apply()

    // Hidden package names in the app drawer
    fun hiddenApps(c: Context): Set<String> =
        (p(c).getString("hidden_apps", "") ?: "").split(',').filter { it.isNotBlank() }.toSet()
    fun setHiddenApps(c: Context, pkgs: Set<String>) =
        p(c).edit().putString("hidden_apps", pkgs.joinToString(",")).apply()

    // Optional preferred apps for the Media and Maps cards (null = auto-detect)
    fun musicApp(c: Context): String? = p(c).getString("music_app", null)?.takeIf { it.isNotBlank() }
    fun setMusicApp(c: Context, pkg: String?) = p(c).edit().putString("music_app", pkg ?: "").apply()
    fun navApp(c: Context): String? = p(c).getString("nav_app", null)?.takeIf { it.isNotBlank() }
    fun setNavApp(c: Context, pkg: String?) = p(c).edit().putString("nav_app", pkg ?: "").apply()

    // Simulated OBD-II stream for testing gauges/HUD without a live ELM327 adapter
    fun obdPaused(c: Context) = p(c).getBoolean("obd_paused", false)
    fun setObdPaused(c: Context, paused: Boolean) = p(c).edit().putBoolean("obd_paused", paused).apply()
    fun obdSim(c: Context) = p(c).getBoolean("obd_sim", false)
    fun setObdSim(c: Context, v: Boolean) = p(c).edit().putBoolean("obd_sim", v).apply()

    // Custom wallpaper file path (null = built-in Aurora theme)
    fun wallpaperPath(c: Context): String? = p(c).getString("wallpaper_path", null)?.takeIf { it.isNotBlank() }
    fun setWallpaperPath(c: Context, path: String?) = p(c).edit().putString("wallpaper_path", path ?: "").apply()

    // Extra saved Maps destinations: list of (label, address), stored as "label\taddress" per line
    fun places(c: Context): List<Pair<String, String>> =
        (p(c).getString("saved_places", "") ?: "")
            .split('\n')
            .mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1)
            }
            .filter { it.first.isNotBlank() && it.second.isNotBlank() }

    fun setPlaces(c: Context, list: List<Pair<String, String>>) {
        val raw = list.take(8).joinToString("\n") { (name, addr) ->
            name.replace('\t', ' ').replace('\n', ' ').trim() + "\t" +
                addr.replace('\t', ' ').replace('\n', ' ').trim()
        }
        p(c).edit().putString("saved_places", raw).apply()
    }
}
