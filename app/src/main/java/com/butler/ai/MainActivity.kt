package com.butler.ai

import android.Manifest.permission.*
import android.app.Activity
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

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = securePrefs(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        fun field(hintText: String, value: String) = EditText(this).apply { hint = hintText; setText(value); root.addView(this) }
        fun button(label: String, run: () -> Unit) = root.addView(Button(this).apply { text = label; setOnClickListener { run() } })
        val key = field("API key", prefs.getString("key", "")!!)
        key.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val url = field("Chat completions URL", prefs.getString("url", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")!!)
        val model = field("Model name", prefs.getString("model", "gemini-flash-latest")!!)
        button("Save") {
            prefs.edit().putString("key", key.text.toString().trim()).putString("url", url.text.toString().trim())
                .putString("model", model.text.toString().trim()).apply()
        }
        button("1. Grant permissions") { requestPermissions(arrayOf(RECORD_AUDIO, READ_CONTACTS, CALL_PHONE, POST_NOTIFICATIONS), 1) }
        button("2. Allow overlay") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        button("3. Notification access (optional)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        button("4. Accessibility auto-send (optional)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("Start Butler") {
            if (checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && Settings.canDrawOverlays(this))
                startForegroundService(Intent(this, ButlerForegroundService::class.java))
            else Toast.makeText(this, "Microphone and overlay permissions are required", Toast.LENGTH_LONG).show()
        }
        button("Stop Butler") { stopService(Intent(this, ButlerForegroundService::class.java)) }
        setContentView(ScrollView(this).apply { addView(root) })
    }
}
