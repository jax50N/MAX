package com.jaxson.max

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val bg = 0xFF0A0E17.toInt()
    private val cardC = 0xFF121826.toInt()
    private val line = 0xFF1F2A40.toInt()
    private val txt = 0xFFE8EEF9.toInt()
    private val sub = 0xFF8A97B0.toInt()
    private val accent = 0xFF00E5FF.toInt()
    private val good = 0xFF69F0AE.toInt()
    private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    private lateinit var key: EditText
    private lateinit var model: EditText
    private lateinit var cc: EditText
    private lateinit var always: Switch
    private lateinit var voice: Switch
    private lateinit var stateTitle: TextView
    private lateinit var stateSub: TextView
    private lateinit var mainBtn: Button
    private lateinit var setupBox: LinearLayout
    private lateinit var logv: TextView
    private val ui = Handler(Looper.getMainLooper())

    private class Step(val title: String, val desc: String, val ok: Boolean, val optional: Boolean = false, val act: () -> Unit)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bgShape(color: Int, r: Int = 16, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun tv(t: String, size: Float = 14f, color: Int = txt, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun cardView() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bgShape(cardC, 18, line)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) }
    }

    private fun pill(t: String, primary: Boolean = true, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 14f; stateListAnimator = null
        setTextColor(if (primary) 0xFF03121A.toInt() else accent)
        background = bgShape(if (primary) accent else 0, 22, if (primary) 0 else accent)
        minHeight = 0; minimumHeight = 0
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { f() }
    }

    private fun field(h: String, v: String, pwd: Boolean = false) = EditText(this).apply {
        hint = h; setText(v); setSingleLine()
        setTextColor(txt); setHintTextColor(sub); textSize = 14f
        background = bgShape(0xFF0D1320.toInt(), 12, line)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (pwd) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
    }

    private fun sw(t: String, on: Boolean) = Switch(this).apply {
        text = t; isChecked = on; setTextColor(txt); textSize = 14f
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(28), dp(16), dp(32))
            setBackgroundColor(bg)
        }

        // header
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
        })
        head.addView(tv("MAX", 30f, txt, true))
        root.addView(head)
        root.addView(tv("Your personal voice assistant", 13f, sub))

        // status
        val statusCard = cardView()
        stateTitle = tv("", 20f, txt, true)
        stateSub = tv("", 13f, sub)
        mainBtn = pill("Start") { toggle() }
        mainBtn.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) }
        statusCard.addView(stateTitle); statusCard.addView(stateSub); statusCard.addView(mainBtn)
        root.addView(statusCard)

        // setup
        val setupCard = cardView()
        setupCard.addView(tv("Setup", 16f, txt, true))
        setupBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setupCard.addView(setupBox)
        root.addView(setupCard)

        // AI
        val aiCard = cardView()
        aiCard.addView(tv("AI brain", 16f, txt, true))
        aiCard.addView(tv("Free key: aistudio.google.com", 12f, sub))
        key = field("Gemini API key", Prefs.key(this), true)
        model = field("Model", Prefs.model(this))
        cc = field("Default country code (91 = India)", Prefs.cc(this))
        aiCard.addView(key); aiCard.addView(model); aiCard.addView(cc)
        val test = pill("Test AI", false) { testAi() }
        test.layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(10) }
        aiCard.addView(test)
        root.addView(aiCard)

        // preferences
        val prefCard = cardView()
        prefCard.addView(tv("Preferences", 16f, txt, true))
        always = sw("Always listen for \"Max\" (off = tap the orb)", Prefs.always(this))
        voice = sw("Speak replies", Prefs.voice(this))
        always.setOnCheckedChangeListener { _, _ -> saveAll(); poke() }
        voice.setOnCheckedChangeListener { _, _ -> saveAll() }
        prefCard.addView(always); prefCard.addView(voice)
        root.addView(prefCard)

        // examples
        val helpCard = cardView()
        helpCard.addView(tv("Try saying", 16f, txt, true))
        helpCard.addView(tv(
            "Say \"Max\", wait for the beep, then:\n" +
                "• open YouTube\n• call Mom\n• WhatsApp Sam I'll be late\n• turn on the flashlight\n" +
                "• set a timer for 10 minutes\n• what is on my screen?\n• open Settings and turn on Bluetooth", 13f, sub
        ).apply { setPadding(0, dp(6), 0, 0) })
        root.addView(helpCard)

        // log
        val logCard = cardView()
        logCard.addView(tv("Activity log", 16f, txt, true))
        logv = tv("", 11f, sub).apply { typeface = Typeface.MONOSPACE; setPadding(0, dp(6), 0, dp(6)) }
        logCard.addView(logv)
        val logRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        logRow.addView(pill("Refresh", false) { refresh() })
        logRow.addView(pill("Clear", false) { Prefs.clearLog(this); refresh() }.apply {
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) }
        })
        logCard.addView(logRow)
        root.addView(logCard)

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(root) })
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { saveAll(); super.onPause() }

    private fun saveAll() =
        Prefs.save(this, key.text.toString(), model.text.toString(), cc.text.toString(), always.isChecked, voice.isChecked)

    private fun poke() {
        if (MaxService.isRunning) startService(Intent(this, MaxService::class.java).setAction("REFRESH"))
    }

    private fun toggle() {
        if (MaxService.isRunning) {
            stopService(Intent(this, MaxService::class.java))
        } else {
            if (key.text.isBlank()) { toast("Paste your Gemini key first"); return }
            saveAll()
            startForegroundService(Intent(this, MaxService::class.java))
        }
        ui.postDelayed({ refresh() }, 600)
    }

    private fun testAi() {
        saveAll()
        toast("Testing...")
        Thread {
            val m = try {
                Brain.ask(this, "Say hello in three words", emptyList(), "(test)").optString("say", "(no reply)")
            } catch (e: Exception) { "Failed: ${e.message}" }
            ui.post { toast(m); Prefs.log(this, "AI test: $m"); refresh() }
        }.start()
    }

    private fun steps(): List<Step> {
        val micPerms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) micPerms.add(Manifest.permission.POST_NOTIFICATIONS)
        val pm = getSystemService(PowerManager::class.java)
        return listOf(
            Step("Microphone", "Hear \"Max\" and your commands", granted(Manifest.permission.RECORD_AUDIO)) {
                requestPermissions(micPerms.toTypedArray(), 1)
            },
            Step("Calls and contacts", "Call people, find contacts, WhatsApp",
                granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.READ_CONTACTS)) {
                requestPermissions(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS), 2)
            },
            Step("Display over apps", "Show the floating orb", Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Step("Screen access", "Read the screen, tap, type, scroll", MaxAccessibilityService.instance != null) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            Step("Unrestricted battery", "Keeps MAX alive in the background",
                pm.isIgnoringBatteryOptimizations(packageName), true) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        )
    }

    private fun row(s: Step): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(8))
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            addView(tv(s.title + if (s.optional) " (optional)" else "", 15f, txt, true))
            addView(tv(s.desc, 12f, sub))
        }
        addView(col)
        if (s.ok) addView(tv("✓", 20f, good, true)) else addView(pill("Allow", true) { s.act() })
    }

    private fun refresh() {
        val st = steps()
        setupBox.removeAllViews()
        st.forEach { setupBox.addView(row(it)) }
        val ready = st.filter { !it.optional }.all { it.ok }
        val on = MaxService.isRunning
        stateTitle.text = if (on) "MAX is running" else "MAX is stopped"
        stateTitle.setTextColor(if (on) good else txt)
        stateSub.text = when {
            on -> if (always.isChecked) "Say \"Max\" or tap the orb" else "Tap the orb to talk"
            ready -> "Ready to start"
            else -> "Finish setup below"
        }
        mainBtn.text = if (on) "Stop" else "Start"
        mainBtn.isEnabled = on || ready
        mainBtn.alpha = if (on || ready) 1f else 0.4f
        logv.text = Prefs.readLog(this).ifBlank { "No activity yet" }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
