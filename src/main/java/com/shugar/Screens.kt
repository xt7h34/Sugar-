package com.shugar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun fmt(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

@Composable
fun IconBtn(icon: ImageVector, size: Dp = 44.dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f)) }
}

@Composable
fun SongRow(song: Song, player: PlayerState, queue: List<Song>? = null, modifier: Modifier = Modifier) {
    val now = player.current?.id == song.id
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(16.dp), if (now) 0.18f else 0.08f)
            .clickable { player.play(song, queue ?: Library.songs) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(song.title, 15, true, if (now) Pink else Color.White, maxLines = 1)
            T(song.artist, 12, color = Soft, maxLines = 1)
        }
        if (song.seconds > 0) T(fmt(song.seconds), 12, color = Soft)
    }
}

/** Shown while the catalog is empty: loading, an error with details, or "nothing uploaded yet". */
@Composable
fun LibraryStatus() {
    if (Library.songs.isNotEmpty()) return
    val scope = rememberCoroutineScope()
    val st = Library.state
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        when (st) {
            is LibState.Loading -> T("بيحمّل الأغاني من السيرفر…", 15, true)
            is LibState.Ok -> {
                T("الكتالوج فاضي", 16, true)
                T("ارفع أغاني من لوحة الإضافة وهتظهر هنا.", 13, color = Soft)
            }
            is LibState.Error -> {
                T("مقدرتش أجيب الأغاني", 16, true, Pink)
                Spacer(Modifier.height(4.dp))
                T(st.message, 13, color = Soft)
                if (st.raw != null) {
                    Spacer(Modifier.height(8.dp))
                    Ltr { T(st.raw, 11, color = Soft, maxLines = 6) }
                }
            }
        }
        if (st !is LibState.Loading) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.clip(RoundedCornerShape(18.dp)).background(Pink)
                    .clickable { scope.launch { Library.reload() } }
                    .padding(horizontal = 18.dp, vertical = 7.dp),
            ) { T("حاول تاني", 13, true, Deep) }
        }
    }
}

// ---------------------------------------------------------------- splash

