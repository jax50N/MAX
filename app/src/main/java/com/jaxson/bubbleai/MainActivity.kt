package com.jaxson.bubbleai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Setup + settings screen. This is the only "screen" Max has; everything else is voice. */
class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("bubble", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var keyBox: EditText
    private lateinit var modelBox: EditText
    private lateinit var aboutBox: EditText
    private lateinit var wakeBox: CheckBox
    private lateinit var speakBox: CheckBox
    private var torch = false

    private val ink = Color.WHITE
    private val mute = 0xFF9A9A9A.toInt()
    private val acc = 0xFF7AD7C2.toInt()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String, size: Float = 14f, color: Int = ink, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        if (bold) v.setTypeface(null, Typeface.BOLD)
        v.setPadding(0, dp(6), 0, dp(2))
        return v
    }

    private fun button(t: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.setTextColor(0xFF05261C.toInt())
        val bg = GradientDrawable()
        bg.setColor(acc)
        bg.cornerRadius = dp(12).toFloat()
        b.background = bg
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(6), 0, 0)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun field(hint: String, lines: Int, password: Boolean): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setHintTextColor(mute)
        e.setTextColor(ink)
        e.setBackgroundColor(0xFF1B1B1B.toInt())
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        e.minLines = lines
        e.inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else if (lines > 1) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        else InputType.TYPE_CLASS_TEXT
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(4), 0, dp(4))
        e.layoutParams = lp
        return e
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(24), dp(18), dp(28))
        root.setBackgroundColor(0xFF0B0B0B.toInt())

        root.addView(label("Max", 30f, ink, true))
        root.addView(label("Your phone AI. Say \"Hey Max\" or tap the face. Long-press the face to open this screen.", 14f, mute))

        root.addView(label("Setup", 18f, acc, true))
        status = label("", 14f, ink)
        root.addView(status)
        root.addView(button("1. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(button("2. Allow microphone, contacts, SMS, calls, notifications") {
            val list = ArrayList<String>()
            list.add(Manifest.permission.RECORD_AUDIO)
            list.add(Manifest.permission.READ_CONTACTS)
            list.add(Manifest.permission.SEND_SMS)
            list.add(Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(list.toTypedArray(), 1)
        })
        root.addView(button("3. Enable Max accessibility (tap, type, close apps)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("If Android blocks step 2 or 3: open App info, then menu, Allow restricted settings") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        root.addView(button("4. Stop battery limits so Hey Max keeps listening") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })

        root.addView(label("Brain", 18f, acc, true))
        root.addView(label("Gemini API key (free from aistudio.google.com)", 13f, mute))
        keyBox = field("AIza...", 1, true)
        root.addView(keyBox)
        root.addView(label("Model", 13f, mute))
        modelBox = field("gemini-flash-latest", 1, false)
        root.addView(modelBox)
        root.addView(label("About me (Max reads this every time)", 13f, mute))
        aboutBox = field("e.g. I live in a studio apartment in Linz, Austria. I am a master's student at JKU.", 3, false)
        root.addView(aboutBox)
        wakeBox = CheckBox(this)
        wakeBox.text = "\"Hey Max\" wake word (listens on this phone only)"
        wakeBox.setTextColor(ink)
        root.addView(wakeBox)
        speakBox = CheckBox(this)
        speakBox.text = "Speak answers aloud (off = short on-screen note)"
        speakBox.setTextColor(ink)
        root.addView(speakBox)
        root.addView(button("Save") { save() })

        root.addView(label("Control", 18f, acc, true))
        root.addView(button("Start Max") { startMax() })
        root.addView(button("Stop Max") { stopService(Intent(this, BubbleService::class.java)) })

        root.addView(label("Quick tests", 18f, acc, true))
        root.addView(button("Test flashlight") {
            torch = !torch
            result.text = "flashlight: " + Actions(this).run("flashlight", "{\"on\":$torch}")
        })
        root.addView(button("Test open Camera") {
            result.text = "open_app: " + Actions(this).run("open_app", "{\"name\":\"Camera\"}")
        })
        result = label("", 13f, mute)
        root.addView(result)

        root.addView(label("Max never operates banking, payment or password apps, never deletes or uninstalls, and always asks before sending a message or placing a call.", 12f, mute))

        val sv = ScrollView(this)
        sv.setBackgroundColor(0xFF0B0B0B.toInt())
        sv.addView(root)
        setContentView(sv)
        load()
    }

    private fun load() {
        keyBox.setText(prefs.getString("key", ""))
        modelBox.setText(prefs.getString("model", ""))
        aboutBox.setText(prefs.getString("about", ""))
        wakeBox.isChecked = prefs.getBoolean("wake", true)
        speakBox.isChecked = prefs.getBoolean("speak", true)
    }

    private fun save() {
        prefs.edit()
            .putString("key", keyBox.text.toString().trim())
            .putString("model", modelBox.text.toString().trim())
            .putString("about", aboutBox.text.toString().trim())
            .putBoolean("wake", wakeBox.isChecked)
            .putBoolean("speak", speakBox.isChecked)
            .apply()
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
    }

    private fun startMax() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Do step 1 first", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, BubbleService::class.java))
    }

    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(packageName)
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun mark(ok: Boolean, t: String) = (if (ok) "[OK]  " else "[ ]   ") + t + "\n"

    private fun refresh() {
        val sb = StringBuilder()
        sb.append(mark(Settings.canDrawOverlays(this), "Display over other apps"))
        sb.append(mark(has(Manifest.permission.RECORD_AUDIO), "Microphone"))
        sb.append(mark(has(Manifest.permission.READ_CONTACTS), "Contacts"))
        sb.append(mark(has(Manifest.permission.SEND_SMS), "SMS"))
        sb.append(mark(has(Manifest.permission.CALL_PHONE), "Calls"))
        sb.append(mark(a11yOn(), "Accessibility (tap, type, close apps)"))
        sb.append(mark(BubbleService.instance != null, "Max is running"))
        status.text = sb.toString()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        if (Settings.canDrawOverlays(this) && BubbleService.instance == null) {
            try { startForegroundService(Intent(this, BubbleService::class.java)) } catch (e: Exception) { }
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        save()
    }
}
