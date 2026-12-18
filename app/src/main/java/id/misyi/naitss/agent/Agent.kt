package id.misyi.naitss.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import id.misyi.naitss.data.LlmClient
import id.misyi.naitss.data.Msg
import id.misyi.naitss.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val SYSTEM = """Kamu Naitss, agen AI personal yang berjalan di HP Android pengguna. Jawab dalam bahasa yang dipakai pengguna, singkat dan natural.
Kamu bisa menjalankan aksi di HP. Balas HANYA dengan SATU objek JSON per balasan, tanpa teks lain:
{"action":"<nama>","args":{...}}  untuk menjalankan aksi, atau
{"final":"<jawaban untuk pengguna>"}  bila tugas selesai atau tidak butuh aksi.
Aksi yang tersedia:
- screen {} : baca isi layar saat ini (teks, tombol, koordinat x,y)
- open_app {"name":"nama app"} : buka aplikasi
- tap_text {"text":"..."} : ketuk elemen berdasarkan teks atau deskripsinya
- tap_xy {"x":0,"y":0} : ketuk koordinat
- type {"text":"..."} : isi kolom input yang sedang fokus
- scroll {"direction":"up|down"}
- back {} , home {}
- wait {"seconds":1}
- find_contact {"name":"..."} : cari nomor telepon di kontak
- whatsapp_send {"phone":"628xxxx","message":"..."} : kirim pesan WhatsApp ke nomor (format internasional tanpa +)
Aturan: setelah open_app atau tap, panggil screen untuk melihat hasilnya sebelum lanjut. Jangan mengarang nomor atau hasil. Bila aksi ditolak karena izin, jelaskan ke pengguna cara mengizinkannya. Lakukan hanya apa yang diminta pengguna."""