@Composable
fun SplashScreen(prefs: Prefs, onStart: () -> Unit) {
    var landed by remember { mutableStateOf(false) }
    val y by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (landed || prefs.reduce) 0.dp else (-700).dp,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.55f, stiffness = 120f,
        ),
        label = "fall",
    )
    LaunchedEffect(Unit) { landed = true }
    Box(Modifier.fillMaxSize()) {
        if (prefs.mode == 0) {
            ShugarLive(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 24.dp)
                    .fillMaxWidth().offset(y = y).fadeBottom(0.3f),
                prefs.reduce,
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T("Sugar Music", 38, true, Pink)
            T("موسيقى تسمعها مع صحابك", 16, color = Soft)
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp))
                    .background(Pink).clickable(onClick = onStart),
                contentAlignment = Alignment.Center,
            ) { T("ابدأ", 18, true, Deep) }
        }
    }
}

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(prefs: Prefs, player: PlayerState, onTab: (Int) -> Unit, onSettings: () -> Unit) {
    val songs = Library.songs
    val open = LocalOpen.current
    val sugarArtists = Library.artists.filter { it.sugar }
    val resume = player.lastEpisode?.takeIf { player.resumeFraction(it) > 0.02f && !player.isPlayed(it) }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 220.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (prefs.mode != 2) {
                    FaceAvatar(44.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    T("أهلاً بيك", 13, color = Soft)
                    T("إيه اللي نسمعه النهارده؟", 18, true)
                }
                IconBtn(Icons.Rounded.Settings, onClick = onSettings)
            }
        }
        if (prefs.mode == 0) {
            item {
                // Her picture ends at the card's top edge: the card (fully solid) hides the cut.
                Box(Modifier.fillMaxWidth().height(190.dp)) {
                    ShugarPeek(
                        260.dp, prefs.reduce,
                        Modifier.align(Alignment.BottomEnd).offset(y = 8.dp),
                    )
                }
            }
        } else {
            item { Spacer(Modifier.height(16.dp)) }
        }
        item { LibraryStatus() }
        if (Library.offline) {
            item {
                val scope = rememberCoroutineScope()
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp).glass(RoundedCornerShape(18.dp))
                        .clickable { scope.launch { Library.reload() } }.padding(12.dp),
                ) {
                    T("السيرفر مش متاح، دي آخر قايمة محفوظة", 13, true, Pink)
                    T("اللي سمعته قبل كده ممكن يشتغل. دوس هنا عشان تحاول تاني.", 12, color = Soft)
                }
            }
        }
        if (resume != null) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp).glass(RoundedCornerShape(20.dp))
                        .clickable { player.play(resume, listOf(resume)) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(resume.c1, resume.c2))),
                    ) { CoverImage(resume.coverUrl, Modifier.fillMaxSize()) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T("كمّل من حيث وقفت", 12, color = Pink)
                        T(resume.title, 14, true, maxLines = 1)
                        T(resume.artist, 12, color = Soft, maxLines = 1)
                    }
                    Icon(Icons.Rounded.PlayArrow, null, tint = Pink, modifier = Modifier.size(32.dp))
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().panel(RoundedCornerShape(24.dp), 1f).padding(14.dp)) {
                val played = player.recent.mapNotNull { id -> songs.firstOrNull { it.id == id } }
                T(if (played.isEmpty()) "أحدث الأغاني" else "شغّلت مؤخراً", 17, true)
                Spacer(Modifier.height(10.dp))
                played.ifEmpty { songs }.take(6).chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { s ->
                            Row(
                                Modifier.weight(1f).glass(RoundedCornerShape(14.dp), 0.08f)
                                    .clickable { player.play(s) }.padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Cover(s, 40.dp, 10.dp)
                                Spacer(Modifier.width(8.dp))
                                T(s.title, 13, true, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(18.dp))
            T("أحدث الإضافات", 17, true)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(songs.takeLast(6)) { s ->
                    Column(Modifier.width(120.dp).clickable { player.play(s) }) {
                        Cover(s, 120.dp, 18.dp)
                        Spacer(Modifier.height(6.dp))
                        T(s.title, 13, true, maxLines = 1)
                        T(s.artist, 11, color = Soft, maxLines = 1)
                    }
                }
            }
        }
        if (Library.shows.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T("بودكاست", 17, true, modifier = Modifier.weight(1f))
                    T("الكل", 13, true, Pink, Modifier.clickable { open(Detail.Podcasts) }.padding(6.dp))
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(Library.shows) { sh -> ShowTile(sh) { open(Detail.Show(sh.id)) } }
                }
            }
        }
        if (sugarArtists.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                T("Sugar Artists", 17, true)
                T("فنانين بيرفعوا أغانيهم بنفسهم", 12, color = Soft)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(sugarArtists) { a -> ArtistTile(a) { open(Detail.Artist(a.id)) } }
                }
            }
        }
        item {
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T("غرف الاستماع", 17, true)
                    T("اسمعوا نفس الأغنية مع جروبك", 12, color = Soft)
                }
                Box(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Pink)
                        .clickable { onTab(3) }.padding(horizontal = 18.dp, vertical = 8.dp),
                ) { T("ادخل", 14, true, Deep) }
            }
        }
    }
}

// ---------------------------------------------------------------- search

private val categories = listOf(
    "بودكاست" to listOf(Color(0xFF7A4CFF), Color(0xFF3B1E7A)),
    "عربي" to listOf(Color(0xFFFF6FB5), Color(0xFF7A4CFF)),
    "جديد" to listOf(Color(0xFF7A4CFF), Color(0xFFFF6FB5)),
    "مشهور" to listOf(Color(0xFF3B1E7A), Color(0xFFFF6FB5)),
    "مزاج" to listOf(Color(0xFFFFA06B), Color(0xFFFF6FB5)),
    "نوع" to listOf(Color(0xFFFF6FB5), Color(0xFFFFD36B)),
    "لغة" to listOf(Color(0xFF4B3A8F), Color(0xFF8A6BFF)),
)

