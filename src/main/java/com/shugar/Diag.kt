package com.shugar

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A short error log and the last crash, kept on the phone. Never put tokens or passwords in it. */
object Diag {
    private var dir: File? = null
    private var installed = false

    @Synchronized
    fun install(ctx: Context) {
        dir = ctx.filesDir
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val trace = clean(e.stackTraceToString()).take(4000)
                val o = JSONObject().put("at", now()).put("version", BuildConfig.VERSION_NAME)
                    .put("device", "${Build.MANUFACTURER} ${Build.MODEL}").put("android", Build.VERSION.RELEASE)
                    .put("trace", trace)
                File(dir, "crash.json").writeText(o.toString())
                File(dir, "lastcrash.txt").writeText(o.getString("at") + "\n" + trace)
            } catch (x: Throwable) { }
            previous?.uncaughtException(thread, e)
        }
    }

    private fun now() = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date())
    private fun clean(s: String) = s.replace(Regex("Bearer\\s+\\S+"), "Bearer ***")

    @Synchronized
    fun log(msg: String) {
        try {
            val f = File(dir ?: return, "errors.txt")
            val old = if (f.exists()) f.readLines() else emptyList()
            f.writeText((old + "${now()} ${clean(msg).replace('\n', ' ').take(200)}").takeLast(20).joinToString("\n"))
        } catch (e: Exception) { }
    }

    fun errors(): String = read("errors.txt")
    fun lastCrash(): String = read("lastcrash.txt")
    private fun read(name: String) = try { File(dir, name).readText() } catch (e: Exception) { "" }

    /** Sends a saved crash to the server; it stays on the phone until the server accepts it. */
    fun sendPending(base: String) {
        val f = File(dir ?: return, "crash.json")
        if (!f.exists()) return
        try {
            Api.postJson("$base/api/crash", JSONObject(f.readText()))
            f.delete()
        } catch (e: Exception) { }
    }
}
