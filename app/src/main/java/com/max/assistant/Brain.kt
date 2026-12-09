package com.max.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/** Local instant intents first, cloud LLM with tool-calling for everything else. */
class Brain(ctx: Context) {
    private val prefs = Prefs(ctx)
    private val memory = MemoryStore(ctx)
    private val router = ToolRouter(ctx, memory)
    private val llm = LlmClient(prefs)
    private val history = ArrayList<JSONObject>()

    init {
        router.vision = { question, b64 ->
            val parts = JSONArray()
                .put(JSONObject().put("type", "text").put("text", question))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
            val msgs = JSONArray().put(msg("user", parts))
            llm.chat(msgs, null, true).optString("content", "I couldn't make sense of the screen.")
        }
    }

    private fun msg(role: String, content: Any): JSONObject = JSONObject().put("role", role).put("content", content)

    fun handle(text: String): String {
        val local = LocalIntent.parse(text)
        if (local != null) {
            if (local.first == "dismiss") return ""
            val r = router.execute(local.first, local.second)
            memory.add("command", text)
            return r
        }
        if (prefs.apiKey.isBlank()) return "I need an API key for that. Open the MAX app and add one under Brain."

        val recalled = memory.search(text, 4)
        val name = prefs.userName
        val sys = buildString {
            append("You are MAX, a voice assistant on the user's Android phone, like Siri or Alexa. ")
            append("You are heard, not read: answer in one to three short spoken sentences with no markdown, lists, emojis or URLs. Be warm, quick and direct. ")
            if (name.isNotBlank()) append("The user's name is $name. ")
            append("\nAct with tools instead of explaining steps, and chain tools for multi-step requests ")
            append("(for example read_screen then navigate; look_at_screen for visual questions).\n")
            append("Calls: place the call immediately when asked.\n")
            append("Messages (SMS, WhatsApp, email): if the user has not given the exact words, ask what to say. ")
            append("Then read the message back and ask 'Shall I send it?'. Only send after they say yes, or if they already said to send it with the exact text.\n")
            append("Reminders and events: use create_event with a sensible alert and resolve relative times from the current time.\n")
            append("If a tool says a permission is missing, say briefly which one and that it can be enabled in the MAX app.\n")
            append("Answer general questions from your own knowledge. For current facts use get_news, get_weather or lookup, and say when unsure.\n")
            append("Whenever you ask the user something, end your reply with a question mark.\n")
            append("Never claim an action worked unless the tool result confirms it.\n")
            append("Now: ${LocalDateTime.now()} (${ZoneId.systemDefault()}).\n")
            if (recalled.isNotEmpty()) append("Relevant memory:\n" + recalled.joinToString("\n") { "- $it" } + "\n")
        }

        val msgs = JSONArray().put(msg("system", sys))
        history.forEach { msgs.put(it) }
        msgs.put(msg("user", text))

        repeat(6) {
            val m = llm.chat(msgs, router.tools, false)
            val calls = m.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) {
                val reply = m.optString("content", "").ifBlank { "Done." }
                history.add(msg("user", text))
                history.add(msg("assistant", reply))
                while (history.size > 14) history.removeAt(0)
                memory.add("conversation", "User: $text | MAX: ${reply.take(200)}")
                return reply
            }
            if (m.isNull("content")) m.put("content", "")
            msgs.put(m)
            for (i in 0 until calls.length()) {
                val c = calls.getJSONObject(i)
                val f = c.getJSONObject("function")
                val args = try {
                    JSONObject(f.optString("arguments", "{}").ifBlank { "{}" })
                } catch (e: Exception) {
                    JSONObject()
                }
                val res = router.execute(f.getString("name"), args)
                msgs.put(JSONObject().put("role", "tool").put("tool_call_id", c.getString("id")).put("content", res))
            }
        }
        return "That took too many steps, so I stopped."
    }
}
