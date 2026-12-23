package com.shugar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

// ---------------------------------------------------------------- small controls

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (selected) Pink else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
    ) { T(text, 13, true, if (selected) Deep else Color.White) }
}

@Composable
private fun SkipButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { T(label, 15, true) }
}

private fun speedLabel(x: Float): String = if (x == x.toInt().toFloat()) "${x.toInt()}x" else "${x}x"

@Composable
fun SpeedRow(player: PlayerState) {
    Column(Modifier.fillMaxWidth()) {
        T("سرعة التشغيل", 13, true, Soft)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)) { x ->
                Chip(speedLabel(x), abs(player.speed - x) < 0.01f) { player.changeSpeed(x) }
            }
        }
    }
}

@Composable
fun SleepRow(player: PlayerState) {
    val now = System.currentTimeMillis()
    val left = if (player.sleepAt > now) ((player.sleepAt - now) / 60_000L).toInt() + 1 else 0
    val endMode = player.sleepEnd != null
    val itemName = if (player.current?.kind == 1) "الحلقة" else "الأغنية"
    Column(Modifier.fillMaxWidth()) {
        T(
            "مؤقت النوم" + (if (left > 0) "  ·  باقي $left د" else if (endMode) "  ·  هيقف بعد ما تخلص $itemName" else ""),
            13, true, Soft,
        )
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip("إيقاف", left == 0 && !endMode) { player.setSleepMinutes(0) } }
            items(listOf(15, 30, 45, 60)) { m -> Chip("$m د", false) { player.setSleepMinutes(m) } }
            item { Chip("نهاية $itemName", endMode) { player.setSleepAfterCurrent() } }
        }
    }
}

// ---------------------------------------------------------------- the player for an episode

