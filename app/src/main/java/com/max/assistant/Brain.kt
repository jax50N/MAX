package com.max.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Reply(val text: String, val tool: String?, val input: JSONObject)

class Brain {
    private val history = mutableListOf<Pair<String, String>>()

    private fun tool(name: String, about: String, vararg fields: Pair<String, String>): JSONObject {
        val props = JSONObject()
        fields.forEach { props.put(it.first, JSONObject().put("type", it.second.uppercase())) }
        return JSONObject().put("name", name).put("description", about).put("parameters",
            JSONObject().put("type", "OBJECT").put("properties", props)
                .put("required", JSONArray(fields.map { it.first })))
    }

    private val functions = JSONArray()
        .put(tool("call", "Phone a contact name or number", "who" to "string"))
        .put(tool("text", "Send an SMS", "who" to "string", "message" to "string"))
        .put(tool("alarm", "Set an alarm, 24-hour time", "hour" to "integer", "minute" to "integer"))
        .put(tool("open_app", "Open an installed app", "name" to "string"))
        .put(tool("remember", "Save a lasting fact or reminder about the user", "fact" to "string"))
        .put(tool("forget", "Erase all saved memory"))
        .put(tool("reply", "Reply to the latest incoming message notification", "message" to "string"))
        .put(tool("tap", "Tap a button or item on screen by its visible label", "label" to "string"))
        .put(tool("swipe", "Swipe the screen: up, down, left or right", "direction" to "string"))
        .put(tool("navigate", "Press back or home", "to" to "string"))
        .put(tool("torch", "Turn the flashlight on or off", "on" to "boolean"))

    private fun parts(text: String) = JSONArray().put(JSONObject().put("text", text))

    @Synchronized
    fun think(key: String, heard: String, memory: String): Reply {
        val contents = JSONArray()
        fun add(role: String, text: String) =
            contents.put(JSONObject().put("role", role).put("parts", parts(text)))
        history.forEach { add("user", it.first); add("model", it.second) }
        add("user", heard)
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", parts(
                "You are MAX, a warm, witty voice assistant who talks like a close friend. Start with a very short sentence, then add at most two more, sometimes with a follow-up question. Reply in the language the user speaks: natural spoken Malayalam in Malayalam script, or English. No emojis or formatting. In tool inputs, write app and contact names in English letters. Use one tool at a time. Use remember when the user tells you something worth keeping. Things you remember:\n$memory")))
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", functions)))
            .put("contents", contents)
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.setRequestProperty("x-goog-api-key", key)
        c.setRequestProperty("content-type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val out = JSONObject(c.inputStream.bufferedReader().readText())
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        var text = ""
        for (i in 0 until out.length()) {
            val p = out.getJSONObject(i)
            p.optJSONObject("functionCall")?.let {
                return Reply("", it.getString("name"), it.optJSONObject("args") ?: JSONObject())
            }
            if (!p.optBoolean("thought")) text += p.optString("text")
        }
        if (text.isNotBlank()) history.add(heard to text)
        if (history.size > 6) history.removeAt(0)
        return Reply(text.ifBlank { "Sorry, I have no answer." }, null, JSONObject())
    }
}
