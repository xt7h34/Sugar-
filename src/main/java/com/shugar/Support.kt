package com.shugar

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp),
    ) { T(text, 13, true) }
}

/** "Report this song": pick a reason, it goes to the server with the listener's account. */
@Composable
fun ReportBox(prefs: Prefs, song: Song) {
    val scope = rememberCoroutineScope()
    var open by remember(song.id) { mutableStateOf(false) }
    var busy by remember(song.id) { mutableStateOf(false) }
    var msg by remember(song.id) { mutableStateOf<String?>(null) }
    Chip(if (open) "إلغاء" else "إبلاغ عن الأغنية") { open = !open; msg = null }
    if (open) {
        listOf("copyright" to "حقوق ملكية", "inappropriate" to "محتوى غير لائق",
            "wrong_info" to "بيانات غلط", "other" to "سبب تاني").forEach { (code, label) ->
            Spacer(Modifier.height(6.dp))
            Chip(label) {
                if (!busy) {
                    busy = true
                    scope.launch {
                        msg = try {
                            withContext(Dispatchers.IO) {
                                Api.postJson(Library.base + "/api/reports",
                                    JSONObject().put("songId", song.id).put("reason", code), prefs.token)
                            }
                            open = false
                            "وصل البلاغ، شكراً"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Diag.log("البلاغ: ${e.message}")
                            "البلاغ ما اتبعتش: " + if (e is AuthException) e.message else Api.explain(e)
                        }
                        busy = false
                    }
                }
            }
        }
    }
    msg?.let { Spacer(Modifier.height(6.dp)); T(it, 12, color = Soft) }
}

@Composable
fun DiagCard(prefs: Prefs) {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val state = when (val st = Library.state) {
        is LibState.Loading -> "بيتصل"
        is LibState.Ok -> if (Library.offline) "مش متاح (نسخة محفوظة)" else "متصل"
        is LibState.Error -> st.message
    }
    val info = "النسخة: ${BuildConfig.VERSION_NAME}\n" +
        "الجهاز: ${Build.MODEL} / Android ${Build.VERSION.RELEASE}\n" +
        "السيرفر: ${prefs.serverUrl}\nالحالة: $state\nالبوت: ${prefs.botUrl}"
    val errors = Diag.errors().ifBlank { "مفيش" }
    val crash = Diag.lastCrash()
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        T("التشخيص", 17, true)
        T(info, 12, color = Soft)
        Spacer(Modifier.height(8.dp))
        T("آخر الأخطاء", 13, true)
        T(errors.lines().takeLast(5).joinToString("\n"), 11, color = Soft)
        if (crash.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            T("آخر توقف", 13, true)
            Ltr { T(crash, 10, color = Soft, maxLines = 6) }
        }
        Spacer(Modifier.height(10.dp))
        Chip(if (copied) "اتنسخ" else "نسخ الكل") {
            val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Sugar Music", "$info\n\n$errors\n\n$crash"))
            copied = true
        }
    }
}
