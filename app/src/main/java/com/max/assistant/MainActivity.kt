package com.max.assistant

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Command center: guided permission onboarding, orb control, cloud config, memory dashboard. */
class MainActivity : Activity() {
    private class Step(
        val title: String,
        val desc: String,
        val optional: Boolean,
        val done: () -> Boolean,
        val go: () -> Unit
    )

    private lateinit var prefs: Prefs
    private lateinit var mem: MemoryStore
    private lateinit var steps: LinearLayout
    private lateinit var memBox: LinearLayout
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val runtimePerms = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.POST_NOTIFICATIONS
    )

    private val allSteps: List<Step> by lazy {
        listOf(
            Step("OVERLAY", "Lets the orb float above other apps.", false,
                { Settings.canDrawOverlays(this) },
                { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }),
            Step("ACCESSIBILITY", "Read the screen, tap and type for you. Find 'MAX Screen Engine' and switch it on.", false,
                { a11yOn() },
                { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }),
            Step("NOTIFICATION ACCESS", "Triage notifications and draft replies. Switch on 'MAX Notification Triage'.", false,
                { NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName) },
                { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }),
            Step("MIC / CONTACTS / PHONE / ALERTS", "Voice, calling by name, and the status notification.", false,
                { runtimePerms.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } },
                { requestPermissions(runtimePerms, 1) }),
            Step("SYSTEM SETTINGS (optional)", "Lets MAX change brightness.", true,
                { Settings.System.canWrite(this) },
                { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }),
            Step("DO NOT DISTURB (optional)", "Lets MAX toggle Do Not Disturb.", true,
                { getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted },
                { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        )
    }

    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith(packageName) && it.endsWith("MaxAccessibilityService") }
    }

    private fun label(t: String, size: Float = 12f, color: Int = GREY, isBold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        v.typeface = if (isBold) bold else Typeface.MONOSPACE
        return v
    }

    private fun button(t: String, filled: Boolean = false, onClick: () -> Unit): TextView {
        val b = label(t, 12f, if (filled) BLACK else CRIMSON, true)
        b.gravity = Gravity.CENTER
        b.background = ChamferDrawable(if (filled) CRIMSON else BLACK, CRIMSON, dpf(8f), dpf(1.5f))
        b.setPadding(dp(16), dp(10), dp(16), dp(10))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun field(hint: String, value: String, secret: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setHintTextColor(GREY)
        e.setTextColor(WHITE)
        e.typeface = Typeface.MONOSPACE
        e.textSize = 13f
        e.isSingleLine = true
        e.setText(value)
        if (secret) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        return e
    }

    private fun LinearLayout.add(v: View, top: Int = 8, w: Int = MATCH) {
        addView(v, LinearLayout.LayoutParams(w, WRAP).apply { topMargin = dp(top) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        mem = MemoryStore(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(28), dp(20), dp(40))

        root.add(label("MAX", 44f, CRIMSON, true), 0)
        root.add(label("PERSONAL AI // COMMAND CENTER", 11f, GREY), 0)

        root.add(label("01 // PERMISSIONS", 13f, HOT, true), 28)
        steps = LinearLayout(this)
        steps.orientation = LinearLayout.VERTICAL
        root.add(steps, 0)
        root.add(label("Sideloaded APK on Android 13+: if Accessibility or Notification access is greyed out, open App info, tap the menu at top right, choose 'Allow restricted settings', then retry.", 11f, GREY), 12)
        root.add(button("OPEN APP INFO") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }, 8, WRAP)

        root.add(label("02 // ORB", 13f, HOT, true), 28)
        val orbRow = LinearLayout(this)
        orbRow.add(button("LAUNCH ORB", true) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant the overlay permission first.", Toast.LENGTH_SHORT).show()
            } else {
                ContextCompat.startForegroundService(this, Intent(this, OrbService::class.java))
            }
        }, 0, WRAP)
        orbRow.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        orbRow.add(button("STOP ORB") { stopService(Intent(this, OrbService::class.java)) }, 0, WRAP)
        root.add(orbRow, 8)
        root.add(label("Tap orb = HUD + screen snapshot. Long-press = talk. Drag = move (snaps to edge).", 11f, GREY), 8)

        root.add(label("03 // CLOUD BRAIN", 13f, HOT, true), 28)
        val fBase = field("BASE URL (OpenAI-compatible)", prefs.baseUrl)
        val fKey = field("API KEY", prefs.apiKey, true)
        val fModel = field("CHAT MODEL", prefs.model)
        val fVision = field("VISION MODEL", prefs.visionModel)
        root.add(fBase); root.add(fKey); root.add(fModel); root.add(fVision)
        val presets = LinearLayout(this)
        presets.add(button("PRESET: GROQ") {
            fBase.setText("https://api.groq.com/openai/v1")
            fModel.setText("llama-3.3-70b-versatile")
            fVision.setText("meta-llama/llama-4-scout-17b-16e-instruct")
        }, 0, WRAP)
        presets.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        presets.add(button("PRESET: GEMINI") {
            fBase.setText("https://generativelanguage.googleapis.com/v1beta/openai")
            fModel.setText("gemini-2.5-flash")
            fVision.setText("gemini-2.5-flash")
        }, 0, WRAP)
        root.add(presets, 10)
        val sw1 = Switch(this)
        sw1.text = "Speak replies aloud"
        sw1.setTextColor(WHITE)
        sw1.isChecked = prefs.autoSpeak
        sw1.setOnCheckedChangeListener { _, c -> prefs.autoSpeak = c }
        root.add(sw1, 12)
        val sw2 = Switch(this)
        sw2.text = "Continuous conversation (re-listen after reply)"
        sw2.setTextColor(WHITE)
        sw2.isChecked = prefs.continuous
        sw2.setOnCheckedChangeListener { _, c -> prefs.continuous = c }
        root.add(sw2, 8)
        root.add(button("SAVE", true) {
            prefs.baseUrl = fBase.text.toString()
            prefs.apiKey = fKey.text.toString()
            prefs.model = fModel.text.toString()
            prefs.visionModel = fVision.text.toString()
            Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
        }, 12, WRAP)

        root.add(label("04 // MEMORY", 13f, HOT, true), 28)
        val note = field("ADD A NOTE / PREFERENCE", "")
        root.add(note)
        val memRow = LinearLayout(this)
        memRow.add(button("SAVE NOTE", true) {
            mem.add("note", note.text.toString())
            note.setText("")
            refreshMem()
        }, 0, WRAP)
        memRow.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        memRow.add(button("CLEAR ALL") { mem.clear(); refreshMem() }, 0, WRAP)
        root.add(memRow, 10)
        memBox = LinearLayout(this)
        memBox.orientation = LinearLayout.VERTICAL
        root.add(memBox, 10)

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        steps.removeAllViews()
        var nextMarked = false
        for ((i, s) in allSteps.withIndex()) {
            val ok = s.done()
            val isNext = !ok && !s.optional && !nextMarked
            if (isNext) nextMarked = true
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding(dp(12), dp(10), dp(12), dp(12))
            row.background = ChamferDrawable(BLACK, if (ok) 0xFF444444.toInt() else CRIMSON, dpf(8f), dpf(1.5f))
            val mark = if (ok) "[OK]" else "[ ]"
            val next = if (isNext) "   >> NEXT" else ""
            row.addView(label("$mark 0${i + 1} ${s.title}$next", 12f, if (ok) WHITE else HOT, true))
            row.addView(label(s.desc, 11f, GREY))
            if (!ok) row.add(button("ENABLE", isNext) { s.go() }, 8, WRAP)
            steps.add(row)
        }
        refreshMem()
    }

    private fun refreshMem() {
        memBox.removeAllViews()
        val items = mem.recent(15)
        if (items.isEmpty()) memBox.addView(label("No memories yet.", 11f, GREY))
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        for (m in items) {
            memBox.add(label("${fmt.format(Date(m.ts))} [${m.kind}] ${m.text.take(140)}", 11f, WHITE), 6)
        }
    }
}
