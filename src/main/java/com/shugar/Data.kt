package com.shugar

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import org.json.JSONObject

private fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(Offline.uri(id) ?: audioUrl)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .apply { coverUrl?.let { setArtworkUri(Uri.parse(it)) } }
            .build()
    )
    .build()

/**
 * What the screens see about playback. The real work happens in [PlaybackService]; this class
 * talks to it through a MediaController and mirrors its state for Compose.
 */
class PlayerState(private val app: Context) {
    var current by mutableStateOf<Song?>(null)
    var playing by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var durationMs by mutableLongStateOf(0L)
    val liked: SnapshotStateList<String> = mutableStateListOf()

    // ---- podcasts: speed, sleep timer, "continue listening"
    var speed by mutableFloatStateOf(1f)
    var sleepAt by mutableLongStateOf(0L)               // when the sleep timer ends (0 = off)
    var sleepEnd by mutableStateOf<String?>(null)       // stop after this item ends
    var lastEpisode by mutableStateOf<Song?>(null)
    /** Ids of the songs really played on this phone, newest first. */
    val recent: SnapshotStateList<String> = mutableStateListOf()

    private val sp = app.getSharedPreferences("shugar", Context.MODE_PRIVATE)
    private var savedSpeed = sp.getFloat("podSpeed", 1f)
    private var lastPosSave = 0L
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var pending: Song? = null
    private var pendingList: List<Song>? = null
    private var queueSongs: List<Song> = emptyList()
    private var queueIds: List<String> = emptyList()
    private var wantId: String? = null
    private var loggedId: String? = null
    private val deviceId: String = sp.getString("device", null)
        ?: java.util.UUID.randomUUID().toString().also { sp.edit().putString("device", it).apply() }
    private var wantUntil = 0L

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            controller?.pause()
            playing = false
            Diag.log("التشغيل: ${error.errorCodeName} (${current?.title ?: ""})")
            Toast.makeText(app, "تعذّر تشغيل الأغنية (${error.errorCodeName})", Toast.LENGTH_LONG).show()
        }
    }

    init {
        liked.addAll(sp.getStringSet("liked", emptySet()) ?: emptySet())
        lastEpisode = loadLastEpisode()
        recent.addAll((sp.getString("recent", "") ?: "").split("\n").filter { it.isNotBlank() })
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val c = try { f.get() } catch (e: Exception) { null }
            if (c != null) {
                controller = c
                c.addListener(listener)
                val p = pending
                val pl = pendingList
                pending = null
                pendingList = null
                if (p != null) play(p, pl ?: Library.songs)
                refresh()
            }
        }, ContextCompat.getMainExecutor(app))
    }

    /** Called a few times a second to mirror the player's state. */
    fun refresh() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId
        // Right after a tap, the controller can still report the old song for a moment: wait for it.
        val blocked = wantId != null && id != wantId && System.currentTimeMillis() < wantUntil
        if (id == wantId) wantId = null
        if (blocked) return
        if (id != null && current?.id != id) {
            val found = queueSongs.firstOrNull { it.id == id } ?: Library.songs.firstOrNull { it.id == id }
            if (found != null) {
                current = found
                loggedId = null
                durationMs = 0L
                progress = 0f
                applySpeed(c, found)
                if (found.kind == 1) rememberEpisode(found)
            }
        }
        playing = c.playWhenReady && c.playbackState != Player.STATE_ENDED
        val d = c.duration
        if (d > 0) durationMs = d
        progress = if (durationMs > 0) (c.currentPosition.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        if (playing && c.isPlaying && current?.kind == 0) remember(current!!.id)
        // Count a listen once the song has played for 30 seconds (or half of a short one).
        val cur = current
        if (playing && cur != null && cur.kind == 0 && loggedId != cur.id) {
            val pos = c.currentPosition
            val need = if (durationMs > 0) minOf(30_000L, durationMs / 2) else 30_000L
            if (pos >= need) {
                loggedId = cur.id
                Api.logPlay(Library.base, cur.id, deviceId, (pos / 1000).toInt())
                Shelf.send(JSONObject().put("op", "played").put("songId", cur.id), quiet = true)
            }
        }
        // podcasts: remember where the listener stopped (every few seconds)
        if (cur != null && cur.kind == 1 && playing) {
            val now = System.currentTimeMillis()
            if (now - lastPosSave > 5_000) {
                lastPosSave = now
                savePos(cur, c.currentPosition, if (durationMs > 0) durationMs else cur.seconds * 1000L)
            }
        }
        // sleep timer
        val nowMs = System.currentTimeMillis()
        if (sleepAt > 0 && nowMs >= sleepAt) {
            if (cur != null && cur.kind == 1) savePos(cur, c.currentPosition, durationMs)
            c.pause()
            playing = false
            sleepAt = 0L
        }
        val stopAfter = sleepEnd
        if (stopAfter != null && id != null && id != stopAfter) {
            c.pause()
            playing = false
            sleepEnd = null
        }
    }

    private fun remember(id: String) {
        if (recent.firstOrNull() == id) return
        recent.remove(id)
        recent.add(0, id)
        while (recent.size > 20) recent.removeAt(recent.lastIndex)
        sp.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    // ---------------------------------------------------------------- podcasts
    private fun applySpeed(c: MediaController, s: Song) {
        val x = if (s.kind == 1) savedSpeed else 1f
        c.setPlaybackSpeed(x)
        speed = x
    }

    fun changeSpeed(x: Float) {
        savedSpeed = x
        sp.edit().putFloat("podSpeed", x).apply()
        val cur = current
        if (cur != null && cur.kind == 1) {
            controller?.setPlaybackSpeed(x)
            speed = x
        }
    }

    fun skipBy(ms: Long) {
        val c = controller ?: return
        val limit = if (durationMs > 0) durationMs else Long.MAX_VALUE
        c.seekTo((c.currentPosition + ms).coerceIn(0L, limit))
    }

    fun setSleepMinutes(min: Int) {
        sleepEnd = null
        sleepAt = if (min > 0) System.currentTimeMillis() + min * 60_000L else 0L
    }

    fun setSleepAfterCurrent() {
        sleepAt = 0L
        sleepEnd = current?.id
    }

    private fun posKey(id: String) = "pos:$id"
    fun savedPosMs(s: Song): Long = sp.getLong(posKey(s.id), 0L)
    fun isPlayed(s: Song): Boolean = sp.getBoolean("done:${s.id}", false)
    fun resumeFraction(s: Song): Float {
        val p = savedPosMs(s)
        val d = s.seconds * 1000L
        return if (d > 0 && p > 0) (p.toFloat() / d).coerceIn(0f, 1f) else 0f
    }

    private fun resumePos(s: Song): Long {
        val p = savedPosMs(s)
        val d = s.seconds * 1000L
        return if (p > 5_000 && (d <= 0 || p < d - 15_000)) p else 0L
    }

    private fun savePos(s: Song, pos: Long, dur: Long) {
        val e = sp.edit()
        if (dur > 0 && pos > dur - 15_000) e.remove(posKey(s.id)).putBoolean("done:${s.id}", true)
        else if (pos < 3_000) e.remove(posKey(s.id))
        else e.putLong(posKey(s.id), pos)
        e.apply()
    }

    private fun rememberEpisode(s: Song) {
        lastEpisode = s
        val o = JSONObject().put("id", s.id).put("title", s.title).put("artist", s.artist).put("seconds", s.seconds)
            .put("url", s.audioUrl).put("showId", s.showId ?: -1).put("c1", s.c1.toArgb()).put("c2", s.c2.toArgb())
            .put("cover", s.coverUrl ?: "").put("description", s.description).put("date", s.date)
        sp.edit().putString("lastEp", o.toString()).apply()
    }

    private fun loadLastEpisode(): Song? {
        val raw = sp.getString("lastEp", null) ?: return null
        return try {
            val o = JSONObject(raw)
            Song(
                id = o.getString("id"), title = o.getString("title"), artist = o.optString("artist"), album = "",
                c1 = Color(o.optInt("c1")), c2 = Color(o.optInt("c2")), seconds = o.optInt("seconds"),
                audioUrl = o.getString("url"), coverUrl = o.optString("cover").ifBlank { null },
                kind = 1, showId = o.optInt("showId", -1).takeIf { it >= 0 },
                description = o.optString("description"), date = o.optString("date"),
            )
        } catch (e: Exception) { null }
    }

    /** Plays [s]; the songs of [list] become the queue (next / previous move inside it). */
    fun play(s: Song, list: List<Song> = Library.songs) {
        val c = controller
        if (c == null) {
            pending = s
            pendingList = list
            current = s
            playing = true
            return
        }
        val idx = list.indexOfFirst { it.id == s.id }
        if (idx < 0) return
        val startPos = if (s.kind == 1) resumePos(s) else 0L
        c.repeatMode = if (s.kind == 1) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
        if (c.currentMediaItem?.mediaId == s.id) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.play()
        } else {
            val ids = list.map { it.id }
            if (ids != queueIds) {
                c.setMediaItems(list.map { it.toMediaItem() }, idx, startPos)
                queueIds = ids
                queueSongs = list
            } else {
                c.seekTo(idx, startPos)
            }
            c.prepare()
            c.play()
        }
        applySpeed(c, s)
        if (s.kind == 1) rememberEpisode(s)
        sleepEnd = null // a new choice by the listener cancels "stop after this one"
        current = s
        loggedId = null
        wantId = s.id
        wantUntil = System.currentTimeMillis() + 2000
        durationMs = 0L
        progress = 0f
        playing = true
    }

    fun toggle() {
        val c = controller ?: return
        val cur = current ?: return
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) {
            if (cur.kind == 1) savePos(cur, c.currentPosition, durationMs)
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.play()
        }
        playing = c.playWhenReady
    }

    fun seekMs(ms: Long) {
        controller?.seekTo(ms.coerceAtLeast(0))
    }

    fun next() { controller?.seekToNextMediaItem() }

    fun prev() { controller?.seekToPreviousMediaItem() }

    fun seek(f: Float) {
        val c = controller ?: return
        if (durationMs <= 0) return
        val p = f.coerceIn(0f, 1f)
        c.seekTo((p * durationMs).toLong())
        progress = p
    }

    fun toggleLike(id: String) {
        val on = !liked.contains(id)
        if (on) liked.add(0, id) else liked.remove(id)
        sp.edit().putStringSet("liked", liked.toSet()).apply()
        if (id.toIntOrNull() != null) Shelf.send(JSONObject().put("op", "like").put("songId", id).put("on", on))
    }

    fun setLikes(ids: List<String>) {
        liked.clear()
        liked.addAll(ids)
        sp.edit().putStringSet("liked", ids.toSet()).apply()
    }

    /** Adds a song to the queue: right after the current one, or at the end. */
    fun enqueue(s: Song, next: Boolean) {
        val c = controller ?: return
        if (c.mediaItemCount == 0 || current?.kind == 1) {
            play(s, listOf(s))
            return
        }
        c.addMediaItem(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, s.toMediaItem())
        queueSongs = queueSongs + s
        queueIds = emptyList() // the queue no longer matches any screen's list
        Toast.makeText(app, "اتضافت للطابور", Toast.LENGTH_SHORT).show()
    }

    fun release() {
        val cur = current
        val c = controller
        if (c != null && cur != null && cur.kind == 1) savePos(cur, c.currentPosition, durationMs)
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        future = null
    }
}

