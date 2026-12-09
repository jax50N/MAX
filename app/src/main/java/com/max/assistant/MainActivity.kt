package com.max.assistant

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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

/** One screen: status + one big button that walks you through setup, then Brain / Voice / Memory. */
class MainActivity : Activity() {
    private class Step(
        val title: String,
        val desc: () -> String,
        val optional: Boolean,
        val done: () -> Boolean,
        val go: () -> Unit
    )

    private lateinit var prefs: Prefs
    private lateinit var mem: MemoryStore
    private lateinit var statusLine: TextView
    private lateinit var wakeLine: TextView
    private lateinit var mainBtn: Button
    private lateinit var steps: LinearLayout
    private lateinit var memBox: LinearLayout
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateStatus()
            ui.postDelayed(this, 1000)
        }
    }

    private val runtimePerms = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.ANSWER_PHONE_CALLS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.POST_NOTIFICATIONS
    )

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun missingPerms(): List<String> = runtimePerms.filter { !granted(it) }
        .map { it.substringAfterLast('.').lowercase().replace('_', ' ') }
    private fun coreGranted() = granted(Manifest.permission.RECORD_AUDIO)
    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith(packageName) && it.endsWith("MaxAccessibilityService") }
    }

    private fun open(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { toast("Couldn't open that screen: ${e.message}") }
    }

    private val allSteps: List<Step> by lazy {
        listOf(
            Step("PERMISSIONS", {
                val m = missingPerms()
                if (m.isEmpty()) "Microphone, contacts, calls, texts, calendar, location, alerts: all allowed."
                else "Allow all of them. Still missing: ${m.joinToString(", ")}. If no popup appears, use OPEN APP INFO below."
            }, false, { missingPerms().isEmpty() }, { requestPermissions(runtimePerms, 1) }),
            Step("DISPLAY OVER OTHER APPS", { "Lets the orb and captions appear over other apps." }, false,
                { Settings.canDrawOverlays(this) },
                { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }),
            Step("ACCESSIBILITY", { "Lets MAX read the screen, tap, type and toggle settings. Pick 'MAX Screen Engine' and switch it on." }, false,
                { a11yOn() }, { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }),
            Step("NOTIFICATION ACCESS", { "Lets MAX read your notifications and reply. Switch on 'MAX Notification Triage'." }, false,
                { NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName) },
                { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }),
            Step("RUN IN BACKGROUND", { "Stops Android from putting MAX to sleep so 'Max' always works." }, false,
                { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) },
                { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }),
            Step("SYSTEM SETTINGS (optional)", { "Lets MAX change brightness." }, true,
                { Settings.System.canWrite(this) },
                { open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }),
            Step("DO NOT DISTURB (optional)", { "Lets MAX switch Do Not Disturb on and off." }, true,
                { getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted },
                { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        )
    }

    // ---- widgets -----------------------------------------------------------------------------

    private fun label(t: String, size: Float = 12f, color: Int = GREY, isBold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        v.typeface = if (isBold) bold else Typeface.MONOSPACE
        return v
    }

    private fun btn(t: String, filled: Boolean = false, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.typeface = bold
        b.textSize = 13f
        b.setTextColor(if (filled) BLACK else CRIMSON)
        b.stateListAnimator = null
        b.minHeight = 0
        b.minimumHeight = 0
        val bg = ChamferDrawable(if (filled) CRIMSON else BLACK, CRIMSON, dpf(10f), dpf(1.5f))
        b.background = RippleDrawable(ColorStateList.valueOf(0x66FF1E27), bg, null)
        b.setPadding(dp(16), dp(12), dp(16), dp(12))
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

    // ---- screen ------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        mem = MemoryStore(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(28), dp(20), dp(48))

        root.add(label("MAX", 44f, CRIMSON, true), 0)
        root.add(label("Say \"Max\" and ask me anything.", 12f, GREY), 0)

        statusLine = label("", 16f, HOT, true)
        wakeLine = label("", 11f, GREY)
        root.add(statusLine, 22)
        root.add(wakeLine, 4)
        mainBtn = btn("...", true) { onMain() }
        root.add(mainBtn, 14)

        root.add(label("SETUP", 13f, HOT, true), 26)
        steps = LinearLayout(this)
        steps.orientation = LinearLayout.VERTICAL
        root.add(steps, 0)
        root.add(label("Sideloaded APK on Android 13+: if Accessibility or Notification access is greyed out, open App info, tap the menu (top right), choose 'Allow restricted settings', then try again.", 11f, GREY), 12)
        root.add(btn("OPEN APP INFO") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }, 8, WRAP)

        root.add(label("BRAIN", 13f, HOT, true), 28)
        root.add(label("MAX answers questions and handles complex requests through an AI model. Paste a free key from Groq (console.groq.com) or Google AI Studio.", 11f, GREY), 6)
        val fBase = field("BASE URL (OpenAI-compatible)", prefs.baseUrl)
        val fKey = field("API KEY", prefs.apiKey, true)
        val fModel = field("CHAT MODEL", prefs.model)
        val fVision = field("VISION MODEL", prefs.visionModel)
        root.add(fBase); root.add(fKey); root.add(fModel); root.add(fVision)
        val presets = LinearLayout(this)
        presets.add(btn("GROQ") {
            fBase.setText("https://api.groq.com/openai/v1")
            fModel.setText("llama-3.3-70b-versatile")
            fVision.setText("meta-llama/llama-4-scout-17b-16e-instruct")
        }, 0, WRAP)
        presets.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        presets.add(btn("GEMINI") {
            fBase.setText("https://generativelanguage.googleapis.com/v1beta/openai")
            fModel.setText("gemini-2.5-flash")
            fVision.setText("gemini-2.5-flash")
        }, 0, WRAP)
        root.add(presets, 10)

        root.add(label("VOICE", 13f, HOT, true), 28)
        val fName = field("YOUR NAME (so MAX can use it)", prefs.userName)
        val fCc = field("DEFAULT COUNTRY CODE (for WhatsApp numbers)", prefs.countryCode)
        root.add(fName); root.add(fCc)
        val sw1 = Switch(this)
        sw1.text = "Ask follow-up questions and listen for the answer"
        sw1.setTextColor(WHITE)
        sw1.isChecked = prefs.followUp
        root.add(sw1, 12)
        val sw2 = Switch(this)
        sw2.text = "Listen for the wake word \"Max\""
        sw2.setTextColor(WHITE)
        sw2.isChecked = prefs.wakeEnabled
        root.add(sw2, 8)

        root.add(btn("SAVE SETTINGS", true) {
            prefs.baseUrl = fBase.text.toString()
            prefs.apiKey = fKey.text.toString()
            prefs.model = fModel.text.toString()
            prefs.visionModel = fVision.text.toString()
            prefs.userName = fName.text.toString()
            prefs.countryCode = fCc.text.toString()
            prefs.followUp = sw1.isChecked
            val wakeChanged = prefs.wakeEnabled != sw2.isChecked
            prefs.wakeEnabled = sw2.isChecked
            toast("Saved.")
            if (wakeChanged) restartMax()
        }, 14, WRAP)

        root.add(label("MEMORY", 13f, HOT, true), 28)
        root.add(label("What MAX remembers: notes, commands and conversations. It stays on this phone.", 11f, GREY), 6)
        root.add(btn("CLEAR MEMORY") { mem.clear(); refreshMem() }, 10, WRAP)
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
        autoStart()
        ui.post(tick)
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
        autoStart()
    }

    // ---- logic -------------------------------------------------------------------------------

    private fun startMax() {
        prefs.autoStart = true
        try {
            ContextCompat.startForegroundService(this, Intent(this, AssistantService::class.java))
            toast("MAX is starting...")
        } catch (e: Exception) {
            toast("Couldn't start: ${e.message}")
        }
    }

    private fun restartMax() {
        if (AssistantService.running) {
            stopService(Intent(this, AssistantService::class.java))
            ui.postDelayed({ startMax() }, 800)
        }
    }

    private fun autoStart() {
        if (!AssistantService.running && prefs.autoStart && coreGranted() && Settings.canDrawOverlays(this)) startMax()
    }

    private fun nextStep(): Step? = allSteps.firstOrNull { !it.optional && !it.done() }

    private fun onMain() {
        if (AssistantService.running) {
            prefs.autoStart = false
            stopService(Intent(this, AssistantService::class.java))
            toast("MAX stopped.")
            return
        }
        val n = nextStep()
        if (n != null) {
            toast(n.title)
            n.go()
            return
        }
        startMax()
    }

    private fun updateStatus() {
        val running = AssistantService.running
        statusLine.text = if (running) "ONLINE" else "OFFLINE"
        wakeLine.text = if (running) AssistantService.status else "Not running."
        val n = nextStep()
        mainBtn.text = when {
            running -> if (n != null) "STOP MAX   (setup unfinished: ${n.title.lowercase()})" else "STOP MAX"
            n != null -> "NEXT: ${n.title}"
            else -> "START MAX"
        }
    }

    private fun refresh() {
        steps.removeAllViews()
        for ((i, s) in allSteps.withIndex()) {
            val ok = s.done()
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding(dp(12), dp(10), dp(12), dp(12))
            row.background = ChamferDrawable(BLACK, if (ok) 0xFF444444.toInt() else CRIMSON, dpf(8f), dpf(1.5f))
            row.addView(label("${if (ok) "[OK]" else "[  ]"} 0${i + 1} ${s.title}", 12f, if (ok) WHITE else HOT, true))
            row.addView(label(s.desc(), 11f, GREY))
            if (!ok) row.add(btn("ENABLE") { s.go() }, 8, WRAP)
            steps.add(row)
        }
        refreshMem()
        updateStatus()
    }

    private fun refreshMem() {
        memBox.removeAllViews()
        val items = mem.recent(12)
        if (items.isEmpty()) memBox.addView(label("Nothing yet.", 11f, GREY))
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        for (m in items) memBox.add(label("${fmt.format(Date(m.ts))} [${m.kind}] ${m.text.take(140)}", 11f, WHITE), 6)
    }
}
