package com.shugar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// ---------------------------------------------------------------- navigation

sealed interface Detail {
    data class Artist(val id: Int) : Detail
    data class Album(val id: Int) : Detail
    data class Show(val id: Int) : Detail
    data object Podcasts : Detail
}

/** Screens call this to open an artist or album page. */
val LocalOpen = staticCompositionLocalOf<(Detail) -> Unit> { {} }

// ---------------------------------------------------------------- small pieces

@Composable
fun ArtistAvatar(a: ArtistInfo, size: Dp, modifier: Modifier = Modifier) {
    val s = Library.songs.firstOrNull { it.artistId == a.id }
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(s?.c1 ?: Pink, s?.c2 ?: Violet))),
        contentAlignment = Alignment.Center,
    ) {
        if (s?.coverUrl.isNullOrBlank()) T(a.name.take(1), (size.value / 2.4f).toInt(), true)
        else CoverImage(s?.coverUrl, Modifier.fillMaxSize())
    }
}

@Composable
fun ArtistTile(a: ArtistInfo, onClick: () -> Unit) {
    Column(Modifier.width(88.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        ArtistAvatar(a, 78.dp)
        Spacer(Modifier.height(6.dp))
        T(a.name, 12, true, align = TextAlign.Center, maxLines = 1)
    }
}

@Composable
fun AlbumTile(a: AlbumInfo, onClick: () -> Unit) {
    Column(Modifier.width(110.dp).clickable(onClick = onClick)) {
        Box(
            Modifier.size(110.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Pink, Violet))),
            contentAlignment = Alignment.Center,
        ) {
            if (a.cover.isNullOrBlank()) T(a.title.take(1), 34, true) else CoverImage(a.cover, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(6.dp))
        T(a.title, 12, true, maxLines = 1)
        if (a.artist.isNotBlank()) T(a.artist, 11, color = Soft, maxLines = 1)
    }
}

@Composable
private fun Pill(text: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (filled) Pink else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
    ) { T(text, 14, true, if (filled) Deep else Color.White) }
}

@Composable
private fun PageMessage(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { T(text, 14, color = Soft) }
}

// ---------------------------------------------------------------- artist page

@Composable
fun ArtistScreen(id: Int, player: PlayerState, onBack: () -> Unit) {
    val open = LocalOpen.current
    var data by remember(id) { mutableStateOf<ArtistPage?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        failed = false
        data = null
        try {
            data = withContext(Dispatchers.IO) { Api.artistPage(Library.base, id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 220.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { T("رجوع", 14, true, Pink, Modifier.clickable(onClick = onBack).padding(vertical = 8.dp)) }
        val d = data
        if (d == null) {
            item { PageMessage(if (failed) "مقدرتش أحمّل صفحة الفنان" else "بيحمّل…") }
        } else {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtistAvatar(d.artist, 120.dp)
                    Spacer(Modifier.height(10.dp))
                    T(d.artist.name, 24, true, align = TextAlign.Center)
                    FollowButton("a:${d.artist.id}")
                    if (d.artist.sugar) {
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Pink.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 3.dp)) {
                            T("Sugar Artist", 12, true, Pink)
                        }
                    }
                    if (d.artist.bio.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        T(d.artist.bio, 13, color = Soft, align = TextAlign.Center)
                    }
                    if (d.songs.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Pill("تشغيل الكل", true) { player.play(d.songs.first(), d.songs) }
                    }
                }
            }
            if (d.albums.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(10.dp))
                    T("الألبومات", 17, true)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(d.albums) { al -> AlbumTile(al.copy(artist = "")) { open(Detail.Album(al.id)) } }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (d.songs.isNotEmpty()) item { T("الأغاني", 17, true) }
            items(d.songs) { SongRow(it, player, d.songs) }
        }
    }
}

// ---------------------------------------------------------------- album page