@Composable
fun PlayerTicker(p: PlayerState) {
    LaunchedEffect(Unit) {
        while (true) {
            p.refresh()
            delay(250)
        }
    }
}

/** Shugar's look settings and the server address, kept on the phone. mode: 0 = full, 1 = face only, 2 = off. */
class Prefs(ctx: Context) {
    companion object {
        val DEFAULT_SERVER: String = BuildConfig.BOT_URL // one public address serves both
    }

    private val sp = ctx.getSharedPreferences("shugar", Context.MODE_PRIVATE)
    var mode by mutableIntStateOf(sp.getInt("mode", 0))
        private set
    var reduce by mutableStateOf(sp.getBoolean("reduce", false))
        private set
    var serverUrl by mutableStateOf(sp.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER)
        private set

    /** The Kanade account this phone is signed in to (null = not signed in). */
    var token by mutableStateOf(sp.getString("token", null))
        private set
    var accountName by mutableStateOf(sp.getString("accName", "") ?: "")
        private set
    var accountHash by mutableStateOf(sp.getString("accHash", "") ?: "")
        private set
    /** Where the accounts live (the Kanade bot's public address). */
    var botUrl by mutableStateOf(sp.getString("botUrl", BuildConfig.BOT_URL) ?: BuildConfig.BOT_URL)
        private set

    /** Goes up when the account picture changes, so the screens load it again. */
    var avatarVersion by mutableIntStateOf(0)
        private set

    fun bumpAvatar() { avatarVersion += 1 }

    fun signIn(token: String, name: String, hash: String) {
        this.token = token
        accountName = name
        accountHash = hash
        sp.edit().putString("token", token).putString("accName", name).putString("accHash", hash).apply()
    }

    fun signOut() {
        token = null
        accountName = ""
        accountHash = ""
        sp.edit().remove("token").remove("accName").remove("accHash").apply()
    }

    fun updateBot(v: String) {
        botUrl = Api.normalize(v.ifBlank { BuildConfig.BOT_URL })
        sp.edit().putString("botUrl", botUrl).apply()
    }

    fun updateMode(v: Int) {
        mode = v
        sp.edit().putInt("mode", v).apply()
    }

    fun updateReduce(v: Boolean) {
        reduce = v
        sp.edit().putBoolean("reduce", v).apply()
    }

    fun updateServer(v: String) {
        serverUrl = Api.normalize(v)
        sp.edit().putString("server", serverUrl).apply()
    }
}
