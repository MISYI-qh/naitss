package id.misyi.naitss.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class Provider(
    val id: String,
    val name: String,
    val kind: String, // openai | anthropic | gemini
    val baseUrl: String,
    val apiKey: String,
    val model: String,
)

data class Preset(val name: String, val kind: String, val baseUrl: String, val model: String)

val presets = listOf(
    Preset("OpenAI", "openai", "https://api.openai.com/v1", "gpt-4o-mini"),
    Preset("Anthropic", "anthropic", "https://api.anthropic.com/v1", "claude-sonnet-4-6"),
    Preset("Gemini", "gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash"),
    Preset("DeepSeek", "openai", "https://api.deepseek.com/v1", "deepseek-chat"),
    Preset("Kimi", "openai", "https://api.moonshot.ai/v1", "kimi-k2-0905-preview"),
    Preset("Qwen", "openai", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
    Preset("OpenRouter", "openai", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
    Preset("Groq", "openai", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    Preset("Custom (OpenAI compatible)", "openai", "https://", ""),
)

class Store(ctx: Context) {
    private val sp: SharedPreferences = EncryptedSharedPreferences.create(
        ctx,
        "naitss_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun providers(): List<Provider> {
        val a = JSONArray(sp.getString("providers", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Provider(
                o.getString("id"), o.getString("name"), o.getString("kind"),
                o.getString("baseUrl"), o.getString("apiKey"), o.getString("model"),
            )
        }
    }

    fun saveProviders(list: List<Provider>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind)
                    .put("baseUrl", it.baseUrl).put("apiKey", it.apiKey).put("model", it.model),
            )
        }
        sp.edit().putString("providers", a.toString()).apply()
    }

    var activeId: String
        get() = sp.getString("active", "") ?: ""
        set(v) { sp.edit().putString("active", v).apply() }

    fun activeProvider(): Provider? {
        val l = providers()
        return l.firstOrNull { it.id == activeId } ?: l.firstOrNull()
    }

    var allowed: Set<String>
        get() = sp.getStringSet("allowed", emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet("allowed", v.toSet()).apply() }

    var confirmSensitive: Boolean
        get() = sp.getBoolean("confirm", true)
        set(v) { sp.edit().putBoolean("confirm", v).apply() }
}
