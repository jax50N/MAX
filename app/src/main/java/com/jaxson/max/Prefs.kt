package com.jaxson.max

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("max_prefs", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) { sp.edit().putString("apiKey", v.trim()).apply() }

    var model: String
        get() = sp.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
        set(v) { sp.edit().putString("model", v.trim().ifEmpty { "gemini-2.5-flash" }).apply() }

    var userName: String
        get() = sp.getString("userName", "Jaxson") ?: "Jaxson"
        set(v) { sp.edit().putString("userName", v.trim().ifEmpty { "boss" }).apply() }

    var speechLang: String
        get() = sp.getString("speechLang", "en-IN") ?: "en-IN"
        set(v) { sp.edit().putString("speechLang", v.trim().ifEmpty { "en-IN" }).apply() }

    var countryCode: String
        get() = sp.getString("countryCode", "91") ?: "91"
        set(v) { sp.edit().putString("countryCode", v.trim().filter { it.isDigit() }.ifEmpty { "91" }).apply() }

    var confirmSensitive: Boolean
        get() = sp.getBoolean("confirm2", false)
        set(v) { sp.edit().putBoolean("confirm2", v).apply() }

    var shareLists: Boolean
        get() = sp.getBoolean("shareLists", true)
        set(v) { sp.edit().putBoolean("shareLists", v).apply() }

    var persona: String
        get() = sp.getString("persona", null)?.takeIf { it.isNotBlank() } ?: Persona.DEFAULT_PERSONA
        set(v) { sp.edit().putString("persona", v).apply() }

    var aboutMe: String
        get() = sp.getString("aboutMe", null)?.takeIf { it.isNotBlank() } ?: Persona.DEFAULT_ABOUT
        set(v) { sp.edit().putString("aboutMe", v).apply() }

    var orbX: Int
        get() = sp.getInt("orbX", -1)
        set(v) { sp.edit().putInt("orbX", v).apply() }

    var orbY: Int
        get() = sp.getInt("orbY", -1)
        set(v) { sp.edit().putInt("orbY", v).apply() }

    fun notes(): List<String> =
        (sp.getString("notes", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun addNote(n: String) {
        val l = notes().toMutableList()
        l.add(n.trim().replace("\n", " "))
        sp.edit().putString("notes", l.takeLast(60).joinToString("\n")).apply()
    }

    fun clearNotes() {
        sp.edit().remove("notes").apply()
    }
}
