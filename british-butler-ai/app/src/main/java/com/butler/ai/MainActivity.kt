package com.butler.ai

import android.Manifest.permission.*
import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import com.butler.ai.brain.ButlerLlmClient
import kotlinx.coroutines.*
import java.io.File
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.butler.ai.service.ButlerForegroundService

fun securePrefs(c: Context): SharedPreferences = EncryptedSharedPreferences.create(
    c, "butler_secure",
    MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

class ButlerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(filesDir, "crash.txt").writeText(error.stackTraceToString().take(4000)) }
            previous?.uncaughtException(thread, error)
        }
    }
}

class MainActivity : Activity() {
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }
    override fun onResume() { super.onResume(); render() }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) = render()
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun render() {
        val gold = Color.parseColor("#D8C08A")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        fun label(value: String, size: Float, color: Int = Color.LTGRAY) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 24, 0, 12); root.addView(this) }
        fun button(value: String, run: () -> Unit) = Button(this).apply {
            text = value; isAllCaps = false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = 28f; setColor(Color.parseColor("#233047")) }
            setOnClickListener { run() }
            root.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16 })
        }
        fun mark(ok: Boolean) = if (ok) "✓" else "○"
        fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        label("MAX", 32f, gold)
        val crash = File(filesDir, "crash.txt")
        if (crash.exists()) {
            val report = crash.readText()
            label("The app crashed last time:\n" + report.take(600), 12f, Color.parseColor("#FF8A80"))
            button("Copy crash report") {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", report))
            }
            button("Dismiss") { crash.delete(); render() }
        }
        val prefs = try { securePrefs(this) } catch (e: Exception) {
            label("Secure storage failed: ${e.message}. Clear the app's data and reopen.", 16f)
            setContentView(root); return
        }
        label("1. Connection", 18f, gold)
        fun field(name: String, key: String, fallback: String) = EditText(this).apply {
            hint = name; setText(prefs.getString(key, fallback)); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setSingleLine(); root.addView(this)
        }
        val apiKey = field("API key", "key", "")
        apiKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val url = field("Chat completions URL", "url", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
        val model = field("Model name", "model", "gemini-flash-latest")
        val malayalam = Switch(this).apply {
            text = "Listen in Malayalam (off: English)"; setTextColor(Color.LTGRAY)
            isChecked = prefs.getString("lang", "ml-IN") == "ml-IN"
            setOnCheckedChangeListener { _, on -> prefs.edit().putString("lang", if (on) "ml-IN" else "en-IN").apply() }
            root.addView(this)
        }
        var status: TextView? = null
        button("Save and test connection") {
            prefs.edit().putString("key", apiKey.text.toString().trim()).putString("url", url.text.toString().trim())
                .putString("model", model.text.toString().trim()).apply()
            status?.text = "Testing..."
            scope.launch {
                status?.text = try {
                    ButlerLlmClient(this@MainActivity).ask("Reply only with JSON: {\"spoken_reply\":\"ok\"}", "test")
                    "✓ Connected"
                } catch (e: Exception) { "Failed: ${e.message}" }
            }
        }
        status = label("", 14f)
        label("2. Permissions", 18f, gold)
        button("${mark(granted(RECORD_AUDIO) && granted(READ_CONTACTS) && granted(CALL_PHONE))} Microphone, contacts, phone") {
            requestPermissions(arrayOf(RECORD_AUDIO, READ_CONTACTS, CALL_PHONE, POST_NOTIFICATIONS), 1)
        }
        button("${mark(Settings.canDrawOverlays(this))} Show MAX over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("Notification access (optional)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        button("WhatsApp auto-send (optional)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("Make MAX the default assistant") { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
        label("3. Service", 18f, gold)
        button("Start MAX") {
            if (granted(RECORD_AUDIO) && Settings.canDrawOverlays(this)) {
                try { startForegroundService(Intent(this, ButlerForegroundService::class.java)) }
                catch (e: Exception) { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
            } else Toast.makeText(this, "Grant microphone and display permissions first", Toast.LENGTH_LONG).show()
        }
        button("Stop MAX") { stopService(Intent(this, ButlerForegroundService::class.java)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0E131C")); addView(root) })
    }
}

/** Called by the assistant gesture or the notification button. */
class SummonActivity : Activity() {
    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && Settings.canDrawOverlays(this))
            startForegroundService(Intent(this, ButlerForegroundService::class.java).setAction("summon"))
        else startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