class Agent(
    private val ctx: Context,
    private val store: Store,
    private val confirm: suspend (String) -> Boolean,
) {
    suspend fun run(history: MutableList<Msg>, onStep: (String) -> Unit): String {
        val p = store.activeProvider()
            ?: return "Belum ada model aktif. Buka tab Model dan masukkan API key dulu."
        for (i in 0 until 20) {
            val raw = try {
                withContext(Dispatchers.IO) { LlmClient.chat(p, SYSTEM, history) }
            } catch (e: Exception) {
                history += Msg("assistant", "{\"final\":\"gagal\"}")
                return "Gagal memanggil API: ${e.message}"
            }
            history += Msg("assistant", raw)
            val json = extractJson(raw) ?: return raw
            if (json.has("final")) return json.optString("final")
            val action = json.optString("action")
            val args = json.optJSONObject("args") ?: JSONObject()
            onStep(label(action, args))
            val result = try { exec(action, args) } catch (e: Exception) { "Error: ${e.message}" }
            history += Msg("user", "Hasil $action: $result")
        }
        history += Msg("assistant", "{\"final\":\"batas langkah\"}")
        return "Berhenti karena langkahnya terlalu banyak."
    }

    private fun extractJson(s: String): JSONObject? {
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return try { JSONObject(s.substring(a, b + 1)) } catch (e: Exception) { null }
    }

    private fun label(a: String, x: JSONObject) = when (a) {
        "screen" -> "Membaca layar"
        "open_app" -> "Membuka ${x.optString("name")}"
        "tap_text" -> "Mengetuk ${x.optString("text")}"
        "tap_xy" -> "Mengetuk layar"
        "type" -> "Mengetik"
        "scroll" -> "Menggulir"
        "back" -> "Kembali"
        "home" -> "Ke layar utama"
        "wait" -> "Menunggu"
        "find_contact" -> "Mencari kontak ${x.optString("name")}"
        "whatsapp_send" -> "Mengirim WhatsApp"
        else -> a
    }

    private fun pkgAllowed(pkg: String?): Boolean {
        if (pkg == null || pkg == ctx.packageName) return true
        if (pkg.contains("launcher") || pkg == "com.android.systemui") return true
        return pkg in store.allowed
    }

    private val denied = "Ditolak: aplikasi ini belum diizinkan. Minta pengguna mengizinkannya di tab Akses."
    private val noSvc = "Layanan aksesibilitas belum aktif. Minta pengguna mengaktifkannya di tab Akses."

    private suspend fun exec(a: String, x: JSONObject): String {
        val svc = NaitssAccessibilityService.instance
        when (a) {
            "wait" -> { delay((x.optDouble("seconds", 1.0) * 1000).toLong().coerceIn(200, 15000)); return "ok" }
            "find_contact" -> return findContact(x.optString("name"))
            "open_app" -> return openApp(x.optString("name"))
            "whatsapp_send" -> return whatsappSend(x.optString("phone"), x.optString("message"), svc)
        }
        if (svc == null) return noSvc
        return when (a) {
            "back" -> { svc.global(AccessibilityService.GLOBAL_ACTION_BACK); "ok" }
            "home" -> { svc.global(AccessibilityService.GLOBAL_ACTION_HOME); "ok" }
            "screen" -> if (pkgAllowed(svc.currentPackage())) svc.dumpScreen() else denied
            "tap_text" -> if (!pkgAllowed(svc.currentPackage())) denied else {
                val ok = svc.tapText(x.optString("text")); delay(400)
                if (ok) "ok" else "Elemen tidak ditemukan"
            }
            "tap_xy" -> if (!pkgAllowed(svc.currentPackage())) denied else {
                val ok = svc.tapXY(x.optDouble("x").toFloat(), x.optDouble("y").toFloat()); delay(400)
                if (ok) "ok" else "Gagal mengetuk"
            }
            "scroll" -> if (!pkgAllowed(svc.currentPackage())) denied else {
                val ok = svc.scroll(x.optString("direction", "down") == "down"); delay(500)
                if (ok) "ok" else "Gagal menggulir"
            }
            "type" -> {
                if (!pkgAllowed(svc.currentPackage())) denied
                else if (store.confirmSensitive && !confirm("Ketik teks ini di ${svc.currentPackage()}?\n\n${x.optString("text")}")) "Ditolak pengguna"
                else if (svc.typeText(x.optString("text"))) "ok" else "Tidak ada kolom input"
            }
            else -> "Aksi tidak dikenal: $a"
        }
    }

    private fun launchable(name: String): String? {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(i, 0)
        val m = apps.firstOrNull { it.loadLabel(pm).toString().equals(name, true) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().contains(name, true) }
        return m?.activityInfo?.packageName
    }

    private suspend fun openApp(name: String): String {
        val pkg = launchable(name) ?: return "Aplikasi tidak ditemukan"
        if (pkg !in store.allowed) return denied
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return "Tidak bisa dibuka"
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        delay(1500)
        return "ok"
    }

    private fun findContact(name: String): String {
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return "Izin kontak belum diberikan. Minta pengguna memberikannya di tab Akses."
        val out = StringBuilder()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null,
        )?.use { c ->
            var n = 0
            while (c.moveToNext() && n < 8) { out.append(c.getString(0)).append(": ").append(c.getString(1)).append("\n"); n++ }
        }
        return if (out.isEmpty()) "Kontak tidak ditemukan" else out.toString()
    }

    private suspend fun whatsappSend(phoneRaw: String, message: String, svc: NaitssAccessibilityService?): String {
        var phone = phoneRaw.filter { it.isDigit() }
        if (phone.startsWith("0")) phone = "62" + phone.drop(1)
        if (phone.length < 8 || message.isBlank()) return "Nomor atau pesan tidak valid"
        val pm = ctx.packageManager
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pm.getLaunchIntentForPackage(it) != null }
            ?: return "WhatsApp tidak terpasang"
        if (pkg !in store.allowed) return denied
        if (svc == null) return noSvc
        if (store.confirmSensitive && !confirm("Kirim WhatsApp ke +$phone?\n\n$message")) return "Ditolak pengguna"
        val uri = Uri.parse("https://wa.me/$phone?text=${Uri.encode(message)}")
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        delay(3500)
        val ok = svc.tapText("Kirim") || svc.tapText("Send")
        delay(800)
        return if (ok) "Pesan terkirim" else "Chat terbuka tapi tombol kirim tidak ditemukan"
    }
}
