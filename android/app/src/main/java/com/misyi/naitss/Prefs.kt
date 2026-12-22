package com.misyi.naitss

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

data class Config(
    val provider: String = "openai",
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
)

/** Pengaturan disimpan terenkripsi di HP. API key tidak pernah keluar kecuali ke penyedia AI pilihan pengguna. */
object Prefs {
    private fun store(ctx: Context): SharedPreferences {
        val key = MasterKey.Builder(ctx.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            ctx.applicationContext,
            "naitss_secure",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun get(ctx: Context): Config {
        val d = Config()
        val p = store(ctx)
        return Config(
            provider = p.getString("provider", d.provider) ?: d.provider,
            baseUrl = p.getString("base_url", d.baseUrl) ?: d.baseUrl,
            apiKey = p.getString("api_key", "") ?: "",
            model = p.getString("model", d.model) ?: d.model,
        )
    }

    fun save(ctx: Context, c: Config) {
        store(ctx).edit()
            .putString("provider", c.provider)
            .putString("base_url", c.baseUrl.trim())
            .putString("api_key", c.apiKey.trim())
            .putString("model", c.model.trim())
            .apply()
    }

    /** JSON konfigurasi untuk inti Rust; null jika belum lengkap. */
    fun runConfigJson(ctx: Context): String? {
        val c = get(ctx)
        if (c.apiKey.isBlank() || c.model.isBlank()) return null
        val o = JSONObject()
            .put("provider", c.provider)
            .put("api_key", c.apiKey)
            .put("model", c.model)
            .put("max_steps", 40)
        if (c.provider == "openai" && c.baseUrl.isNotBlank()) o.put("base_url", c.baseUrl)
        return o.toString()
    }
}
