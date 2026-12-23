package com.shugar

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object Links {
    var song by mutableStateOf<String?>(null)
}

/** Shows a card when GitHub has a newer build. Tapping it downloads the APK in the browser. */
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    var apk by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (BuildConfig.REPO.isNotEmpty()) apk = withContext(Dispatchers.IO) {
            try {
                val j = JSONObject(Api.get("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest"))
                val build = j.getString("tag_name").removePrefix("build-").toInt()
                if (build > BuildConfig.BUILD) j.getJSONArray("assets").getJSONObject(0).getString("browser_download_url") else null
            } catch (e: Exception) { null }
        }
    }
    apk?.let { url ->
        Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).glass(RoundedCornerShape(18.dp)).clickable {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
        }.padding(14.dp)) {
            T("فيه نسخة أحدث ⬇️", 15, true, Pink)
            T("دوس هنا، وبعد التحميل افتح الملف وثبّته فوق النسخة دي.", 12, color = Soft)
        }
    }
}
