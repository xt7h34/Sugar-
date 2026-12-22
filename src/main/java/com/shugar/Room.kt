package com.shugar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject

data class Choice(val n: Int, val title: String, val artist: String, val votes: Int)

/** The listening room this phone is in. It keeps following the room while you browse other tabs. */
object Room {
    var code by mutableStateOf<String?>(null)
        private set
    var song by mutableStateOf<Song?>(null)
        private set
    var options by mutableStateOf<List<Choice>>(emptyList())
        private set
    var message by mutableStateOf<String?>(null)
        private set
    private var job: Job? = null
    private var playing: String? = null // the song the room itself started
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun leave(why: String? = null) {
        job?.cancel()
        job = null
        code = null
        song = null
        playing = null
        options = emptyList()
        message = why
    }

    /** [join] = null creates a new room. */
    fun enter(prefs: Prefs, player: PlayerState, join: String?) {
        leave()
        job = scope.launch {
            try {
                var j = withContext(Dispatchers.IO) {
                    if (join == null) Api.postJson(Library.base + "/api/rooms", JSONObject(), prefs.token)
                    else Api.getJson(Library.base + "/api/rooms/$join", prefs.token)
                }
                while (isActive) {
                    apply(j, player)
                    // ask rarely (the free tunnel counts requests), but right after the song ends
                    val left = (song?.seconds ?: 180) * 1000L - j.optLong("position")
                    delay((left + 500).coerceIn(3000L, 10000L))
                    val c = code ?: break
                    try {
                        j = withContext(Dispatchers.IO) { Api.getJson(Library.base + "/api/rooms/$c", prefs.token) }
                    } catch (e: AuthException) {
                        throw e
                    } catch (e: java.io.IOException) {
                        // a short network hiccup: try again
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log("الغرفة: ${e.message}")
                leave(if (e is AuthException) e.message else Api.explain(e))
            }
        }
    }

    private fun apply(j: JSONObject, player: PlayerState) {
        val s = Api.songsFrom(Library.base, org.json.JSONArray().put(j.getJSONObject("song"))).firstOrNull() ?: return
        // the listener picked something else: that means leaving the room
        val cur = player.current?.id
        if (playing != null && cur != null && cur != playing && cur != s.id) return leave("خرجت من الغرفة لأنك شغّلت حاجة تانية")
        code = j.getString("code")
        song = s
        val a = j.getJSONArray("options")
        options = (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Choice(o.getInt("n"), o.getString("title"), o.getString("artist"), o.getInt("votes"))
        }
        val position = j.getLong("position")
        if (playing != s.id) {
            playing = s.id
            player.play(s, listOf(s))
            player.seekMs(position)
        } else if (player.playing && kotlin.math.abs((player.progress * player.durationMs).toLong() - position) > 4000 &&
            position < player.durationMs) {
            player.seekMs(position)
        }
    }

    fun vote(prefs: Prefs, n: Int) {
        val c = code ?: return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Api.postJson(Library.base + "/api/rooms/$c/vote", JSONObject().put("n", n), prefs.token) }
                message = "صوتك وصل"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "التصويت ما وصلش"
            }
        }
    }
}

@Composable
private fun RoomButton(text: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Pink).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp)) {
        T(text, 14, true, Deep)
    }
}

@Composable
fun RoomsScreen(prefs: Prefs, player: PlayerState) {
    var typed by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 220.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T("غرف الاستماع", 26, true)
        val code = Room.code
        if (code == null) {
            T("اعمل غرفة، أو اكتب كود غرفة من القروب (.غرفة_استماع).", 13, color = Soft)
            RoomButton("غرفة جديدة") { Room.enter(prefs, player, null) }
            Ltr {
                BasicTextField(typed, { typed = it.filter(Char::isDigit).take(4) }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 22.sp), cursorBrush = SolidColor(Pink),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(12.dp))
            }
            RoomButton("دخول بالكود") { if (typed.length == 4) Room.enter(prefs, player, typed) }
        } else {
            T("كود الغرفة: $code", 20, true, Pink)
            Room.song?.let { T("▶ ${it.title} - ${it.artist}", 15, true) }
            T("صوّت للأغنية الجاية:", 13, color = Soft)
            Room.options.forEach { o ->
                T("${o.n}. ${o.title} - ${o.artist}  (${o.votes})", 14, modifier = Modifier.fillMaxWidth()
                    .glass(RoundedCornerShape(16.dp)).clickable { Room.vote(prefs, o.n) }.padding(14.dp))
            }
            RoomButton("خروج من الغرفة") { Room.leave(); if (player.playing) player.toggle() }
        }
        Room.message?.let { T(it, 12, color = Soft) }
    }
}
