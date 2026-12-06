package com.jaxson.bubbleai

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Reminders {
    private fun prefs(c: Context) = c.getSharedPreferences("bubble", Context.MODE_PRIVATE)

    private fun load(c: Context): JSONArray =
        try { JSONArray(prefs(c).getString("reminders", "[]")) } catch (e: Exception) { JSONArray() }

    private fun save(c: Context, a: JSONArray) { prefs(c).edit().putString("reminders", a.toString()).apply() }

    private fun pi(c: Context, id: String, text: String): PendingIntent {
        val i = Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text)
        return PendingIntent.getBroadcast(c, id.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun schedule(c: Context, id: String, text: String, at: Long) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, id, text))
    }

    fun add(c: Context, text: String, at: Long): String {
        val id = System.currentTimeMillis().toString()
        val a = load(c)
        a.put(JSONObject().put("id", id).put("text", text).put("at", at))
        save(c, a)
        schedule(c, id, text, at)
        return id
    }

    fun list(c: Context): String {
        val a = load(c)
        if (a.length() == 0) return "No reminders."
        val f = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            sb.append(o.getString("id")).append(": ").append(o.getString("text"))
                .append(" at ").append(f.format(Date(o.getLong("at")))).append('\n')
        }
        return sb.toString()
    }

    fun cancel(c: Context, id: String): String {
        val a = load(c)
        val keep = JSONArray()
        var text = ""
        var found = false
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getString("id") == id) { found = true; text = o.getString("text") } else keep.put(o)
        }
        if (!found) return "No reminder with id $id"
        save(c, keep)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi(c, id, text))
        return "Reminder cancelled"
    }

    fun fired(c: Context, id: String) {
        val a = load(c)
        val keep = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getString("id") != id) keep.put(o)
        }
        save(c, keep)
    }

    fun rescheduleAll(c: Context) {
        val a = load(c)
        val now = System.currentTimeMillis()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            schedule(c, o.getString("id"), o.getString("text"), maxOf(o.getLong("at"), now + 5000))
        }
    }
}
