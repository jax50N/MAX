package com.jaxson.max

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Brain {
    private class Retry(msg: String) : RuntimeException(msg)

    private const val SYSTEM = """You are MAX, a fast, friendly voice assistant living on the user's Android phone. You can answer questions and control the phone.
Reply with ONLY one JSON object: {"say":"...","actions":[...],"done":true}
ACTIONS (max 5 per turn):
{"do":"open_app","name":"YouTube"}
{"do":"call","to":"contact name or number"}
{"do":"whatsapp","to":"contact name or number","message":"text"}   (opens the chat and sends it)
{"do":"click","text":"visible text or description"}
{"do":"tap","x":540,"y":1200}   (use the @x,y shown on screen lines when text click is not possible)
{"do":"type","text":"text"}   (types into the focused or first input field)
{"do":"scroll","dir":"down"}   (or "up")
{"do":"back"} {"do":"home"} {"do":"recents"} {"do":"wait","ms":1500}
{"do":"flashlight","on":true}
{"do":"volume","dir":"up"}   (up, down, mute, unmute, max)
{"do":"timer","seconds":600,"label":"tea"}
{"do":"alarm","hour":7,"minute":30,"label":"wake up"}
{"do":"search","query":"..."}   (web search)
{"do":"url","url":"example.com"}
{"do":"navigate","place":"..."}   (maps)
{"do":"settings","page":"wifi"}   (wifi, bluetooth, display, sound, battery, location, apps, or empty for main settings)
SCREEN: you get the current screen as lines: - text | desc: description [tap input scroll on off] @x,y
RULES:
- Questions and chat: answer in "say" (be brief, same language as the user), actions empty, done true.
- Prefer direct actions (open_app, call, whatsapp, timer, flashlight, settings...) over tapping through screens.
- Set done=false only when you must see the next screen before continuing. Set done=true when finished or impossible.
- "say" is spoken aloud: under 25 words. Speak on the first turn and the final turn only; otherwise empty.
- Never call, message or pay anyone unless the user clearly asked. Never type passwords, OTP codes or payment details. If the screen asks for them, stop and tell the user.
- If screen access is off and you need it, tell the user to enable it in the MAX app."""

    fun ask(ctx: Context, command: String, history: List<String>, screen: String, chat: List<String> = emptyList()): JSONObject {
        if (Prefs.key(ctx).isEmpty()) throw RuntimeException("Add your Gemini key in the MAX app")
        val now = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.US).format(Date())
        val prompt = "NOW: $now\n" +
            "RECENT CHAT:\n" + chat.joinToString("\n").ifEmpty { "(none)" } +
            "\n\nUSER COMMAND: $command\n\nDONE SO FAR:\n" + history.joinToString("\n").ifEmpty { "(nothing)" } +
            "\n\nCURRENT SCREEN:\n$screen"
        val gen = JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2)
        if (Prefs.model(ctx).contains("2.5")) gen.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", gen)
        for (attempt in 0..1) {
            try { return post(ctx, body) } catch (e: Retry) {
                if (attempt == 1) throw RuntimeException(e.message)
                Thread.sleep(1500)
            }
        }
        throw RuntimeException("AI unavailable")
    }

    private fun post(ctx: Context, body: JSONObject): JSONObject {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/${Prefs.model(ctx)}:generateContent")
            .openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 45000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", Prefs.key(ctx))
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code == 429 || code >= 500) throw Retry("AI is busy ($code)")
            if (code !in 200..299) {
                val err = c.errorStream?.bufferedReader()?.readText() ?: ""
                val msg = try { JSONObject(err).getJSONObject("error").getString("message") } catch (e: Exception) { err }
                val hint = if (code == 400 || code == 403) "Check your Gemini key. " else ""
                throw RuntimeException("$hint(API $code) " + msg.take(100))
            }
            val text = c.inputStream.bufferedReader().readText()
            val out = JSONObject(text).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            val s = out.indexOf('{')
            val e = out.lastIndexOf('}')
            return JSONObject(if (s >= 0 && e > s) out.substring(s, e + 1) else out)
        } catch (e: UnknownHostException) {
            throw RuntimeException("No internet connection")
        } catch (e: SocketTimeoutException) {
            throw Retry("AI timed out")
        } catch (e: JSONException) {
            throw RuntimeException("I got a bad reply from the AI")
        } finally {
            c.disconnect()
        }
    }
}
