package com.jaxson.max

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("max", Context.MODE_PRIVATE)
    fun key(c: Context) = sp(c).getString("key", "") ?: ""
    fun model(c: Context) = sp(c).getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
    fun cc(c: Context) = sp(c).getString("cc", "91") ?: "91"
    fun always(c: Context) = sp(c).getBoolean("always", true)
    fun voice(c: Context) = sp(c).getBoolean("voice", true)

    fun homePos(c: Context): Pair<Int, Int>? {
        val s = sp(c)
        return if (s.contains("hx")) Pair(s.getInt("hx", 0), s.getInt("hy", 0)) else null
    }
    fun setHome(c: Context, x: Int, y: Int) { sp(c).edit().putInt("hx", x).putInt("hy", y).apply() }

    fun log(c: Context, s: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val old = sp(c).getString("log", "") ?: ""
        sp(c).edit().putString("log", "$t $s\n$old".take(3000)).apply()
    }
    fun readLog(c: Context) = sp(c).getString("log", "") ?: ""
    fun clearLog(c: Context) { sp(c).edit().remove("log").apply() }

    fun save(c: Context, key: String, model: String, cc: String, always: Boolean, voice: Boolean) {
        sp(c).edit().putString("key", key.trim())
            .putString("model", model.trim().ifEmpty { "gemini-2.5-flash" })
            .putString("cc", cc.trim().ifEmpty { "91" })
            .putBoolean("always", always).putBoolean("voice", voice).apply()
    }
}