@Composable
fun SearchScreen(player: PlayerState) {
    val songs = Library.songs
    val open = LocalOpen.current
    var q by remember { mutableStateOf("") }
    var remote by remember { mutableStateOf<SearchResult?>(null) }
    // The server answers with songs, artists and albums; until it does, the songs already on the phone are searched.
    LaunchedEffect(q) {
        remote = null
        val query = q.trim()
        if (query.isEmpty()) return@LaunchedEffect
        delay(300)
        remote = try {
            withContext(Dispatchers.IO) { Api.search(Library.base, query) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        T("البحث", 26, true, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = q,
            onValueChange = { q = it },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 16.sp),
            cursorBrush = SolidColor(Pink),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Soft, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) T("ماذا تريد أن تسمع؟", 15, color = Soft)
                        inner()
                    }
                }
            },
        )
        Spacer(Modifier.height(16.dp))
        LibraryStatus()
        if (q.isBlank()) {
            T("تصفّح الكل", 17, true)
            Spacer(Modifier.height(10.dp))
            categories.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (name, cols) ->
                        Box(
                            Modifier.weight(1f).height(86.dp).clip(RoundedCornerShape(18.dp))
                                .background(Brush.linearGradient(cols))
                                .clickable(enabled = name == "بودكاست") { open(Detail.Podcasts) }.padding(12.dp),
                        ) { T(name, 17, true) }
                    }
                }
            }
        } else {
            val nq = Api.normAr(q)
            val local = songs.filter { Api.normAr(it.title + " " + it.artist + " " + it.album).contains(nq) }
            val r = remote
            val resSongs = r?.songs ?: local
            val resArtists = r?.artists ?: emptyList()
            val resAlbums = r?.albums ?: emptyList()
            val resShows = r?.shows ?: emptyList()
            if (resSongs.isEmpty() && resArtists.isEmpty() && resAlbums.isEmpty() && resShows.isEmpty()) {
                T("مفيش نتيجة لـ \"$q\"", 15, color = Soft)
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 220.dp),
                ) {
                    if (resArtists.isNotEmpty()) {
                        item { T("فنانين", 15, true) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(resArtists) { a -> ArtistTile(a) { open(Detail.Artist(a.id)) } }
                            }
                        }
                    }
                    if (resAlbums.isNotEmpty()) {
                        item { T("ألبومات", 15, true) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(resAlbums) { al -> AlbumTile(al) { open(Detail.Album(al.id)) } }
                            }
                        }
                    }
                    if (resShows.isNotEmpty()) {
                        item { T("بودكاست", 15, true) }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(resShows) { sh -> ShowTile(sh) { open(Detail.Show(sh.id)) } }
                            }
                        }
                    }
                    if (resSongs.isNotEmpty()) {
                        if (resArtists.isNotEmpty() || resAlbums.isNotEmpty() || resShows.isNotEmpty()) item { T("أغاني", 15, true) }
                        items(resSongs) { SongRow(it, player, resSongs) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- library

@Composable
fun LibraryScreen(prefs: Prefs, player: PlayerState) {
    val songs = Library.songs
    val open = LocalOpen.current
    val tabs = listOf("قوائم", "ألبومات", "فنانين", "تحميلات")
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        T("مكتبتك", 26, true, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { i, name ->
                val on = i == tab
                Box(
                    Modifier.clip(RoundedCornerShape(20.dp))
                        .background(if (on) Pink else Color.White.copy(alpha = 0.10f))
                        .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 7.dp),
                ) { T(name, 13, true, if (on) Deep else Color.White) }
            }
        }
        Spacer(Modifier.height(14.dp))
        when (tab) {
            0 -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 220.dp),
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(listOf(Pink, Violet))),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Favorite, null, tint = Color.White) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            T("الأغاني المفضلة", 15, true)
                            T("${player.liked.size} أغنية", 12, color = Soft)
                        }
                    }
                }
                items(songs.take(5)) { SongRow(it, player) }
            }
            1 -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 220.dp),
            ) {
                items(songs.map { it.album }.filter { it.isNotBlank() }.distinct()) { al ->
                    val s = songs.first { it.album == al }
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp))
                            .clickable { s.albumId?.let { open(Detail.Album(it)) } }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(s, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            T(al, 15, true)
                            T("${songs.count { it.album == al }} أغاني", 12, color = Soft)
                        }
                    }
                }
            }
            2 -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 220.dp),
            ) {
                items(songs.map { it.artist }.filter { it.isNotBlank() }.distinct()) { a ->
                    val s = songs.first { it.artist == a }
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp))
                            .clickable { s.artistId?.let { open(Detail.Artist(it)) } }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(s.c1, s.c2))),
                        )
                        Spacer(Modifier.width(12.dp))
                        T(a, 15, true)
                    }
                }
            }
            else -> Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (prefs.mode == 0) {
                        Image(painterResource(R.drawable.sh_sleep), null, Modifier.size(190.dp))
                    }
                    T("مفيش تحميلات لسه", 18, true)
                    T("نزّل أغانيك عشان تسمعها من غير نت", 13, color = Soft, align = TextAlign.Center)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- rooms

