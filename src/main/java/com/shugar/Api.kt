package com.shugar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** The bot answered with an error. [message] is the bot's own (Arabic) sentence, ready to show. */
class AuthException(val status: Int, message: String) : Exception(message)

/** One song of the catalog, as the server describes it. */
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val c1: Color,
    val c2: Color,
    val seconds: Int,
    val audioUrl: String,
    val coverUrl: String?,
    val artistId: Int? = null,
    val albumId: Int? = null,
    val sugar: Boolean = false,      // uploaded by a Sugar Artist
    val hasLyrics: Boolean = false,
    val kind: Int = 0,               // 0 = song, 1 = podcast episode
    val showId: Int? = null,         // the podcast an episode belongs to
    val description: String = "",
    val date: String = "",
    val note: String = "",           // a word from the artist
    val offline: Boolean = false,    // the licence allows keeping it on the phone
)

data class ArtistInfo(val id: Int, val name: String, val bio: String, val sugar: Boolean)
data class AlbumInfo(val id: Int, val title: String, val artist: String, val cover: String?, val count: Int = 0)
data class ShowInfo(
    val id: Int, val title: String, val author: String, val description: String, val language: String,
    val category: String, val cover: String?, val episodeCount: Int, val sugar: Boolean,
)
data class ShowPage(val show: ShowInfo, val episodes: List<Song>)
data class SearchResult(val songs: List<Song>, val artists: List<ArtistInfo>, val albums: List<AlbumInfo>, val shows: List<ShowInfo> = emptyList())
data class ArtistPage(val artist: ArtistInfo, val songs: List<Song>, val albums: List<AlbumInfo>)
data class AlbumPage(val album: AlbumInfo, val artist: ArtistInfo?, val songs: List<Song>)

sealed interface LibState {
    data object Loading : LibState
    data object Ok : LibState
    data class Error(val message: String, val raw: String? = null) : LibState
}

/** The catalog the app shows. Filled from the server (GET /api/catalog). */
object Library {
    var songs by mutableStateOf<List<Song>>(emptyList())
        private set
    var state by mutableStateOf<LibState>(LibState.Loading)
        private set
    var artists by mutableStateOf<List<ArtistInfo>>(emptyList())
        private set
    var shows by mutableStateOf<List<ShowInfo>>(emptyList())
        private set
    var base: String = Prefs.DEFAULT_SERVER
        private set
    /** True while the list on screen is the saved copy because the server did not answer. */
    var offline by mutableStateOf(false)
        private set
    var cacheFile: java.io.File? = null
    var needsInvite by mutableStateOf(false)
        private set

    private fun saved(): List<Song>? = try {
        val lines = cacheFile!!.readText().split("\n", limit = 2)
        if (lines[0] == base) Api.parseCatalog(base, lines[1]).ifEmpty { null } else null
    } catch (e: Exception) { null }

    suspend fun load(baseUrl: String) {
        val next = Api.normalize(baseUrl)
        if (next != base) songs = emptyList()
        base = next
        reload()
    }

    suspend fun reload() {
        state = LibState.Loading
        needsInvite = false
        val text = try {
            withContext(Dispatchers.IO) { Api.get("$base/api/catalog") }
        } catch (e: Exception) {
            if (e is InviteException) {
                needsInvite = true
                songs = emptyList()
                state = LibState.Error("محتاج كود دعوة")
                return
            }
            Diag.log("الكتالوج: " + Api.explain(e))
            val old = withContext(Dispatchers.IO) { saved() }
            if (old != null) {
                songs = old
                offline = true
                state = LibState.Ok
            } else state = LibState.Error(Api.explain(e))
            return
        }
        try {
            songs = Api.parseCatalog(base, text)
            state = LibState.Ok
            offline = false
            withContext(Dispatchers.IO) { try { cacheFile?.writeText("$base\n$text") } catch (e: Exception) { } }
            try { artists = withContext(Dispatchers.IO) { Api.artists(base) } } catch (e: Exception) { /* optional */ }
            try { shows = withContext(Dispatchers.IO) { Api.shows(base) } } catch (e: Exception) { /* optional */ }
        } catch (e: Exception) {
            state = LibState.Error("السيرفر رد بس الرد مش بالشكل اللي التطبيق متوقعه.", text.take(400))
        }
    }
}

class InviteException : IOException("invite_required")

object Api {
    var token: String? = null // the listener's account, sent to the Sugar server only

