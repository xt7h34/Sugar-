package com.shugar

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: Int, val name: String, val songs: List<String>)

/** Likes and playlists. The server keeps them per account; the phone keeps a copy to show offline. */
object Shelf {
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var follows by mutableStateOf<Set<String>>(emptySet())
        private set
    var yearTotal by mutableIntStateOf(0)
        private set
    var yearTop by mutableStateOf<List<Pair<String, Int>>>(emptyList())
        private set
    private var app: Context? = null
    private var prefs: Prefs? = null
    private var player: PlayerState? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun sp() = app!!.getSharedPreferences("shugar", Context.MODE_PRIVATE)

    fun start(ctx: Context, p: Prefs, pl: PlayerState) {
        app = ctx.applicationContext
        prefs = p
        player = pl
        val owner = sp().getString("shelfOwner", "") ?: ""
        if (owner.isNotEmpty() && owner != p.accountHash) {
            // another account (or signed out): drop the previous listener's library
            playlists = emptyList()
            follows = emptySet()
            yearTotal = 0
            yearTop = emptyList()
            pl.setLikes(emptyList())
            sp().edit().remove("shelf").remove("shelfOwner").apply()
        }
        if (p.token == null) return
        try { sp().getString("shelf", null)?.let { val j = JSONObject(it); playlists = parse(j); follows = followsOf(j); readYear(j) } } catch (e: Exception) { }
        val first = sp().getString("shelfOwner", "") != p.accountHash
        send(if (first) JSONObject().put("op", "merge").put("likes", JSONArray(pl.liked.toList())) else null, quiet = true)
    }

    private fun parse(j: JSONObject): List<Playlist> {
        val a = j.optJSONArray("playlists") ?: return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val s = o.getJSONArray("songs")
            Playlist(o.getInt("id"), o.getString("name"), (0 until s.length()).map { s.getString(it) })
        }
    }

    private fun readYear(j: JSONObject) {
        val y = j.optJSONObject("year") ?: return
        val a = y.optJSONArray("top") ?: return
        yearTotal = y.optInt("total")
        yearTop = (0 until a.length()).map { a.getJSONObject(it).getString("id") to a.getJSONObject(it).getInt("n") }
    }

    private fun followsOf(j: JSONObject): Set<String> {
        val a = j.optJSONArray("follows") ?: return emptySet()
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }

    fun follow(key: String, on: Boolean) = send(JSONObject().put("op", "follow").put("key", key).put("on", on))

    /** Sends one change (or just reads, when [op] is null) and shows what the server answers. */
    fun send(op: JSONObject?, quiet: Boolean = false, done: String? = null) {
        val p = prefs ?: return
        val token = p.token ?: return
        val owner = p.accountHash
        scope.launch {
            try {
                val j = withContext(Dispatchers.IO) {
                    val url = Library.base + "/api/library"
                    if (op == null) Api.getJson(url, token) else Api.postJson(url, op, token)
                }
                if (p.token != token) return@launch
                playlists = parse(j)
                follows = followsOf(j)
                readYear(j)
                val l = j.getJSONArray("likes")
                player?.setLikes((0 until l.length()).map { l.getString(it) })
                sp().edit().putString("shelf", j.toString()).putString("shelfOwner", owner).apply()
                done?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log("المكتبة: ${e.message}")
                if (!quiet) Toast.makeText(app, "التغيير ما اتحفظش، السيرفر مش متاح", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun change(op: String, id: Int = 0, songId: String = "", name: String = "", done: String? = null) =
        send(JSONObject().put("op", op).put("id", id).put("songId", songId).put("name", name), done = done)
}

/** The three-dots menu of a song. */
@Composable
fun SongMenu(song: Song, player: PlayerState, inPlaylist: Int? = null) {
    val ctx = LocalContext.current
    val open = LocalOpen.current
    var shown by remember { mutableStateOf(false) }
    var lists by remember { mutableStateOf(false) }
    Box {
        IconBtn(Icons.Rounded.MoreVert, 36.dp, Soft) { lists = false; shown = true }
        DropdownMenu(shown, { shown = false }, containerColor = Mid) {
            @Composable
            fun item(label: String, action: () -> Unit) =
                DropdownMenuItem(text = { T(label, 14) }, onClick = { shown = false; action() })
            if (lists) {
                if (Shelf.playlists.isEmpty()) item("اعمل قايمة من مكتبتك الأول") {}
                Shelf.playlists.forEach { l -> item(l.name) { Shelf.change("add", l.id, song.id, done = "اتضافت لـ ${l.name}") } }
            } else {
                item("شغّل بعده") { player.enqueue(song, next = true) }
                item("ضيف للطابور") { player.enqueue(song, next = false) }
                DropdownMenuItem(text = { T("ضيف لقايمة", 14) }, onClick = { lists = true })
                song.artistId?.let { id -> item("صفحة الفنان") { open(Detail.Artist(id)) } }
                song.albumId?.let { id -> item("صفحة الألبوم") { open(Detail.Album(id)) } }
                if (Offline.has(song.id)) item("امسح التحميل") { Offline.remove(song.id) }
                else if (song.offline) item("حمّل") { Offline.download(ctx, song) }
                item("شارك") {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${song.title} - ${song.artist}\n${BuildConfig.BOT_URL}/api/s/${song.id}")
                    ctx.startActivity(Intent.createChooser(send, "مشاركة"))
                }
                if (inPlaylist != null) item("شيل من القايمة") { Shelf.change("remove", inPlaylist, song.id) }
            }
        }
    }
}

@Composable
fun PlaylistsTab(player: PlayerState) {
    var openId by remember { mutableStateOf<Int?>(null) } // 0 = favorites
    var name by remember { mutableStateOf("") }
    val byId = Library.songs.associateBy { it.id }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 220.dp)) {
        item {
            Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (name.isEmpty()) T("اسم قايمة جديدة", 14, color = Soft)
                    BasicTextField(name, { name = it.take(60) }, singleLine = true, cursorBrush = SolidColor(Pink),
                        textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 14.sp),
                        modifier = Modifier.fillMaxWidth())
                }
                T("إنشاء", 14, true, Pink, Modifier.clickable {
                    if (name.isNotBlank()) { Shelf.change("create", name = name.trim()); name = "" }
                }.padding(8.dp))
            }
        }
        if (Shelf.yearTotal > 0) item(key = "year") {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(14.dp)) {
                T("سنتك مع Sugar Music", 15, true, Pink)
                T("${Shelf.yearTotal} استماع السنة دي", 12, color = Soft)
                Shelf.yearTop.mapNotNull { (id, n) -> byId[id]?.let { it to n } }.forEachIndexed { i, (s, n) ->
                    T("${i + 1}. ${s.title} - ${s.artist} ($n)", 13, maxLines = 1)
                }
            }
        }
        val all = listOf(Playlist(0, "الأغاني المفضلة", player.liked.toList())) + Shelf.playlists
        all.forEach { l ->
            val songs = l.songs.mapNotNull { byId[it] }
            item(key = "l${l.id}") {
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp))
                        .clickable { openId = if (openId == l.id) null else l.id }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(l.name, 15, true)
                        T("${songs.size} أغنية", 12, color = Soft)
                    }
                    if (l.id != 0 && openId == l.id) T("امسح القايمة", 12, color = Pink,
                        modifier = Modifier.clickable { Shelf.change("delete", l.id) }.padding(8.dp))
                }
            }
            if (openId == l.id) items(songs, key = { "l${l.id}s${it.id}" }) {
                SongRow(it, player, songs, inPlaylist = l.id.takeIf { x -> x != 0 })
            }
        }
    }
}