@Composable
fun RoomsScreen(prefs: Prefs, player: PlayerState) {
    val songs = Library.songs
    val votes = remember { mutableStateMapOf<String, Int>() }
    LaunchedEffect(songs) {
        if (votes.isEmpty()) songs.take(3).forEachIndexed { i, s -> votes[s.id] = listOf(7, 4, 2)[i] }
    }
    var invited by remember { mutableStateOf(false) }
    val names = listOf("سارة", "منى", "كريم", "ياسمين")
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 220.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Pink).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    T("مباشر", 12, true, Deep)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    T("غرفة استماع", 12, color = Soft)
                    T("اسم الجروب", 20, true)
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                if (prefs.mode == 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ChibiSeat(Seat.CROSS, true, prefs.reduce, 200.dp)
                        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.12f)))
                    }
                    Floaties(true, Modifier.align(Alignment.TopStart).size(110.dp, 250.dp))
                } else {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                names.forEachIndexed { i, n ->
                    val s = songs.getOrNull(i)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(46.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(s?.c1 ?: Pink, s?.c2 ?: Violet)))
                                .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                        )
                        T(n, 11, color = Soft)
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            T("صوّتوا على التالية", 17, true)
            Spacer(Modifier.height(8.dp))
        }
        items(votes.keys.sorted()) { id ->
            val s = songs.firstOrNull { it.id == id } ?: return@items
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(RoundedCornerShape(16.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(s, 44.dp, 10.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(s.title, 14, true, maxLines = 1)
                    T("${votes[id]} أصوات", 12, color = Soft)
                }
                Box(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(Pink)
                        .clickable { votes[id] = (votes[id] ?: 0) + 1 }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) { T("صوّت", 13, true, Deep) }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp))
                    .background(Pink).clickable { invited = true },
                contentAlignment = Alignment.Center,
            ) { T(if (invited) "تم نسخ رابط الدعوة (تجريبي)" else "ادعُ جروب", 16, true, Deep) }
        }
    }
}

// ---------------------------------------------------------------- player

@Composable
fun MiniPlayer(player: PlayerState, onOpen: () -> Unit) {
    val s = player.current ?: return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .panel(RoundedCornerShape(22.dp)).clickable(onClick = onOpen).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(s, 44.dp, 12.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            T(s.title, 14, true, maxLines = 1)
            T(s.artist, 11, color = Soft, maxLines = 1)
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Pink).clickable { player.toggle() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Deep)
        }
    }
}

