package com.max.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** OpenAI-compatible chat client (Groq, Gemini's OpenAI endpoint, OpenRouter, OpenAI...). */
class LlmClient(private val prefs: Prefs) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun chat(messages: JSONArray, tools: JSONArray?, vision: Boolean): JSONObject {
        val body = JSONObject()
            .put("model", if (vision) prefs.visionModel else prefs.model)
            .put("messages", messages)
            .put("temperature", 0.3)
        if (tools != null) {
            body.put("tools", tools)
            body.put("tool_choice", "auto")
        }
        val req = Request.Builder()
            .url(prefs.baseUrl.trimEnd('/') + "/chat/completions")
            .addHeader("Authorization", "Bearer " + prefs.apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${s.take(300)}")
            JSONObject(s).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        }
    }
}
