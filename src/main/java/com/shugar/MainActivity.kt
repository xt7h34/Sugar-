package com.shugar

import android.Manifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diag.install(applicationContext)
        enableEdgeToEdge()
        // Android 13+: the playback notification needs this permission to be visible.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = Prefs(this)
        takeLink(intent)
        setContent { ShugarApp(prefs) }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    private fun takeLink(i: android.content.Intent?) {
        val u = i?.data ?: return
        if (u.scheme == "sugarmusic" && u.host == "song") Links.song = u.lastPathSegment
    }
}

@Composable
fun ShugarApp(prefs: Prefs) {
    val ctx = LocalContext.current.applicationContext
    val player = remember {
        Offline.init(ctx)
        CoverCache.dir = java.io.File(ctx.cacheDir, "covers").apply { mkdirs() }
        PlayerState(ctx)
    }
    PlayerTicker(player)
    // a shared link: play the song once the catalog is here
    LaunchedEffect(Links.song, Library.songs) {
        val s = Library.songs.firstOrNull { it.id == Links.song }
        if (s != null) {
            kotlinx.coroutines.delay(800) // the player may still be connecting
            player.play(s, listOf(s))
            Links.song = null
        }
    }
    LaunchedEffect(Library.songs) { if (Library.state is LibState.Ok && !Library.offline) Offline.prune(Library.songs) }
    LaunchedEffect(prefs.token, prefs.serverUrl, Library.state is LibState.Ok) { Shelf.start(ctx, prefs, player) }
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(prefs.serverUrl, prefs.token) {
        Api.token = prefs.token
        Library.cacheFile = java.io.File(ctx.filesDir, "catalog.json")
        Library.load(prefs.serverUrl)
        withContext(Dispatchers.IO) { Diag.sendPending(Library.base) }
    }
    LaunchedEffect(prefs.token) { if (prefs.token != null) Account.verify(prefs) }
    var started by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var showPlayer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val stack = remember { mutableStateListOf<Detail>() }

    BackHandler(enabled = showPlayer || showSettings || stack.isNotEmpty()) {
        if (showSettings) showSettings = false
        else if (showPlayer) showPlayer = false
        else stack.removeAt(stack.lastIndex)
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalContentColor provides Color.White,
        LocalOpen provides { d -> stack.add(d) },
    ) {
        Box(Modifier.fillMaxSize()) {
            Background()
            if (!started) {
                SplashScreen(prefs) { started = true }
            } else if (prefs.token == null) {
                LoginScreen(prefs)
            } else {
                Box(Modifier.fillMaxSize()) {
                    val top = stack.lastOrNull()
                    if (top is Detail.Artist) {
                        ArtistScreen(top.id, player) { stack.removeAt(stack.lastIndex) }
                    } else if (top is Detail.Album) {
                        AlbumScreen(top.id, player) { stack.removeAt(stack.lastIndex) }
                    } else if (top is Detail.Show) {
                        ShowScreen(top.id, player) { stack.removeAt(stack.lastIndex) }
                    } else if (top is Detail.Podcasts) {
                        PodcastsScreen { stack.removeAt(stack.lastIndex) }
                    } else when (tab) {
                        0 -> HomeScreen(prefs, player, { tab = it }, { showSettings = true })
                        1 -> SearchScreen(player)
                        2 -> LibraryScreen(prefs, player)
                        else -> RoomsScreen(prefs, player)
                    }
                    Column(
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiniPlayer(player) { showPlayer = true }
                        NavBar(tab) { tab = it; stack.clear() }
                    }
                }
                if (showPlayer && player.current != null) {
                    PlayerScreen(prefs, player, { showPlayer = false }) {
                        showPlayer = false
                        tab = 3
                    }
                }
                if (showSettings) SettingsScreen(prefs) { showSettings = false }
            }
        }
    }
}
