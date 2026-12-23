package com.shugar

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Songs kept on the phone, only those whose licence allows it. */
object Offline {
    val items = mutableStateListOf<Song>()
    var wifiOnly by mutableStateOf(false)
        private set
    private val busy = mutableSetOf<String>()
    private var dir: File? = null
    private var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun init(ctx: Context) {
        if (dir != null) return
        app = ctx.applicationContext
        dir = File(ctx.filesDir, "offline").apply { mkdirs() }
        wifiOnly = ctx.getSharedPreferences("shugar", Context.MODE_PRIVATE).getBoolean("wifiOnly", false)
        try {
            val a = JSONArray(File(dir, "list.json").readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.getString("id")
                if (file(id)?.exists() == true) items.add(Song(id, o.getString("title"), o.optString("artist"), o.optString("album"),
                    Color(o.optInt("c1")), Color(o.optInt("c2")), o.optInt("seconds"), o.optString("url"),
                    o.optString("cover").ifBlank { null }, offline = true, kind = o.optInt("kind"), showId = if (o.has("show")) o.getInt("show") else null))
            }
        } catch (e: Exception) { }
    }

    private fun file(id: String) = dir?.let { File(it, "${id.filter(Char::isLetterOrDigit)}.m4a") }
    fun has(id: String) = items.any { it.id == id }
    fun uri(id: String): String? = file(id)?.takeIf { it.exists() }?.let { Uri.fromFile(it).toString() }

    fun updateWifiOnly(v: Boolean) {
        wifiOnly = v
        app?.getSharedPreferences("shugar", Context.MODE_PRIVATE)?.edit()?.putBoolean("wifiOnly", v)?.apply()
    }

    private fun save() {
        val a = JSONArray()
        items.forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("album", it.album)
                .put("c1", it.c1.toArgb()).put("c2", it.c2.toArgb()).put("seconds", it.seconds)
                .put("kind", it.kind).put("show", it.showId).put("url", it.audioUrl).put("cover", it.coverUrl ?: ""))
        }
        try { File(dir, "list.json").writeText(a.toString()) } catch (e: Exception) { }
    }

    private fun toast(ctx: Context, s: String) = Toast.makeText(ctx.applicationContext, s, Toast.LENGTH_SHORT).show()

    fun download(ctx: Context, s: Song) {
        val target = file(s.id) ?: return
        val net = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (wifiOnly && net.isActiveNetworkMetered) return toast(ctx, "التحميل مسموح على الواي فاي بس")
        if (!busy.add(s.id)) return
        toast(ctx, "بيحمّل…")
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val part = File(target.path + ".part")
                try {
                    val c = URL(s.audioUrl).openConnection() as HttpURLConnection
                    try {
                        c.connectTimeout = 8000
                        c.readTimeout = 20000
                        c.setRequestProperty("ngrok-skip-browser-warning", "1")
                        check(c.responseCode == 200)
                        c.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
                    } finally { c.disconnect() }
                    part.renameTo(target)
                } catch (e: Exception) {
                    part.delete()
                    Diag.log("التحميل: ${e.message}")
                    false
                }
            }
            busy.remove(s.id)
            if (ok && !has(s.id)) { items.add(0, s); save() }
            toast(ctx, if (ok) "اتحمّلت" else "التحميل فشل")
        }
    }

    fun remove(id: String) {
        file(id)?.delete()
        items.removeAll { it.id == id }
        save()
    }

    /** After a fresh catalog: drop what was hidden, expired or no longer allowed offline. */
    fun prune(catalog: List<Song>) {
        val allowed = catalog.filter { it.offline }.map { it.id }.toSet()
        items.filter { it.kind == 0 }.map { it.id }.filter { it !in allowed }.forEach(::remove)
    }
}

@Composable
fun DownloadsTab(player: PlayerState) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 220.dp)) {
        item {
            T(if (Offline.wifiOnly) "التحميل: واي فاي بس ✓" else "التحميل: أي شبكة (دوس للواي فاي بس)", 13, true, Pink,
                Modifier.clickable { Offline.updateWifiOnly(!Offline.wifiOnly) }.padding(8.dp))
        }
        if (Offline.items.isEmpty()) item { T("مفيش تحميلات لسه. من ⋮ على الأغنية دوس حمّل.", 13, color = Soft) }
        items(Offline.items, key = { it.id }) { s ->
            if (s.kind == 0) SongRow(s, player, Offline.items.filter { it.kind == 0 })
            else T("🎙️ ${s.title}", 14, true, modifier = Modifier.fillMaxWidth().clickable { player.play(s, listOf(s)) }.padding(12.dp))
        }
    }
}

@Composable
fun FollowButton(key: String) {
    val on = key in Shelf.follows
    T(if (on) "متابَع ✓" else "+ متابعة", 14, true, Pink, Modifier.clickable { Shelf.follow(key, !on) }.padding(10.dp))
}
