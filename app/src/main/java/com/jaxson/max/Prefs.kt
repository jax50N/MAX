package com.jaxson.max

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("max", Context.MODE_PRIVATE)
    fun key(c: Context) = sp(c).getString("key", "") ?: ""
    fun model(c: Context) = sp(c).getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
    fun cc(c: Context) = sp(c).getString("cc", "91") ?: "91"
    fun save(c: Context, key: String, model: String, cc: String) {
        sp(c).edit().putString("key", key.trim())
            .putString("model", model.trim().ifEmpty { "gemini-2.5-flash" })
            .putString("cc", cc.trim().ifEmpty { "91" }).apply()
    }
}
