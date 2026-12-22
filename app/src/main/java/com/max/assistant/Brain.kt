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
        fields.forEach { props.put(it.first, JSONObject().put("type", it.second)) }
        return JSONObject().put("name", name).put("description", about).put("input_schema",
            JSONObject().put("type", "object").put("properties", props)
                .put("required", JSONArray(fields.map { it.first })))
    }

    private val tools = JSONArray()
        .put(tool("call", "Phone a contact name or number", "who" to "string"))
        .put(tool("text", "Send an SMS", "who" to "string", "message" to "string"))
        .put(tool("alarm", "Set an alarm, 24-hour time", "hour" to "integer", "minute" to "integer"))
        .put(tool("open_app", "Open an installed app", "name" to "string"))
        .put(tool("torch", "Turn the flashlight on or off", "on" to "boolean"))

    @Synchronized
    fun think(key: String, heard: String): Reply {
        val messages = JSONArray()
        fun add(role: String, text: String) = messages.put(JSONObject().put("role", role).put("content", text))
        history.forEach { add("user", it.first); add("assistant", it.second) }
        add("user", heard)
        val body = JSONObject().put("model", "claude-haiku-5-5").put("max_tokens", 1000)
            .put("system", "You are MAX, a voice assistant on an Android phone. Replies are spoken aloud: be brief, no formatting. Use one tool at a time.")
            .put("tools", tools).put("messages", messages)
        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.setRequestProperty("content-type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val content = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("content")
        var text = ""
        for (i in 0 until content.length()) {
            val b = content.getJSONObject(i)
            if (b.getString("type") == "tool_use")
                return Reply("", b.getString("name"), b.getJSONObject("input"))
            if (b.getString("type") == "text") text += b.getString("text")
        }
        if (text.isNotBlank()) history.add(heard to text)
        if (history.size > 6) history.removeAt(0)
        return Reply(text.ifBlank { "Sorry, I have no answer." }, null, JSONObject())
    }
}
