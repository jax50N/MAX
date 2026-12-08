package com.jaxson.max

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Brain {
    private const val SYSTEM = """You are MAX, a voice assistant that controls an Android phone.
Reply with ONLY one JSON object: {"say":"...","actions":[...],"done":true}
Actions (max 5 per turn):
{"do":"open_app","name":"YouTube"}
{"do":"call","to":"contact name or number"}
{"do":"whatsapp","to":"contact name or number","message":"text"}  (opens chat and sends)
{"do":"click","text":"visible text or description"}
{"do":"type","text":"text"}  (types into the input field)
{"do":"scroll","dir":"down"}  (or "up")
{"do":"back"} {"do":"home"} {"do":"recents"} {"do":"wait","ms":1500}
You are given the current screen as a list: - text | desc: description [flags].
Set done=false if you must see the next screen before continuing. Set done=true when finished or impossible.
"say" is spoken aloud: short (under 15 words), only on the first and final turn, else empty.
Never call or message anyone unless the user asked. If screen access is off, tell the user."""

    fun ask(ctx: Context, command: String, history: List<String>, screen: String): JSONObject {
        if (Prefs.key(ctx).isEmpty()) throw RuntimeException("Set the Gemini key first")
        val prompt = "USER COMMAND: $command\n\nDONE SO FAR:\n" +
            history.joinToString("\n").ifEmpty { "(nothing)" } + "\n\nCURRENT SCREEN:\n$screen"
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2).apply { if (Prefs.model(ctx).contains("2.5")) put("thinkingConfig", JSONObject().put("thinkingBudget", 0)) })
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/${Prefs.model(ctx)}:generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", Prefs.key(ctx))
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        if (code !in 200..299) {
            val err = c.errorStream?.bufferedReader()?.readText() ?: ""
            val msg = try { JSONObject(err).getJSONObject("error").getString("message") } catch (e: Exception) { err }
            throw RuntimeException("API $code: " + msg.take(120))
        }
        val text = c.inputStream.bufferedReader().readText()
        val out = JSONObject(text).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        val s = out.indexOf('{')
        val e = out.lastIndexOf('}')
        return JSONObject(if (s >= 0 && e > s) out.substring(s, e + 1) else out)
    }
}