@Composable
fun PlayerScreen(prefs: Prefs, player: PlayerState, onClose: () -> Unit, onRooms: () -> Unit) {
    var showLyrics by remember { mutableStateOf(false) }
    val open = LocalOpen.current
    val s = player.current ?: return
    if (s.kind == 1) {
        PodcastPlayerView(player, s, onClose)
        return
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Mid, Deep)))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.KeyboardArrowDown, onClick = onClose)
                Spacer(Modifier.weight(1f))
                T("قيد التشغيل", 14, color = Soft)
                Spacer(Modifier.weight(1f))
                IconBtn(
                    if (player.liked.contains(s.id)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    tint = if (player.liked.contains(s.id)) Pink else Color.White,
                ) { player.toggleLike(s.id) }
            }
            if (showLyrics && s.hasLyrics) {
                LyricsPanel(s, player, Modifier.fillMaxWidth().height(490.dp).padding(top = 8.dp))
            } else Box(Modifier.fillMaxWidth().height(490.dp), contentAlignment = Alignment.BottomCenter) {
                Box(
                    Modifier.size(260.dp).clip(RoundedCornerShape(28.dp))
                        .background(Brush.linearGradient(listOf(s.c1, s.c2))),
                    contentAlignment = Alignment.Center,
                ) {
                    if (s.coverUrl.isNullOrBlank()) {
                        Box(Modifier.size(110.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)))
                    } else {
                        CoverImage(s.coverUrl, Modifier.fillMaxSize())
                    }
                }
                if (prefs.mode == 0) {
                    ChibiSeat(
                        if (player.playing) Seat.LEDGE else Seat.HUG,
                        player.playing, prefs.reduce, 190.dp,
                        Modifier.align(Alignment.BottomCenter).offset(y = (-260).dp),
                    )
                    Floaties(player.playing, Modifier.align(Alignment.TopStart).size(100.dp, 220.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            T(s.title, 22, true, align = TextAlign.Center, maxLines = 1)
            T(
                s.artist, 14, color = Soft, align = TextAlign.Center, maxLines = 1,
                modifier = Modifier.clickable(enabled = s.artistId != null) {
                    s.artistId?.let { onClose(); open(Detail.Artist(it)) }
                }.padding(horizontal = 8.dp, vertical = 2.dp),
            )
            if (s.album.isNotBlank()) {
                T(
                    s.album, 12, color = Soft.copy(alpha = 0.7f), align = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.clickable(enabled = s.albumId != null) {
                        s.albumId?.let { onClose(); open(Detail.Album(it)) }
                    }.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (s.hasLyrics) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (showLyrics) Pink else Color.White.copy(alpha = 0.12f))
                        .clickable { showLyrics = !showLyrics }.padding(horizontal = 18.dp, vertical = 5.dp),
                ) { T(if (showLyrics) "الغلاف" else "كلمات", 13, true, if (showLyrics) Deep else Color.White) }
            }
            Spacer(Modifier.height(10.dp))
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
            Spacer(Modifier.height(8.dp))
            Ltr {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBtn(Icons.Rounded.Shuffle, tint = Soft) {}
                    IconBtn(Icons.Rounded.SkipPrevious, 54.dp) { player.prev() }
                    Box(
                        Modifier.size(68.dp).clip(CircleShape).background(Pink).clickable { player.toggle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            null, tint = Deep, modifier = Modifier.size(38.dp),
                        )
                    }
                    IconBtn(Icons.Rounded.SkipNext, 54.dp) { player.next() }
                    IconBtn(Icons.Rounded.Repeat, tint = Soft) {}
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(48.dp)
                    .border(1.5.dp, Pink, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp)).clickable(onClick = onRooms),
                contentAlignment = Alignment.Center,
            ) { T("ابدأ غرفة استماع", 15, true, Pink) }
            Spacer(Modifier.height(14.dp))
            SleepRow(player)
            Spacer(Modifier.height(12.dp))
            ReportBox(prefs, s)
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(prefs: Prefs, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(prefs.serverUrl) }
    var botAddress by remember { mutableStateOf(prefs.botUrl) }
    val ctx = LocalContext.current
    var nameText by remember { mutableStateOf(prefs.accountName) }
    var accMsg by remember { mutableStateOf<String?>(null) }
    var accBusy by remember { mutableStateOf(false) }
    val avatar by produceState<ImageBitmap?>(null, prefs.avatarVersion, prefs.token) {
        value = try { Account.loadAvatar(prefs) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
    fun accRun(block: suspend () -> Unit) {
        if (accBusy) return
        accBusy = true
        accMsg = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                accMsg = Account.explain(e)
            } finally {
                accBusy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) accRun {
            Account.uploadAvatar(ctx, prefs, uri)
            accMsg = "اتغيّرت صورتك"
        }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Mid, Deep)))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.KeyboardArrowDown, onClick = onClose)
                Spacer(Modifier.width(6.dp))
                T("الإعدادات", 22, true)
            }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                T("الحساب", 17, true)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Violet))),
                        contentAlignment = Alignment.Center,
                    ) {
                        val img = avatar
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else T(prefs.accountName.take(1), 26, true)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        T(prefs.accountName.ifBlank { "حساب كندا" }, 16, true, maxLines = 1)
                        if (prefs.accountHash.isNotBlank()) T(prefs.accountHash, 12, color = Soft, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(12.dp))
                T("الاسم", 13, color = Soft)
                Spacer(Modifier.height(6.dp))
                BasicTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 15.sp),
                    cursorBrush = SolidColor(Pink),
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(12.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(if (accBusy) Color.White.copy(alpha = 0.15f) else Pink)
                            .clickable(enabled = !accBusy) {
                                accRun {
                                    Account.changeName(prefs, nameText)
                                    nameText = prefs.accountName
                                    accMsg = "اتغيّر اسمك"
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) { T("حفظ الاسم", 13, true, Deep) }
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.12f))
                            .clickable(enabled = !accBusy) { picker.launch("image/*") }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) { T("تغيير الصورة", 13, true) }
                }
                val m = accMsg
                if (m != null) {
                    Spacer(Modifier.height(8.dp))
                    T(m, 12, color = Soft)
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.12f))
                        .clickable { prefs.signOut(); onClose() }
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                ) { T("تسجيل الخروج", 13, true) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                T("ظهور شوقر", 17, true)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("كاملة", "وش بس", "بدون").forEachIndexed { i, n ->
                        val on = prefs.mode == i
                        Box(
                            Modifier.clip(RoundedCornerShape(20.dp))
                                .background(if (on) Pink else Color.White.copy(alpha = 0.10f))
                                .clickable { prefs.updateMode(i) }.padding(horizontal = 18.dp, vertical = 8.dp),
                        ) { T(n, 14, true, if (on) Deep else Color.White) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T("تقليل الحركة", 16, true)
                    T("بيوقف الرمش والتمايل والجزيئات", 12, color = Soft)
                }
                Box(
                    Modifier.width(52.dp).height(30.dp).clip(RoundedCornerShape(15.dp))
                        .background(if (prefs.reduce) Pink else Color.White.copy(alpha = 0.2f))
                        .clickable { prefs.updateReduce(!prefs.reduce) }.padding(3.dp),
                    contentAlignment = if (prefs.reduce) Alignment.CenterEnd else Alignment.CenterStart,
                ) { Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White)) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                T("عنوان السيرفر", 17, true)
                T("لو السيرفر على نفس الجوال سيبه localhost. لو على جوال تاني اكتب عنوانه، مثلاً http://192.168.1.5:8080", 12, color = Soft)
                Spacer(Modifier.height(10.dp))
                Ltr {
                    BasicTextField(
                        value = address,
                        onValueChange = { address = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 15.sp),
                        cursorBrush = SolidColor(Pink),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(12.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                T("عنوان الحسابات (بوت كندا)", 14, true)
                Spacer(Modifier.height(6.dp))
                Ltr {
                    BasicTextField(
                        value = botAddress,
                        onValueChange = { botAddress = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 15.sp),
                        cursorBrush = SolidColor(Pink),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(12.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(Pink)
                            .clickable {
                                prefs.updateBot(botAddress)
                                botAddress = prefs.botUrl
                                prefs.updateServer(address)
                                address = prefs.serverUrl
                                scope.launch { Library.load(prefs.serverUrl) }
                            }
                            .padding(horizontal = 18.dp, vertical = 7.dp),
                    ) { T("حفظ وتحديث", 13, true, Deep) }
                    Spacer(Modifier.width(12.dp))
                    val st = Library.state
                    T(
                        when (st) {
                            is LibState.Loading -> "بيتصل…"
                            is LibState.Ok -> "متصل: ${Library.songs.size} أغنية"
                            is LibState.Error -> st.message
                        },
                        12, color = Soft, modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            DiagCard(prefs)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                T("عن النسخة", 16, true)
                T("النسخة التجريبية ${BuildConfig.VERSION_NAME}. الأغاني بتتحمّل من السيرفر والتشغيل حقيقي، وبيكمّل في الخلفية.", 12, color = Soft)
            }
        }
    }
}

@Composable
fun NavBar(tab: Int, onTab: (Int) -> Unit) {
    val items = listOf(
        Triple("الرئيسية", Icons.Rounded.Home, 0),
        Triple("البحث", Icons.Rounded.Search, 1),
        Triple("مكتبتك", Icons.Rounded.LibraryMusic, 2),
        Triple("الغرف", Icons.Rounded.Groups, 3),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .panel(RoundedCornerShape(28.dp)).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEach { (label, icon, i) ->
            val on = tab == i
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable { onTab(i) }.padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, null, tint = if (on) Pink else Soft, modifier = Modifier.size(24.dp))
                T(label, 11, on, if (on) Pink else Soft)
            }
        }
    }
}
