package id.misyi.naitss.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class Msg(val role: String, val content: String)

object LlmClient {
    private val http = OkHttpClient.Builder()
        .callTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()

    fun chat(p: Provider, system: String, msgs: List<Msg>): String = when (p.kind) {
        "anthropic" -> anthropic(p, system, msgs)
        "gemini" -> gemini(p, system, msgs)
        else -> openai(p, system, msgs)
    }

    private fun call(req: Request): JSONObject {
        http.newCall(req).execute().use { r ->
            val b = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${b.take(300)}")
            return JSONObject(b)
        }
    }

    private fun openai(p: Provider, system: String, msgs: List<Msg>): String {
        val arr = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        msgs.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val body = JSONObject().put("model", p.model).put("messages", arr)
        val req = Request.Builder()
            .url(p.baseUrl.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer ${p.apiKey}")
            .post(body.toString().toRequestBody(JSON)).build()
        return call(req).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content")
    }

    private fun anthropic(p: Provider, system: String, msgs: List<Msg>): String {
        val arr = JSONArray()
        msgs.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val body = JSONObject().put("model", p.model).put("max_tokens", 2048)
            .put("system", system).put("messages", arr)
        val req = Request.Builder()
            .url(p.baseUrl.trimEnd('/') + "/messages")
            .header("x-api-key", p.apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(JSON)).build()
        val c = call(req).getJSONArray("content")
        val sb = StringBuilder()
        for (i in 0 until c.length()) sb.append(c.getJSONObject(i).optString("text"))
        return sb.toString()
    }

    private fun gemini(p: Provider, system: String, msgs: List<Msg>): String {
        val contents = JSONArray()
        msgs.forEach {
            contents.put(
                JSONObject().put("role", if (it.role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", it.content))),
            )
        }
        val body = JSONObject().put("contents", contents).put(
            "system_instruction",
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))),
        )
        val req = Request.Builder()
            .url(p.baseUrl.trimEnd('/') + "/models/${p.model}:generateContent")
            .header("x-goog-api-key", p.apiKey)
            .post(body.toString().toRequestBody(JSON)).build()
        val parts = call(req).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString()
    }
}
