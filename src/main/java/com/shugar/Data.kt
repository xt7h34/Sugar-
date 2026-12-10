package com.shugar

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

/** One song of the catalog. In this first build the catalog is demo data (no audio yet). */
data class Song(
    val id: Int,
    val title: String,
    val artist: String,
    val album: String,
    val c1: Color,
    val c2: Color,
    val seconds: Int,
)

object Demo {
    private fun s(id: Int, t: String, a: String, al: String, c1: Long, c2: Long, sec: Int) =
        Song(id, t, a, al, Color(c1), Color(c2), sec)

    val songs: List<Song> = listOf(
        s(1, "ليلة نجوم", "فنان تجريبي", "ألبوم الليل", 0xFFFF6FB5, 0xFF7A4CFF, 214),
        s(2, "سكر زيادة", "فنانة تجريبية", "حلويات", 0xFFFFA06B, 0xFFFF6FB5, 187),
        s(3, "غرفة وردية", "فنان تجريبي", "ألبوم الليل", 0xFF7A4CFF, 0xFF2B1553, 242),
        s(4, "مصاصة", "فرقة تجريبية", "حلويات", 0xFFFF6FB5, 0xFFFFD36B, 175),
        s(5, "نجمة في الشعر", "فنانة تجريبية", "تجاعيد", 0xFFFFD36B, 0xFFFF6FB5, 203),
        s(6, "سماعات كبيرة", "فرقة تجريبية", "تجاعيد", 0xFF6BD6FF, 0xFF7A4CFF, 228),
        s(7, "أرجوحة", "فنان تجريبي", "حافة الكارت", 0xFFFF8FD0, 0xFF5B3CC4, 196),
        s(8, "ضحكة", "فنانة تجريبية", "حافة الكارت", 0xFFFFB86B, 0xFFFF5FA2, 168),
        s(9, "تحميل 100%", "فرقة تجريبية", "إشارات", 0xFF8A6BFF, 0xFFFF6FB5, 251),
        s(10, "بريق", "فنان تجريبي", "إشارات", 0xFFFF6FB5, 0xFF3B1E7A, 190),
        s(11, "نوم هادي", "فنانة تجريبية", "تجاعيد", 0xFF4B3A8F, 0xFF1D1038, 260),
        s(12, "فرحانة", "فرقة تجريبية", "حلويات", 0xFFFFD36B, 0xFFFF7AB8, 181),
    )
}

/** Playback state. The progress is simulated for now: real streaming comes with the server. */
class PlayerState {
    var current by mutableStateOf<Song?>(null)
    var playing by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    val liked: SnapshotStateList<Int> = mutableStateListOf()

    fun play(s: Song) {
        if (current?.id != s.id) {
            current = s
            progress = 0f
        }
        playing = true
    }

    fun toggle() {
        if (current != null) playing = !playing
    }

    private fun index(): Int = Demo.songs.indexOfFirst { it.id == current?.id }

    fun next() {
        val i = index()
        play(Demo.songs[(i + 1).mod(Demo.songs.size)])
        progress = 0f
    }

    fun prev() {
        val i = index()
        play(Demo.songs[(i - 1).mod(Demo.songs.size)])
        progress = 0f
    }

    fun seek(f: Float) {
        progress = f.coerceIn(0f, 1f)
    }

    fun toggleLike(id: Int) {
        if (liked.contains(id)) liked.remove(id) else liked.add(id)
    }
}

@Composable
fun PlayerTicker(p: PlayerState) {
    val cur = p.current
    LaunchedEffect(p.playing, cur?.id) {
        while (p.playing) {
            delay(200)
            val s = p.current ?: break
            p.progress += 0.2f / s.seconds
            if (p.progress >= 1f) p.next()
        }
    }
}

/** Shugar's look settings, kept on the phone. mode: 0 = full, 1 = face only, 2 = off. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("shugar", Context.MODE_PRIVATE)
    var mode by mutableIntStateOf(sp.getInt("mode", 0))
        private set
    var reduce by mutableStateOf(sp.getBoolean("reduce", false))
        private set

    fun updateMode(v: Int) {
        mode = v
        sp.edit().putInt("mode", v).apply()
    }

    fun updateReduce(v: Boolean) {
        reduce = v
        sp.edit().putBoolean("reduce", v).apply()
    }
}
