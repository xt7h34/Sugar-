package com.shugar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 0 = still (no pass), 1 = breathes and blinks (Plus), 2 = also moves her hands (Pro, Elite). */
object ShugarLevel {
    var value by mutableIntStateOf(0)
        private set

    suspend fun refresh(prefs: Prefs) {
        val token = prefs.token
        if (token == null) { value = 0; return }
        val level = withContext(Dispatchers.IO) {
            try {
                val pass = Api.getJson(prefs.botUrl + "/auth/me", token).optJSONObject("profile")?.optJSONObject("pass")
                when (pass?.optString("tier")) { null, "", "null" -> 0; "plus" -> 1; else -> 2 }
            } catch (e: Exception) { null }
        }
        if (level != null) value = level
    }
}

/** The character. [pose] is what she is doing now; higher levels add life to it. */
@Composable
fun ShugarPose(pose: Int, size: Dp, modifier: Modifier = Modifier, reduce: Boolean = false) {
    val level = if (reduce) 0 else ShugarLevel.value
    var frame by remember(pose) { mutableIntStateOf(pose) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(pose, level, taps) {
        if (level == 2 && taps > 0) {
            frame = listOf(R.drawable.shugar_wave, R.drawable.shugar_point, R.drawable.shugar_peace)[taps % 3]
            delay(1800)
        }
        frame = pose
        while (level > 0 && pose == R.drawable.shugar_idle) {
            delay(3500)
            frame = R.drawable.shugar_blink
            delay(220)
            frame = pose
        }
    }
    val breath = if (level > 0) {
        val t = rememberInfiniteTransition(label = "breath")
        t.animateFloat(1f, 1.025f, infiniteRepeatable(tween(1900), RepeatMode.Reverse), label = "scale").value
    } else 1f
    Crossfade(frame, modifier.size(size).clickable { taps++ }, animationSpec = tween(160), label = "pose") {
        Image(painterResource(it), "شوقر", contentScale = ContentScale.Fit, alignment = Alignment.BottomCenter,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleY = breath; transformOrigin = TransformOrigin(0.5f, 1f) })
    }
}

@Composable
fun ShugarHello(prefs: Prefs, player: PlayerState) {
    LaunchedEffect(prefs.token) { ShugarLevel.refresh(prefs) }
    var greeted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(2500); greeted = true }
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).glass(RoundedCornerShape(22.dp)).padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).padding(vertical = 18.dp)) {
            T("أهلاً بيك 🍭", 18, true, Pink)
            T("هنسمع إيه النهارده؟", 13, color = Soft)
        }
        ShugarPose(
            when {
                !greeted -> R.drawable.shugar_wave
                player.sleepAt != 0L || player.sleepEnd != null -> R.drawable.shugar_sleep
                player.playing -> R.drawable.shugar_music
                else -> R.drawable.shugar_idle
            },
            150.dp, reduce = prefs.reduce,
        )
    }
}
