package com.max.assistant

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("max", Context.MODE_PRIVATE)
    private fun s(k: String, d: String): String = sp.getString(k, d) ?: d

    var baseUrl: String
        get() = s("base", "https://api.groq.com/openai/v1")
        set(v) { sp.edit().putString("base", v.trim()).apply() }
    var apiKey: String
        get() = s("key", "")
        set(v) { sp.edit().putString("key", v.trim()).apply() }
    var model: String
        get() = s("model", "llama-3.3-70b-versatile")
        set(v) { sp.edit().putString("model", v.trim()).apply() }
    var visionModel: String
        get() = s("vmodel", "meta-llama/llama-4-scout-17b-16e-instruct")
        set(v) { sp.edit().putString("vmodel", v.trim()).apply() }
    var autoSpeak: Boolean
        get() = sp.getBoolean("speak", true)
        set(v) { sp.edit().putBoolean("speak", v).apply() }
    var continuous: Boolean
        get() = sp.getBoolean("cont", false)
        set(v) { sp.edit().putBoolean("cont", v).apply() }
    var orbX: Int
        get() = sp.getInt("ox", -1)
        set(v) { sp.edit().putInt("ox", v).apply() }
    var orbY: Int
        get() = sp.getInt("oy", -1)
        set(v) { sp.edit().putInt("oy", v).apply() }
}