@Composable
fun PodcastPlayerView(player: PlayerState, s: Song, onClose: () -> Unit) {
    val open = LocalOpen.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Mid, Deep)))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.KeyboardArrowDown, onClick = onClose)
                Spacer(Modifier.weight(1f))
                T("بودكاست", 14, color = Soft)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(44.dp))
            }
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.size(250.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(s.c1, s.c2))),
                contentAlignment = Alignment.Center,
            ) {
                if (s.coverUrl.isNullOrBlank()) T(s.artist.take(1), 80, true) else CoverImage(s.coverUrl, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(16.dp))
            T(s.title, 20, true, align = TextAlign.Center, maxLines = 3)
            T(
                s.artist, 14, color = Pink, align = TextAlign.Center, maxLines = 1,
                modifier = Modifier.clickable(enabled = s.showId != null) {
                    s.showId?.let { onClose(); open(Detail.Show(it)) }
                }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            val total = if (player.durationMs > 0) (player.durationMs / 1000).toInt() else s.seconds
            Ltr {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.fillMaxWidth().height(28.dp)
                            .pointerInput(Unit) { detectTapGestures { o -> player.seek(o.x / size.width) } },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.2f)))
                        Box(Modifier.fillMaxWidth(player.progress.coerceIn(0.001f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Pink))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        T(fmt((player.progress * total).toInt()), 12, color = Soft)
                        T("-" + fmt(((1f - player.progress) * total).toInt()), 12, color = Soft)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Ltr {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkipButton("−15") { player.skipBy(-15_000) }
                    IconBtn(Icons.Rounded.SkipPrevious, 48.dp) { player.prev() }
                    Box(
                        Modifier.size(68.dp).clip(CircleShape).background(Pink).clickable { player.toggle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            null, tint = Deep, modifier = Modifier.size(38.dp),
                        )
                    }
                    IconBtn(Icons.Rounded.SkipNext, 48.dp) { player.next() }
                    SkipButton("+30") { player.skipBy(30_000) }
                }
            }
            Spacer(Modifier.height(18.dp))
            SpeedRow(player)
            Spacer(Modifier.height(14.dp))
            SleepRow(player)
            if (s.description.isNotBlank()) {
                Spacer(Modifier.height(18.dp))
                Column(Modifier.fillMaxWidth()) {
                    T("عن الحلقة", 15, true)
                    Spacer(Modifier.height(4.dp))
                    T(s.description, 13, color = Soft)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ---------------------------------------------------------------- tiles and pages

@Composable
fun ShowTile(sh: ShowInfo, onClick: () -> Unit) {
    Column(Modifier.width(120.dp).clickable(onClick = onClick)) {
        Box(
            Modifier.size(120.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Violet, Pink))),
            contentAlignment = Alignment.Center,
        ) {
            if (sh.cover.isNullOrBlank()) T(sh.title.take(1), 38, true) else CoverImage(sh.cover, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(6.dp))
        T(sh.title, 13, true, maxLines = 2)
        if (sh.author.isNotBlank()) T(sh.author, 11, color = Soft, maxLines = 1)
    }
}

/** All the podcasts. */
@Composable
fun PodcastsScreen(onBack: () -> Unit) {
    val open = LocalOpen.current
    val shows = Library.shows
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        T("رجوع", 14, true, Pink, Modifier.clickable(onClick = onBack).padding(vertical = 8.dp))
        T("بودكاست", 26, true)
        Spacer(Modifier.height(12.dp))
        if (shows.isEmpty()) {
            T("مفيش بودكاست لسه.", 14, color = Soft)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(120.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 220.dp),
            ) {
                items(shows) { sh -> ShowTile(sh) { open(Detail.Show(sh.id)) } }
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Song, queue: List<Song>, player: PlayerState) {
    val isCurrent = player.current?.id == ep.id
    val frac = if (isCurrent) player.progress else player.resumeFraction(ep)
    val played = player.isPlayed(ep) && !isCurrent
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp))
            .clickable { if (isCurrent) player.toggle() else player.play(ep, queue) }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(if (isCurrent) Pink else Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isCurrent && player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null, tint = if (isCurrent) Deep else Color.White,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(ep.title, 15, true, if (isCurrent) Pink else Color.White, maxLines = 2)
                val minutes = (ep.seconds + 59) / 60
                T(
                    listOf(ep.date.take(10), "$minutes د", if (played) "اتسمعت ✓" else "").filter { it.isNotBlank() }.joinToString("  ·  "),
                    12, color = Soft,
                )
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            if (Offline.has(ep.id)) T("محمّلة ✓", 12, color = Pink, modifier = Modifier.clickable { Offline.remove(ep.id) }.padding(8.dp))
            else if (ep.offline) T("حمّل", 12, color = Pink, modifier = Modifier.clickable { Offline.download(context, ep) }.padding(8.dp))
        }
        if (frac > 0.01f && !played) {
            Spacer(Modifier.height(8.dp))
            Ltr {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(frac.coerceIn(0.01f, 1f)).height(4.dp).background(Pink))
                }
            }
        }
    }
}

/** One podcast: its description and episodes (newest first). */
@Composable
fun ShowScreen(id: Int, player: PlayerState, onBack: () -> Unit) {
    var data by remember(id) { mutableStateOf<ShowPage?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        failed = false
        data = null
        try {
            data = withContext(Dispatchers.IO) { Api.showPage(Library.base, id) }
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
            item { Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { T(if (failed) "مقدرتش أحمّل البودكاست" else "بيحمّل…", 14, color = Soft) } }
        } else {
            // plays from the tapped episode towards the newer ones
            val queue = d.episodes.sortedBy { it.date }
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(180.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Violet, Pink))),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (d.show.cover.isNullOrBlank()) T(d.show.title.take(1), 60, true) else CoverImage(d.show.cover, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    T(d.show.title, 22, true, align = TextAlign.Center)
                    if (d.show.author.isNotBlank()) T(d.show.author, 14, color = Soft)
                    FollowButton("s:${d.show.id}")
                    if (d.show.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        T(d.show.description, 13, color = Soft, align = TextAlign.Center)
                    }
                    val first = queue.firstOrNull { !player.isPlayed(it) } ?: queue.firstOrNull()
                    if (first != null) {
                        Spacer(Modifier.height(14.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(20.dp)).background(Pink)
                                .clickable { player.play(first, queue) }.padding(horizontal = 22.dp, vertical = 8.dp),
                        ) { T("شغّل من الأول", 14, true, Deep) }
                    }
                }
            }
            item { T("الحلقات (${d.episodes.size})", 17, true) }
            items(d.episodes) { ep -> EpisodeRow(ep, queue, player) }
        }
    }
}