    fun normalize(url: String): String {
        var u = url.trim().trimEnd('/')
        if (u.isEmpty()) u = Prefs.DEFAULT_SERVER
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        return u
    }

    /** Plain GET returning the body as text. Run on a background thread. */
    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 12000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("ngrok-skip-browser-warning", "1")
            val t = token
            val code = run {
                if (t != null && url.startsWith(Library.base)) c.setRequestProperty("Authorization", "Bearer $t")
                c.responseCode
            }
            if (code == 403 && c.errorStream?.bufferedReader()?.use { it.readText() }?.contains("invite_required") == true) throw InviteException()
            if (code != 200) throw IOException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun getBytes(url: String, maxBytes: Int, token: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 12000
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("ngrok-skip-browser-warning", "1")
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            c.inputStream.use { s ->
                while (true) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("too big")
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    /** POST a JSON body and read the JSON answer. Run on a background thread. */
    fun postJson(url: String, body: JSONObject, token: String? = null): JSONObject = jsonCall("POST", url, body, token)

    fun getJson(url: String, token: String? = null): JSONObject = jsonCall("GET", url, null, token)

    private fun jsonCall(method: String, url: String, body: JSONObject?, token: String?): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 8000
            c.readTimeout = 20000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("ngrok-skip-browser-warning", "1")
            val auth = token ?: this.token.takeIf { url.startsWith(Library.base) }
            if (auth != null) c.setRequestProperty("Authorization", "Bearer $auth")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            val json = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
            if (code !in 200..299) throw AuthException(code, json.optString("error").ifBlank { "خطأ من السيرفر (HTTP $code)" })
            return json
        } finally {
            c.disconnect()
        }
    }

    /** Tells the server a song was listened to (POST /api/plays). Fire and forget. */
    fun logPlay(base: String, songId: String, device: String, seconds: Int) {
        Thread {
            try {
                val c = URL("$base/api/plays").openConnection() as HttpURLConnection
                try {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.connectTimeout = 5000
                    c.readTimeout = 5000
                    c.setRequestProperty("Content-Type", "application/json")
                    val body = JSONObject().put("songId", songId).put("deviceId", device).put("seconds", seconds).toString()
                    c.outputStream.use { it.write(body.toByteArray()) }
                    c.responseCode
                } finally {
                    c.disconnect()
                }
            } catch (e: Exception) {
                // a lost log line is not worth bothering the listener
            }
        }.start()
    }

    fun explain(e: Exception): String = when (e) {
        is ConnectException -> "مفيش سيرفر شغّال على العنوان ده. تأكد إن Termux مفتوح والسيرفر شغّال."
        is UnknownHostException -> "العنوان غلط أو مفيش نت."
        is SocketTimeoutException -> "السيرفر مردّش في الوقت المناسب."
        else -> {
            val m = e.message ?: "خطأ في الاتصال"
            if (m.startsWith("HTTP ")) "السيرفر رد بخطأ ($m) على /api/catalog." else m
        }
    }

    // ------------------------------------------------------------ catalog parsing
    // The server's JSON is read tolerantly: several common field names are accepted,
    // so a small difference in naming does not break the app.

