package com.civic.shared

enum class Panel { CAR, MAPS, MUSIC }

data class Dashboard(val focus: Panel?, val maps: Boolean, val music: Boolean, val banner: Boolean = false) {
    val car get() = focus == null || focus == Panel.CAR
    val side get() = maps || music
    val stacked get() = maps && music
    val full get() = focus != null
}

/** Keep controls in place briefly on pause, never extend the grace period on metadata ticks. */
class DashboardState {
    private var focus: Panel? = null
    private var playing = false
    private var hasSession = false
    private var maps = false
    private var mode = NavMode.EXPANDED
    private var pausedUntil = 0L

    fun playback(active: Boolean, available: Boolean, now: Long) {
        if (!available || active) pausedUntil = 0L
        else if (playing) pausedUntil = now + 30000L
        playing = active && available
        hasSession = available
        if (!hasSession && focus == Panel.MUSIC) focus = null
    }

    fun guidance(active: Boolean, style: NavMode = NavMode.EXPANDED) {
        mode = style
        maps = active && style != NavMode.PHONE
        if (!maps && focus == Panel.MAPS) focus = null
    }

    fun open(panel: Panel?) {
        focus = when (panel) {
            Panel.MUSIC -> panel.takeIf { hasSession }
            Panel.MAPS -> panel.takeIf { maps }
            else -> panel
        }
    }

    fun remaining(now: Long) = (pausedUntil - now).coerceAtLeast(0L)
    fun layout(now: Long) = Dashboard(focus,
        maps && ((focus == null && mode == NavMode.EXPANDED) || focus == Panel.MAPS),
        focus == Panel.MUSIC || (focus == null && (playing || remaining(now) > 0)),
        maps && focus == null && mode == NavMode.MINIMAL)
}
