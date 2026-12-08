package com.max.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/** Hybrid router: local intent classifier first, cloud LLM with tool-calling for everything else. */
class Brain(ctx: Context) {
    private val prefs = Prefs(ctx)
    private val memory = MemoryStore(ctx)
    private val router = ToolRouter(ctx, memory)
    private val llm = LlmClient(prefs)
    private val history = ArrayList<JSONObject>()

    @Volatile private var screen: String? = null
    @Volatile private var screenAt = 0L

    fun setScreen(s: String?) {
        screen = s
        screenAt = System.currentTimeMillis()
        if (!s.isNullOrBlank()) memory.add("screen", s.take(300))
    }

    private fun msg(role: String, content: Any): JSONObject = JSONObject().put("role", role).put("content", content)

    fun handle(text: String, imageB64: String? = null): String {
        if (imageB64 == null) {
            val local = LocalIntent.parse(text)
            if (local != null) {
                val r = router.execute(local.first, local.second)
                memory.add("command", text)
                return "[LOCAL] $r"
            }
        }
        if (prefs.apiKey.isBlank()) return "No API key yet. Open the MAX app > CLOUD BRAIN and add one."

        val recalled = memory.search(text, 4)
        val sys = buildString {
            append("You are MAX, a concise personal AI assistant living on the user's Android phone as a floating orb. ")
            append("Replies are often spoken aloud: keep them to 1-3 short sentences. ")
            append("Use tools to act on the phone and chain them for multi-step tasks ")
            append("(e.g. read_screen, extract the address, then navigate). ")
            append("Only claim success when a tool result says so. Messaging tools only prefill a draft; ")
            append("call tap_text with 'Send' only if the user explicitly asked you to send. ")
            append("Ask before anything destructive or costly.\n")
            append("Now: ${LocalDateTime.now()} (${ZoneId.systemDefault()}).\n")
            val sc = screen
            if (sc != null && System.currentTimeMillis() - screenAt < 5 * 60_000) {
                append("SCREEN CONTEXT (visible when the user opened MAX):\n${sc.take(4000)}\n")
            }
            if (recalled.isNotEmpty()) append("RELEVANT MEMORY:\n" + recalled.joinToString("\n") { "- $it" } + "\n")
        }

        val msgs = JSONArray().put(msg("system", sys))
        history.forEach { msgs.put(it) }
        if (imageB64 != null) {
            val parts = JSONArray()
                .put(JSONObject().put("type", "text").put("text", text))
                .put(JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageB64")))
            msgs.put(msg("user", parts))
        } else {
            msgs.put(msg("user", text))
        }

        repeat(6) {
            val m = llm.chat(msgs, router.tools, imageB64 != null)
            val calls = m.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) {
                val reply = m.optString("content", "").ifBlank { "Done." }
                history.add(msg("user", if (imageB64 != null) "$text [image attached]" else text))
                history.add(msg("assistant", reply))
                while (history.size > 12) history.removeAt(0)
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
        return "Stopped after 6 tool steps."
    }
}
