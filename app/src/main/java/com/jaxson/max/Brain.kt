package com.jaxson.max

import android.content.Context
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Reply(
    val say: String,
    val mood: OrbView.Mood,
    val actions: List<JSONObject>,
    val cont: Boolean,
    val followup: Boolean
)

class BrainException(message: String) : Exception(message)

class Brain(private val ctx: Context) {
    private val prefs = Prefs(ctx)
    private val history = ArrayList<Pair<String, String>>()
    private var lastUse = 0L

    fun ask(userText: String): Reply {
        val key = prefs.apiKey
        if (key.isEmpty()) throw BrainException("no_key")

        val now = System.currentTimeMillis()
        if (now - lastUse > 10 * 60 * 1000) history.clear()
        lastUse = now

        history.add("user" to userText)
        while (history.size > 16) history.removeAt(0)
        while (history.isNotEmpty() && history[0].first != "user") history.removeAt(0)

        val contents = JSONArray()
        for ((role, text) in history) {
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.8).put("responseMimeType", "application/json"))

        val raw = try {
            post(key, body.toString())
        } catch (e: Exception) {
            history.removeAt(history.size - 1)
            throw e
        }

        var txt: String
        try {
            val parts = JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
            txt = sb.toString().trim()
        } catch (e: Exception) {
            history.removeAt(history.size - 1)
            throw BrainException("blocked")
        }
        txt = txt.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

        val o = try { JSONObject(txt) } catch (e: Exception) { JSONObject().put("say", txt) }
        val acts = ArrayList<JSONObject>()
        val arr = o.optJSONArray("actions")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i)
                if (a != null) acts.add(a)
            }
        }
        history.add("model" to txt)
        return Reply(
            o.optString("say", ""),
            OrbView.Mood.parse(o.optString("mood")),
            acts,
            o.optBoolean("continue", false),
            o.optBoolean("followup", false)
        )
    }

    private fun post(key: String, json: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/" + prefs.model + ":generateContent")
        val c = url.openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", key)
        c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw BrainException("http_" + code)
        return text
    }

    private fun systemPrompt(): String {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val nowStr = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH).format(Date())
        val fg = MaxAccessibilityService.instance?.foregroundPackage()
        val share = prefs.shareLists
        val contacts = if (share) Contacts.names(ctx, 500) else emptyList()
        val apps = if (share) Apps.labels(ctx, 300) else emptyList()
        return Persona.system(prefs, nowStr, battery, fg, prefs.notes(), contacts, apps)
    }
}
