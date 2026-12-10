package com.butler.ai.brain

import android.content.Context
import com.butler.ai.securePrefs
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

data class Action(val type: String? = "no_action", val params: Map<String, Any>? = null)
data class Reply(val spoken_reply: String? = "", val action: Action? = null)

class ButlerLlmClient(private val context: Context) {
       private val http = OkHttpClient.Builder()
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    private val gson = Gson()

    suspend fun ask(system: String, user: String, history: List<Pair<String, String>> = emptyList()): Reply = withContext(Dispatchers.IO) {
        val p = securePrefs(context)
        val body = gson.toJson(mapOf("model" to p.getString("model", "gemini-flash-latest"),
            "messages" to listOf(mapOf("role" to "system", "content" to system)) +
                history.map { (role, text) -> mapOf("role" to role, "content" to text) } + mapOf("role" to "user", "content" to user)))
        val request = Request.Builder()
            .url(p.getString("url", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")!!)
            .header("Authorization", "Bearer ${p.getString("key", "")}")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        var response = http.newCall(request).execute()
        if (response.code == 429 || response.code >= 500) {
            response.close(); Thread.sleep(2000); response = http.newCall(request).execute()
        }
        response.use {
            check(it.isSuccessful) { "HTTP ${it.code}: ${it.body?.string()?.take(200)}" }
            val text = JsonParser.parseString(it.body!!.string()).asJsonObject["choices"].asJsonArray[0]
                .asJsonObject["message"].asJsonObject["content"].asString
            runCatching { gson.fromJson(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1), Reply::class.java)!! }
                .getOrElse { Reply(text.take(300)) }
        }
    }
}
