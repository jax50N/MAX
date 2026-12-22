package com.max.assistant

import android.Manifest.permission.*
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val prefs = getSharedPreferences("max", MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 160, 48, 48) }
        val key = EditText(this).apply {
            hint = "Anthropic API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("key", ""))
        }
        box.addView(key)
        fun button(label: String, action: () -> Unit) =
            box.addView(Button(this).apply { text = label; setOnClickListener { action() } })
        button("1. Grant permissions") {
            requestPermissions(arrayOf(RECORD_AUDIO, CALL_PHONE, SEND_SMS, READ_CONTACTS, POST_NOTIFICATIONS), 1)
        }
        button("2. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        fun start(action: String) {
            prefs.edit().putString("key", key.text.toString().trim()).apply()
            if (checkSelfPermission(RECORD_AUDIO) != 0) Toast.makeText(this, "Grant permissions first", Toast.LENGTH_LONG).show()
            else startForegroundService(Intent(this, MaxService::class.java).setAction(action))
        }
        button("3. Start MAX") { start("start") }
        button("Talk now") { start("talk") }
        button("Stop MAX") { stopService(Intent(this, MaxService::class.java)) }
        setContentView(box)
    }
}
