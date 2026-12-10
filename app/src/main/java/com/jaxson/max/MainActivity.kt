package com.jaxson.max

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Setup screen. Everything Max needs is switched on from here. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var keyEt: EditText
    private lateinit var modelEt: EditText
    private lateinit var nameEt: EditText
    private lateinit var langEt: EditText
    private lateinit var ccEt: EditText
    private lateinit var aboutEt: EditText
    private lateinit var personaEt: EditText
    private lateinit var confirmSw: Switch
    private lateinit var shareSw: Switch

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(s: String, size: Float = 14f, color: String = "#BBBBBB", bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(Color.parseColor(color))
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        t.setPadding(0, dp(6), 0, dp(2))
        return t
    }

    private fun edit(hint: String, value: String, multiline: Boolean = false, secret: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        e.setTextColor(Color.WHITE)
        e.setHintTextColor(Color.parseColor("#666666"))
        if (multiline) {
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            e.minLines = 3
            e.gravity = Gravity.TOP
        } else {
            e.inputType = InputType.TYPE_CLASS_TEXT or
                (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_NORMAL)
            e.setSingleLine(true)
        }
        return e
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.setOnClickListener { onClick() }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(48), dp(20), dp(40))
        col.setBackgroundColor(Color.BLACK)

        col.addView(label("MAX", 38f, "#6CF0FF", true))
        col.addView(label("say \"Max\", feel the buzz, then talk.", 14f, "#888888"))

        status = label("", 14f, "#DDDDDD")
        status.setPadding(0, dp(16), 0, dp(8))
        col.addView(status)

        col.addView(button("1. Grant permissions") { askPermissions() })
        col.addView(button("2. Allow orb (display over apps)") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
        })
        col.addView(button("3. Turn on Accessibility (screen control)") {
            Toast.makeText(
                this,
                "Find Max, switch it on. If greyed out: App info > menu > Allow restricted settings.",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(button("4. Don't let battery saver kill me") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
        })

        col.addView(label("Gemini API key (free at aistudio.google.com/apikey)", 13f, "#888888"))
        keyEt = edit("paste key", prefs.apiKey, secret = true)
        col.addView(keyEt)

        col.addView(label("Gemini model", 13f, "#888888"))
        modelEt = edit("gemini-2.5-flash", prefs.model)
        col.addView(modelEt)

        col.addView(label("Your name", 13f, "#888888"))
        nameEt = edit("name", prefs.userName)
        col.addView(nameEt)

        col.addView(label("Speech language (en-IN, ml-IN, hi-IN, de-AT ...)", 13f, "#888888"))
        langEt = edit("en-IN", prefs.speechLang)
        col.addView(langEt)

        col.addView(label("Default country code for numbers without one", 13f, "#888888"))
        ccEt = edit("91", prefs.countryCode)
        col.addView(ccEt)

        col.addView(label("About you (Max reads this every time)", 13f, "#888888"))
        aboutEt = edit("about you", prefs.aboutMe, multiline = true)
        col.addView(aboutEt)

        col.addView(label("Max's personality (edit freely)", 13f, "#888888"))
        personaEt = edit("personality", prefs.persona, multiline = true)
        col.addView(personaEt)

        confirmSw = Switch(this)
        confirmSw.text = "Ask me before calls and messages (off = instant)"
        confirmSw.setTextColor(Color.WHITE)
        confirmSw.isChecked = prefs.confirmSensitive
        confirmSw.setPadding(0, dp(12), 0, dp(12))
        col.addView(confirmSw)

        shareSw = Switch(this)
        shareSw.text = "Let Max see contact names and app list (sent to Gemini, never numbers)"
        shareSw.setTextColor(Color.WHITE)
        shareSw.isChecked = prefs.shareLists
        shareSw.setPadding(0, dp(8), 0, dp(12))
        col.addView(shareSw)

        col.addView(button("Save") { save(); toast("Saved") })
        col.addView(button("START MAX") { startMax() })
        col.addView(button("Stop Max") {
            stopService(Intent(this, MaxService::class.java))
            status.postDelayed({ refresh() }, 500)
        })

        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.BLACK)
        sv.addView(col)
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun save() {
        prefs.apiKey = keyEt.text.toString()
        prefs.model = modelEt.text.toString()
        prefs.userName = nameEt.text.toString()
        prefs.speechLang = langEt.text.toString()
        prefs.countryCode = ccEt.text.toString()
        prefs.aboutMe = aboutEt.text.toString()
        prefs.persona = personaEt.text.toString()
        prefs.confirmSensitive = confirmSw.isChecked
        prefs.shareLists = shareSw.isChecked
    }

    private fun askPermissions() {
        val perms = ArrayList<String>()
        perms.add(Manifest.permission.RECORD_AUDIO)
        perms.add(Manifest.permission.READ_CONTACTS)
        perms.add(Manifest.permission.CALL_PHONE)
        perms.add(Manifest.permission.SEND_SMS)
        perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun startMax() {
        save()
        if (!has(Manifest.permission.RECORD_AUDIO)) {
            toast("Grant permissions first (step 1)")
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("Allow the orb first (step 2)")
            return
        }
        if (prefs.apiKey.isEmpty()) toast("No Gemini key yet. Max will nag you out loud.")
        startForegroundService(Intent(this, MaxService::class.java))
        status.postDelayed({ refresh() }, 800)
    }

    private fun refresh() {
        val sb = StringBuilder()
        fun row(ok: Boolean, s: String) {
            sb.append(if (ok) "✔  " else "✖  ").append(s).append('\n')
        }
        row(has(Manifest.permission.RECORD_AUDIO), "Microphone")
        row(has(Manifest.permission.READ_CONTACTS), "Contacts")
        row(has(Manifest.permission.CALL_PHONE), "Calls")
        row(has(Manifest.permission.ANSWER_PHONE_CALLS), "End / answer calls")
        row(has(Manifest.permission.SEND_SMS), "SMS")
        row(Settings.canDrawOverlays(this), "Orb over apps")
        row(MaxAccessibilityService.instance != null, "Accessibility (screen control)")
        row(MaxService.running, "Max is running")
        status.text = sb.toString()
    }
}
