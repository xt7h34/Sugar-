package com.shugar

import android.Manifest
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
        enableEdgeToEdge()
        // Android 13+: the playback notification needs this permission to be visible.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = Prefs(this)
        setContent { ShugarApp(prefs) }
    }
}

@Composable
fun ShugarApp(prefs: Prefs) {
    val ctx = LocalContext.current.applicationContext
    val player = remember {
        CoverCache.dir = java.io.File(ctx.cacheDir, "covers").apply { mkdirs() }
        PlayerState(ctx)
    }
    PlayerTicker(player)
    DisposableEffect(Unit) { onDispose { player.release() } }
    LaunchedEffect(prefs.serverUrl) { Library.load(prefs.serverUrl) }
    LaunchedEffect(prefs.token) { if (prefs.token != null) Account.verify(prefs) }
    var started by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var showPlayer by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    BackHandler(enabled = showPlayer || showSettings) {
        if (showSettings) showSettings = false else showPlayer = false
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalContentColor provides Color.White,
    ) {
        Box(Modifier.fillMaxSize()) {
            Background()
            if (!started) {
                SplashScreen(prefs) { started = true }
            } else if (prefs.token == null) {
                LoginScreen(prefs)
            } else {
                Box(Modifier.fillMaxSize()) {
                    when (tab) {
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
                        NavBar(tab) { tab = it }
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
