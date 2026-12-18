package com.civic.companion

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.SystemClock
import com.civic.shared.*

/** One instance per paired connection. The Bluetooth loop never waits for HTTPS. */
class SessionQueue(private val app: Context) {
    private class Result(@Volatile var data: UpNext)
    private var result = Result(UpNext(""))
    private var loaded = -1
    private var next = 0L
    private var linked = false

    fun snapshot(open: Boolean, session: MediaController?, generation: Int, metadata: MediaMetadata?): UpNext? {
        if (!open || session == null) {
            loaded = -1
            return if (open) UpNext("Start Spotify and enable music sharing.") else null
        }
        val now = SystemClock.elapsedRealtime()
        val spotify = session.packageName == "com.spotify.music"
        val web = spotify && SpotifyQueue.linked(app)
        if (loaded == generation && now < next && linked == web) return result.data
        loaded = generation
        linked = web
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val rows = runCatching {
            val active = session.playbackState?.activeQueueItemId ?: -1L
            val items = session.queue.orEmpty().map {
                it.queueId to Upcoming(it.description.title?.toString().orEmpty(),
                    it.description.subtitle?.toString().orEmpty())
            }
            UpNext.afterCurrent(items,active,title,artist)
        }.getOrDefault(emptyList())
        val local = if (rows.isNotEmpty()) UpNext("Phone media session",rows) else null
        next = now + 3000
        result = Result(local ?: UpNext(when {
            web -> "Loading Spotify queue…"
            spotify -> "No upcoming tracks shared by Android. Try Link Spotify in Civic Companion."
            else -> "This player has no identifiable upcoming tracks."
        }))
        if (web && local == null) {
            val request = result
            if (SpotifyQueue.load(app,title,artist) { request.data = it }) next = now+30000
            else next = now+800
        }
        return result.data
    }
}
