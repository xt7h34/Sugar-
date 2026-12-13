package com.shugar

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay

private fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(audioUrl)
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

    private val sp = app.getSharedPreferences("shugar", Context.MODE_PRIVATE)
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
            Toast.makeText(app, "تعذّر تشغيل الأغنية (${error.errorCodeName})", Toast.LENGTH_LONG).show()
        }
    }

    init {
        liked.addAll(sp.getStringSet("liked", emptySet()) ?: emptySet())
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
            }
        }
        playing = c.playWhenReady
        val d = c.duration
        if (d > 0) durationMs = d
        progress = if (durationMs > 0) (c.currentPosition.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        // Count a listen once the song has played for 30 seconds (or half of a short one).
        val cur = current
        if (playing && cur != null && loggedId != cur.id) {
            val pos = c.currentPosition
            val need = if (durationMs > 0) minOf(30_000L, durationMs / 2) else 30_000L
            if (pos >= need) {
                loggedId = cur.id
                Api.logPlay(Library.base, cur.id, deviceId, (pos / 1000).toInt())
            }
        }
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
        if (c.currentMediaItem?.mediaId == s.id) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        } else {
            val ids = list.map { it.id }
            if (ids != queueIds) {
                c.setMediaItems(list.map { it.toMediaItem() }, idx, 0L)
                queueIds = ids
                queueSongs = list
            } else {
                c.seekTo(idx, 0L)
            }
            c.prepare()
            c.play()
        }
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
        if (current == null) return
        if (c.playWhenReady) c.pause() else c.play()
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
        if (liked.contains(id)) liked.remove(id) else liked.add(id)
        sp.edit().putStringSet("liked", liked.toSet()).apply()
    }

    fun release() {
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
        const val DEFAULT_SERVER = "http://localhost:8080"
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
