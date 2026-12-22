package com.shugar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun InviteBox() {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(10.dp))
    Ltr {
        BasicTextField(code, { code = it.uppercase().filter(Char::isLetterOrDigit).take(8) }, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 20.sp), cursorBrush = SolidColor(Pink),
            modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(12.dp))
    }
    Spacer(Modifier.height(8.dp))
    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Pink).clickable {
        if (code.length == 8) scope.launch {
            try {
                withContext(Dispatchers.IO) { Api.postJson(Library.base + "/api/invite", JSONObject().put("code", code)) }
                Library.reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                msg = e.message
            }
        }
    }.padding(horizontal = 18.dp, vertical = 8.dp)) { T("تفعيل الكود", 14, true, Deep) }
    msg?.let { T(it, 12, color = Soft) }
}
