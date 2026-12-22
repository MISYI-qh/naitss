package com.misyi.naitss

import android.accessibilityservice.AccessibilityService
import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val ERR = "!ERR:"
private const val SETTLE_MS = 700L

/** Menjalankan satu tugas agen di thread terpisah. */
object AgentRunner {
    @Volatile
    var running = false
        private set

    /** Mengembalikan pesan galat, atau null jika tugas dimulai. */
    fun start(ctx: Context, task: String): String? {
        val svc = NaitssAccessibilityService.instance
            ?: return "Aktifkan layanan aksesibilitas Naitss dulu."
        if (task.isBlank()) return "Tulis atau ucapkan perintahnya dulu."
        val config = Prefs.runConfigJson(ctx) ?: return "Isi API key dan model di pengaturan dulu."
        synchronized(this) {
            if (running) return "Naitss masih bekerja. Tekan tombol muka untuk menghentikan."
            running = true
        }
        Thread({
            val result = try {
                NativeCore.nativeRun(config, task.trim(), AndroidBridge(svc))
            } catch (t: Throwable) {
                JSONObject().put("outcome", "error").put("message", t.message ?: "kesalahan tak dikenal").toString()
            }
            running = false
            svc.overlay.onFinished(result)
        }, "naitss-agent").start()
        return null
    }

    fun stop() {
        try {
            NativeCore.nativeCancel()
        } catch (e: Throwable) {
        }
        NaitssAccessibilityService.instance?.overlay?.cancelPending()
    }
}

class AndroidBridge(private val svc: NaitssAccessibilityService) : NativeBridge {

    override fun observe(): String {
        repeat(6) {
            svc.snapshot()?.let { return it }
            Thread.sleep(300)
        }
        return ERR + "Tidak bisa membaca layar (layar sedang berpindah atau aplikasi memblokir pembacaan)."
    }

    override fun perform(action: String): String {
        return try {
            val a = JSONObject(action)
            val name = a.getString("action")
            val ok = when (name) {
                "tap" -> svc.tapNode(a.getInt("node"))
                "tap_xy" -> svc.tap(a.getInt("x"), a.getInt("y"))
                "type" -> svc.typeText(
                    if (a.has("node") && !a.isNull("node")) a.getInt("node") else null,
                    a.getString("text"),
                )
                "swipe" -> svc.swipe(
                    a.getInt("x1"), a.getInt("y1"), a.getInt("x2"), a.getInt("y2"),
                    a.optLong("ms", 300),
                )
                "back" -> svc.global(AccessibilityService.GLOBAL_ACTION_BACK)
                "home" -> svc.global(AccessibilityService.GLOBAL_ACTION_HOME)
                "open_app" -> svc.openApp(a.getString("package"))
                "wait" -> {
                    Thread.sleep(a.optLong("ms", 1000).coerceIn(0, 5000))
                    true
                }
                else -> return ERR + "aksi tidak dikenal: $name"
            }
            if (!ok) return ERR + "aksi \"$name\" gagal dijalankan di layar ini"
            if (name != "wait") Thread.sleep(SETTLE_MS)
            ""
        } catch (e: Exception) {
            ERR + (e.message ?: "kesalahan saat menjalankan aksi")
        }
    }

    override fun confirm(reason: String, action: String): Boolean = svc.overlay.confirm(reason)

    override fun ask(question: String): String? = svc.overlay.ask(question)

    override fun notify(event: String) = svc.overlay.onEvent(event)

    override fun http(request: String): String {
        return try {
            val r = JSONObject(request)
            val conn = (URL(r.getString("url")).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 90_000
                doOutput = true
                val hs = r.getJSONArray("headers")
                for (i in 0 until hs.length()) {
                    val h = hs.getJSONArray(i)
                    setRequestProperty(h.getString(0), h.getString(1))
                }
            }
            conn.outputStream.use { it.write(r.getString("body").toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            when {
                code in 200..299 -> body
                // Galat dari penyedia AI berbentuk JSON: teruskan agar pesan aslinya terbaca.
                body.trimStart().startsWith("{") && body.contains("\"error\"") -> body
                else -> ERR + "HTTP $code: ${body.take(200)}"
            }
        } catch (e: Exception) {
            ERR + (e.message ?: "gagal terhubung")
        }
    }
}
