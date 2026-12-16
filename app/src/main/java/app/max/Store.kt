package app.max
import android.content.Context
import org.json.JSONArray

class Store(c: Context) {
    private val p = c.getSharedPreferences("max", 0)
    var key: String get() = p.getString("key", "")!!; set(v) = p.edit().putString("key", v).apply()
    var model: String get() = p.getString("model", "gemini-flash-latest")!!; set(v) = p.edit().putString("model", v).apply()
    var lang: String get() = p.getString("lang", "ml-IN")!!; set(v) = p.edit().putString("lang", v).apply()
    var wake: Boolean get() = p.getBoolean("wake", false); set(v) = p.edit().putBoolean("wake", v).apply()
    var memory: String get() = p.getString("memory", "")!!; set(v) = p.edit().putString("memory", v).apply()
    var history: JSONArray get() = JSONArray(p.getString("history", "[]")); set(v) = p.edit().putString("history", v.toString()).apply()
}
