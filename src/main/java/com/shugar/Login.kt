package com.shugar

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** The person closed the Google sheet without choosing an account. Not an error worth showing. */
class GoogleCancelled : Exception()

object GoogleAuth {
    /**
     * Opens the Google account sheet and returns an ID token whose audience is the WEB client id
     * (that is what the bot checks). [ctx] must be an Activity.
     */
    suspend fun idToken(ctx: Context): String {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = try {
            CredentialManager.create(ctx).getCredential(ctx, request)
        } catch (e: GetCredentialCancellationException) {
            throw GoogleCancelled()
        }
        val cred = result.credential
        if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(cred.data).idToken
        }
        throw IllegalStateException("not a Google credential")
    }
}

/** Sign-in against the Kanade bot: the accounts of Sugar Music are the bot's accounts. */
object Account {
    private fun device(): String = android.os.Build.MODEL ?: ""

    suspend fun login(prefs: Prefs, identifier: String, password: String) {
        val r = withContext(Dispatchers.IO) {
            Api.postJson(
                prefs.botUrl + "/auth/login",
                JSONObject().put("identifier", identifier.trim()).put("password", password)
                    .put("device", device()).put("app", "sugar"),
            )
        }
        save(prefs, r)
    }

    suspend fun google(prefs: Prefs, idToken: String) {
        val r = withContext(Dispatchers.IO) {
            Api.postJson(
                prefs.botUrl + "/auth/google",
                JSONObject().put("id_token", idToken).put("device", device()).put("app", "sugar"),
            )
        }
        save(prefs, r)
    }

    /** Same rules as the bot's .اسمي command (the bot answers with its own message when the name is refused). */
    suspend fun changeName(prefs: Prefs, name: String) {
        val t = prefs.token ?: throw AuthException(401, "سجّل دخولك تاني")
        val r = withContext(Dispatchers.IO) {
            Api.postJson(prefs.botUrl + "/me/name", JSONObject().put("name", name.trim()), t)
        }
        prefs.signIn(t, r.optString("name", name.trim()), prefs.accountHash)
    }

    /** Sends the chosen picture to the bot (same endpoint as the picture in Candy and `.بروفايل`). */
    suspend fun uploadAvatar(ctx: Context, prefs: Prefs, uri: Uri) {
        val t = prefs.token ?: throw AuthException(401, "سجّل دخولك تاني")
        withContext(Dispatchers.IO) {
            val bytes = prepareImage(ctx, uri)
            Api.postJson(prefs.botUrl + "/me/avatar", JSONObject().put("image", Base64.encodeToString(bytes, Base64.NO_WRAP)), t)
        }
        prefs.bumpAvatar()
    }

    /** The account's current picture (custom, or the WhatsApp one). */
    suspend fun loadAvatar(prefs: Prefs): ImageBitmap? {
        val t = prefs.token ?: return null
        return withContext(Dispatchers.IO) {
            val bytes = Api.getBytes(prefs.botUrl + "/avatar", 6_000_000, t)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }

    // The bot accepts up to 8 MB. A bigger photo is shrunk here, keeping its orientation.
    private fun prepareImage(ctx: Context, uri: Uri): ByteArray {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("مقدرتش أقرا الصورة")
        if (raw.size <= 7_500_000) return raw
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalStateException("الصورة مش سليمة")
        val orientation = try {
            ExifInterface(ByteArrayInputStream(raw)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (e: Exception) { ExifInterface.ORIENTATION_NORMAL }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val out: Bitmap = if (degrees != 0f) {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
        } else bmp
        val buf = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 88, buf)
        return buf.toByteArray()
    }

    private fun save(prefs: Prefs, r: JSONObject) {
        val p = r.optJSONObject("profile")
        prefs.signIn(r.getString("token"), p?.optString("name") ?: "", p?.optString("hash") ?: "")
    }

    /** On start: if the bot says the session ended (revoked or expired), go back to the login screen. */
    suspend fun verify(prefs: Prefs) {
        val t = prefs.token ?: return
        try {
            withContext(Dispatchers.IO) { Api.getJson(prefs.botUrl + "/auth/me", t) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthException) {
            if (e.status == 401) prefs.signOut()
        } catch (e: Exception) {
            // no connection right now: stay signed in
        }
    }

    fun explain(e: Exception): String = when (e) {
        is AuthException -> e.message ?: "حصل خطأ"
        is ConnectException, is UnknownHostException -> "مفيش اتصال بالبوت. تأكد من النت أو من عنوان البوت."
        is SocketTimeoutException -> "البوت مردّش في الوقت المناسب. جرّب تاني."
        is GetCredentialException -> "جوجل مش متاح دلوقتي. تأكد إن فيه حساب جوجل على الجوال وإن التطبيق متسجّل عند جوجل."
        else -> e.message ?: "حصل خطأ"
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
private fun LoginField(value: String, onChange: (String) -> Unit, type: KeyboardType, password: Boolean = false) {
    Ltr {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontFamily = Cairo, fontSize = 16.sp),
            cursorBrush = SolidColor(Pink),
            keyboardOptions = KeyboardOptions(keyboardType = type),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).padding(13.dp),
        )
    }
}

@Composable
fun LoginScreen(prefs: Prefs) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var id by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showBot by remember { mutableStateOf(false) }
    var botAddr by remember { mutableStateOf(prefs.botUrl) }

    fun attempt(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GoogleCancelled) {
                // closed the Google sheet: nothing to show
            } catch (e: Exception) {
                error = Account.explain(e)
            } finally {
                busy = false
            }
        }
    }

    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T("Sugar Music", 34, true, Pink)
            T("ادخل بحساب كندا", 15, color = Soft)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(18.dp)) {
                T("الهاش أو الإيميل", 13, color = Soft)
                Spacer(Modifier.height(6.dp))
                LoginField(id, { id = it }, KeyboardType.Ascii)
                Spacer(Modifier.height(12.dp))
                T("الباسوورد", 13, color = Soft)
                Spacer(Modifier.height(6.dp))
                LoginField(pw, { pw = it }, KeyboardType.Password, password = true)
                val err = error
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    T(err, 13, true, Pink)
                }
                Spacer(Modifier.height(16.dp))
                val canLogin = !busy && id.isNotBlank() && pw.isNotBlank()
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(if (canLogin) Pink else Color.White.copy(alpha = 0.15f))
                        .clickable(enabled = canLogin) { attempt { Account.login(prefs, id, pw) } }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { T(if (busy) "ثواني…" else "دخول", 16, true, if (canLogin) Deep else Soft) }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(enabled = !busy) {
                            attempt {
                                val activity = ctx.findActivity() ?: throw IllegalStateException("تعذّر فتح جوجل")
                                Account.google(prefs, GoogleAuth.idToken(activity))
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { T("الدخول بجوجل", 15, true) }
            }
            Spacer(Modifier.height(16.dp))
            T(
                "الحساب هو حساب كندا نفسه. لو ما عندكش حساب، سجّل في كندا على واتساب وارجع هنا. " +
                    "الدخول بجوجل بيشتغل لو إيميل الطوارئ في حسابك هو إيميل جوجل.",
                12, color = Soft, align = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            T(
                if (showBot) "إخفاء عنوان البوت" else "تغيير عنوان البوت",
                12, true, Pink, Modifier.clickable { showBot = !showBot }.padding(6.dp),
            )
            if (showBot) {
                LoginField(botAddr, { botAddr = it }, KeyboardType.Uri)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f))
                        .clickable { prefs.updateBot(botAddr); botAddr = prefs.botUrl }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) { T("حفظ", 13, true) }
            }
        }
    }
}
