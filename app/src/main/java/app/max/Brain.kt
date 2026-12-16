package app.max
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

fun obj(vararg p: Pair<String, Any>) = JSONObject().apply { p.forEach { put(it.first, it.second) } }
fun arr(vararg v: Any) = JSONArray().apply { v.forEach { put(it) } }

class Brain(private val s: Store) {
    private fun tool(name: String, desc: String, vararg args: String) = obj("name" to name, "description" to desc).apply {
        if (args.isNotEmpty()) put("parameters", obj("type" to "OBJECT",
            "properties" to JSONObject().apply { args.forEach { put(it, obj("type" to "STRING")) } },
            "required" to JSONArray(args.toList())))
    }
    private val tools = arr(
        tool("volume", "action: up, down, mute, or a percent 0-100", "action"),
        tool("flashlight", "state: on or off", "state"),
        tool("open_app", "Open installed app by English name", "name"),
        tool("call", "Call a contact or number", "who"),
        tool("whatsapp", "Draft WhatsApp message; user presses send. message may be empty", "who", "message"),
        tool("alarm", "Set alarm, 24h clock", "hour", "minute"),
        tool("calendar", "New calendar event, start as yyyy-MM-dd HH:mm", "title", "start"),
        tool("open_settings", "panel: wifi, bluetooth, notifications", "panel"),
        tool("brightness", "percent 0-100", "percent"),
        tool("remember", "Save a lasting fact about the user", "fact"))

    /** Blocking. run() performs a phone action and returns the true result. */
    fun ask(text: String, run: (String, JSONObject) -> String): String {
        val old = s.history
        val contents = JSONArray(old.toString()).put(turn("user", text))
        val system = "You are MAX, a friendly personal voice assistant. Reply in the user's language and style: " +
            "Malayalam (in Malayalam script), informal Kerala Manglish (answer in Malayalam script) or English. " +
            "Keep it short and spoken, no markdown. Use tools for phone actions and never claim success unless the tool says so. " +
            "You have no live weather or web data. Now: ${Date()}. Memory:\n${s.memory}"
        repeat(5) {
            val content = post(obj("systemInstruction" to obj("parts" to arr(obj("text" to system))),
                "contents" to contents, "tools" to arr(obj("functionDeclarations" to tools))))
                .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
            contents.put(content)
            val parts = content.getJSONArray("parts")
            val results = JSONArray()
            var reply = ""
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                val f = part.optJSONObject("functionCall")
                if (f == null) { if (!part.optBoolean("thought")) reply += part.optString("text"); continue }
                val out = run(f.getString("name"), f.optJSONObject("args") ?: JSONObject())
                val r = obj("name" to f.getString("name"), "response" to obj("result" to out))
                if (f.has("id")) r.put("id", f.getString("id"))
                results.put(obj("functionResponse" to r))
            }
            if (results.length() == 0) {
                old.put(turn("user", text)).put(turn("model", reply))
                while (old.length() > 20) old.remove(0)
                s.history = old
                return reply
            }
            contents.put(obj("role" to "user", "parts" to results))
        }
        return "Sorry, too many steps."
    }
    private fun turn(role: String, t: String) = obj("role" to role, "parts" to arr(obj("text" to t)))

    private fun post(body: JSONObject): JSONObject {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/${s.model}:generateContent").openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", s.key)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode != 200) error("API ${c.responseCode}: " + c.errorStream?.bufferedReader()?.readText()?.take(300))
        return JSONObject(c.inputStream.bufferedReader().readText())
    }
}