    fun parseCatalog(base: String, text: String): List<Song> {
        val t = text.trim()
        val arr: JSONArray = if (t.startsWith("[")) {
            JSONArray(t)
        } else {
            val o = JSONObject(t)
            listOf("songs", "tracks", "items", "catalog", "data", "results")
                .firstNotNullOfOrNull { k -> o.optJSONArray(k) }
                ?: throw IllegalStateException("no list in response")
        }
        val out = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseSong(base, o)?.let { out.add(it) }
        }
        if (arr.length() > 0 && out.isEmpty()) throw IllegalStateException("no song could be read")
        return out
    }

    private fun parseSong(base: String, o: JSONObject): Song? {
        if (o.optBoolean("hidden", false)) return null
        val id = text(first(o, "id", "_id", "songId", "song_id", "uuid")) ?: return null
        val title = text(first(o, "title", "name", "songTitle")) ?: return null
        val artist = text(first(o, "artist", "artistName", "artist_name", "artists", "singer")) ?: ""
        val album = text(first(o, "album", "albumTitle", "album_name")) ?: ""
        val audio = urlOf(first(o, "audio", "audioUrl", "audio_url", "stream", "streamUrl", "stream_url", "url", "src", "streams", "qualities", "sources"))
            ?.let { absolute(base, it) }
            ?: "$base/api/stream/$id"
        val cover = urlOf(first(o, "cover", "coverUrl", "cover_url", "artwork", "image", "thumbnail", "art"))
            ?.let { absolute(base, it) }
        return Song(
            id = id, title = title, artist = artist, album = album,
            c1 = palette[(id.hashCode() and 0x7fffffff) % palette.size].first,
            c2 = palette[(id.hashCode() and 0x7fffffff) % palette.size].second,
            seconds = seconds(o), audioUrl = audio, coverUrl = cover,
            artistId = (o.opt("artistId") as? Number)?.toInt(),
            albumId = (o.opt("albumId") as? Number)?.toInt(),
            sugar = text(first(o, "source")) == "artist",
            hasLyrics = o.optBoolean("hasLyrics", false),
            offline = o.optBoolean("offline", false),
            note = o.optString("note", ""),
        )
    }

    fun songsFrom(base: String, arr: JSONArray?): List<Song> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseSong(base, it) } }
    }

    private fun artistOf(o: JSONObject) = ArtistInfo(o.optInt("id"), o.optString("name"), o.optString("bio"), o.optBoolean("sugar"))
    // org.json turns a JSON null into the text "null", so nullable strings are read through here.
    private fun nullableString(o: JSONObject, key: String): String? =
        if (o.isNull(key)) null else o.optString(key).ifBlank { null }

    @Suppress("UNUSED_PARAMETER")
    private fun albumOf(o: JSONObject, base: String) = AlbumInfo(
        o.optInt("id"), o.optString("title"), o.optString("artist"),
        nullableString(o, "cover"), o.optInt("count"),
    )

    private fun showOf(o: JSONObject) = ShowInfo(
        o.optInt("id"), o.optString("title"), o.optString("author"), o.optString("description"),
        o.optString("language"), o.optString("category"), nullableString(o, "cover"),
        o.optInt("episodeCount"), o.optBoolean("sugar"),
    )

    private fun episodeSong(show: ShowInfo, o: JSONObject): Song? {
        val id = o.optInt("id", -1)
        if (id < 0) return null
        val streams = o.optJSONObject("streams")
        val url = streams?.optString("normal")?.ifBlank { null } ?: streams?.optString("high")?.ifBlank { null } ?: return null
        val pal = palette[(show.id and 0x7fffffff) % palette.size]
        return Song(
            id = "ep:$id", title = o.optString("title"), artist = show.title, album = "",
            c1 = pal.first, c2 = pal.second, seconds = o.optInt("seconds"), audioUrl = url, coverUrl = show.cover,
            kind = 1, showId = show.id, offline = o.optBoolean("offline"), description = o.optString("description"), date = o.optString("date"),
        )
    }

    /** Everything below runs on a background thread. */
    fun shows(base: String): List<ShowInfo> {
        val arr = getJson("$base/api/podcasts").optJSONArray("shows") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::showOf) }
    }

    fun showPage(base: String, id: Int): ShowPage {
        val j = getJson("$base/api/podcasts/$id")
        val show = showOf(j.getJSONObject("show"))
        val arr = j.optJSONArray("episodes")
        val eps = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { episodeSong(show, it) } }
        return ShowPage(show, eps)
    }

    fun artists(base: String): List<ArtistInfo> {
        val arr = getJson("$base/api/artists").optJSONArray("artists") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::artistOf) }
    }

    fun artistPage(base: String, id: Int): ArtistPage {
        val j = getJson("$base/api/artists/$id")
        val albums = j.optJSONArray("albums")
        return ArtistPage(
            artistOf(j.getJSONObject("artist")),
            songsFrom(base, j.optJSONArray("songs")),
            if (albums == null) emptyList() else (0 until albums.length()).mapNotNull { albums.optJSONObject(it)?.let { o -> albumOf(o, base) } },
        )
    }

    fun albumPage(base: String, id: Int): AlbumPage {
        val j = getJson("$base/api/albums/$id")
        val al = j.getJSONObject("album")
        val artist = al.optJSONObject("artist")
        return AlbumPage(
            AlbumInfo(al.optInt("id"), al.optString("title"), artist?.optString("name") ?: "", nullableString(al, "cover")),
            artist?.let(::artistOf),
            songsFrom(base, j.optJSONArray("songs")),
        )
    }

    fun search(base: String, q: String): SearchResult {
        val j = getJson("$base/api/search?q=" + java.net.URLEncoder.encode(q, "UTF-8"))
        val ar = j.optJSONArray("artists")
        val al = j.optJSONArray("albums")
        val sh = j.optJSONArray("shows")
        return SearchResult(
            songsFrom(base, j.optJSONArray("songs")),
            if (ar == null) emptyList() else (0 until ar.length()).mapNotNull { ar.optJSONObject(it)?.let(::artistOf) },
            if (al == null) emptyList() else (0 until al.length()).mapNotNull { al.optJSONObject(it)?.let { o -> albumOf(o, base) } },
            if (sh == null) emptyList() else (0 until sh.length()).mapNotNull { sh.optJSONObject(it)?.let(::showOf) },
        )
    }

    /** Arabic-friendly matching: ignores diacritics, tatweel and the usual spelling variants. */
    fun normAr(s: String): String = s.lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace(Regex("\\s+"), " ").trim()

    private val palette = listOf(
        Color(0xFFFF6FB5) to Color(0xFF7A4CFF),
        Color(0xFFFFA06B) to Color(0xFFFF6FB5),
        Color(0xFF7A4CFF) to Color(0xFF2B1553),
        Color(0xFFFF6FB5) to Color(0xFFFFD36B),
        Color(0xFF6BD6FF) to Color(0xFF7A4CFF),
        Color(0xFFFF8FD0) to Color(0xFF5B3CC4),
        Color(0xFF8A6BFF) to Color(0xFFFF6FB5),
        Color(0xFFFFD36B) to Color(0xFFFF7AB8),
    )

    private fun first(o: JSONObject, vararg keys: String): Any? {
        for (k in keys) if (o.has(k) && !o.isNull(k)) return o.opt(k)
        return null
    }

    private fun text(v: Any?): String? = when (v) {
        is String -> v.trim().ifEmpty { null }
        is Number -> v.toString()
        is JSONArray -> (0 until v.length()).mapNotNull { text(v.opt(it)) }.joinToString("، ").ifEmpty { null }
        is JSONObject -> text(v.opt("name")) ?: text(v.opt("title"))
        else -> null
    }

    private fun urlOf(v: Any?): String? = when (v) {
        is String -> v.trim().ifEmpty { null }
        is JSONArray -> if (v.length() > 0) urlOf(v.opt(0)) else null
        is JSONObject -> {
            val pref = listOf("normal", "medium", "low", "high", "hq", "320", "192", "url", "src")
            pref.firstNotNullOfOrNull { k -> if (v.has(k)) urlOf(v.opt(k)) else null }
                ?: v.keys().asSequence().firstNotNullOfOrNull { k -> urlOf(v.opt(k)) }
        }
        else -> null
    }

    private fun absolute(base: String, u: String): String = when {
        u.startsWith("http://") || u.startsWith("https://") -> u
        u.startsWith("/") -> base + u
        else -> "$base/$u"
    }

    private fun seconds(o: JSONObject): Int {
        for (k in listOf("duration", "durationSec", "duration_sec", "seconds", "length")) {
            val n = (o.opt(k) as? Number)?.toDouble() ?: (o.opt(k) as? String)?.toDoubleOrNull() ?: continue
            return if (n >= 30000) (n / 1000).toInt() else n.toInt()
        }
        for (k in listOf("durationMs", "duration_ms")) {
            val n = (o.opt(k) as? Number)?.toDouble() ?: continue
            return (n / 1000).toInt()
        }
        return 0
    }
}

/** Downloads cover pictures once, then keeps them on the phone so they cost no bandwidth next time. */
object CoverCache {
    @Volatile var dir: java.io.File? = null

    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun peek(url: String?): ImageBitmap? = url?.let { cache.get(it)?.asImageBitmap() }

    private fun fileFor(url: String): java.io.File? {
        val d = dir ?: return null
        val h = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return java.io.File(d, h)
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 600 && bounds.outHeight / (sample * 2) >= 600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it.asImageBitmap() }
        try {
            val f = fileFor(url)
            val saved = if (f != null && f.exists()) f.readBytes() else null
            val bytes = saved ?: Api.getBytes(url, 8_000_000).also { b ->
                try { f?.writeBytes(b) } catch (e: Exception) { /* cache is optional */ }
            }
            val bmp = decode(bytes)
            if (bmp != null) {
                cache.put(url, bmp)
                bmp.asImageBitmap()
            } else null
        } catch (e: Exception) {
            null
        }
    }
}