@Composable
fun AlbumScreen(id: Int, player: PlayerState, onBack: () -> Unit) {
    val open = LocalOpen.current
    var data by remember(id) { mutableStateOf<AlbumPage?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        failed = false
        data = null
        try {
            data = withContext(Dispatchers.IO) { Api.albumPage(Library.base, id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 220.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { T("رجوع", 14, true, Pink, Modifier.clickable(onClick = onBack).padding(vertical = 8.dp)) }
        val d = data
        if (d == null) {
            item { PageMessage(if (failed) "مقدرتش أحمّل الألبوم" else "بيحمّل…") }
        } else {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(200.dp).clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(Pink, Violet))),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (d.album.cover.isNullOrBlank()) T(d.album.title.take(1), 64, true) else CoverImage(d.album.cover, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    T(d.album.title, 22, true, align = TextAlign.Center)
                    val artist = d.artist
                    if (artist != null) {
                        T(artist.name, 14, color = Soft, modifier = Modifier.clickable { open(Detail.Artist(artist.id)) }.padding(4.dp))
                    }
                    if (d.songs.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Pill("تشغيل الكل", true) { player.play(d.songs.first(), d.songs) }
                    }
                }
            }
            items(d.songs) { SongRow(it, player, d.songs) }
        }
    }
}

// ---------------------------------------------------------------- lyrics

class LyricLine(val t: Double, val text: String)
class Lyrics(val text: String, val lines: List<LyricLine>?)

object LyricsRepo {
    private val cache = HashMap<String, Lyrics>()

    /** Returns the lyrics, or an empty [Lyrics] when the song has none. Throws on connection problems. */
    suspend fun load(base: String, id: String): Lyrics {
        synchronized(cache) { cache[id] }?.let { return it }
        val result = withContext(Dispatchers.IO) {
            try {
                parse(Api.getJson("$base/api/songs/$id/lyrics"))
            } catch (e: AuthException) {
                if (e.status == 404) Lyrics("", null) else throw e
            }
        }
        synchronized(cache) { cache[id] = result }
        return result
    }

    private fun parse(j: JSONObject): Lyrics {
        val arr = j.optJSONArray("synced")
        val lines = if (arr == null) null else (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { LyricLine(it.optDouble("t", 0.0), it.optString("line")) }
        }
        return Lyrics(j.optString("text"), lines?.takeIf { it.isNotEmpty() })
    }
}

@Composable
fun LyricsPanel(song: Song, player: PlayerState, modifier: Modifier = Modifier) {
    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    var failed by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(song.id) {
        failed = false
        lyrics = null
        try {
            lyrics = LyricsRepo.load(Library.base, song.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    Box(modifier.clip(RoundedCornerShape(24.dp)).glass(RoundedCornerShape(24.dp)).padding(16.dp)) {
        val l = lyrics
        when {
            failed -> T("مقدرتش أحمّل الكلمات", 14, color = Soft, modifier = Modifier.align(Alignment.Center))
            l == null -> T("بيحمّل…", 14, color = Soft, modifier = Modifier.align(Alignment.Center))
            l.text.isBlank() && l.lines == null -> T("مفيش كلمات للأغنية دي", 14, color = Soft, modifier = Modifier.align(Alignment.Center))
            l.lines != null -> SyncedLyrics(l.lines, player)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                T(l.text, 17, true, Color.White.copy(alpha = 0.92f), align = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<LyricLine>, player: PlayerState) {
    val state = rememberLazyListState()
    val posSec = player.progress * (player.durationMs / 1000.0)
    val now = lines.indexOfLast { it.t <= posSec }
    LaunchedEffect(now) {
        if (now >= 0) state.animateScrollToItem((now - 2).coerceAtLeast(0))
    }
    LazyColumn(
        Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(lines) { i, line ->
            val current = i == now
            T(
                if (line.text.isBlank()) "♪" else line.text,
                if (current) 22 else 17, true,
                if (current) Pink else Color.White.copy(alpha = 0.55f),
                Modifier.fillMaxWidth().clickable { player.seekMs((line.t * 1000).toLong()) }.padding(vertical = 7.dp),
                align = TextAlign.Center,
            )
        }
    }
}
