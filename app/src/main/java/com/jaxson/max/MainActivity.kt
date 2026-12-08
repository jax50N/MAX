package com.jaxson.max

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var key: EditText
    private lateinit var model: EditText
    private lateinit var cc: EditText

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(0xFF0B0F1A.toInt())
        }
        fun label(t: String, sz: Float = 15f) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(0xFFE6EDF7.toInt()); setPadding(0, pad / 2, 0, 0)
        }
        fun field(h: String, v: String) = EditText(this).apply {
            setHint(h); setText(v); setSingleLine()
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF7A869A.toInt())
        }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }

        root.addView(label("MAX", 30f))
        root.addView(label("Say \"Max ...\" or tap the orb. Drag it anywhere."))
        key = field("Gemini API key", Prefs.key(this))
        model = field("Model", Prefs.model(this))
        cc = field("Default country code (91 = India)", Prefs.cc(this))
        root.addView(key); root.addView(model); root.addView(cc)
        root.addView(btn("1. Allow overlay (orb)") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(btn("2. Turn on screen access") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(btn("3. Allow mic, calls, contacts") {
            val p = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(p.toTypedArray(), 1)
        })
        root.addView(btn("START MAX") {
            Prefs.save(this, key.text.toString(), model.text.toString(), cc.text.toString())
            if (!Settings.canDrawOverlays(this)) toast("Do step 1 first")
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) toast("Do step 3 first")
            else startForegroundService(Intent(this, MaxService::class.java))
        })
        root.addView(btn("STOP MAX") { stopService(Intent(this, MaxService::class.java)) })
        status = label("")
        root.addView(status)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        fun ok(v: Boolean) = if (v) "✓" else "✗"
        status.text = "Overlay ${ok(Settings.canDrawOverlays(this))}   " +
            "Screen access ${ok(MaxAccessibilityService.instance != null)}   " +
            "Mic ${ok(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)}"
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
