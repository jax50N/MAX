package com.jaxson.max

import android.animation.ValueAnimator
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.*
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

class MaxService : Service(), RecognitionListener, TextToSpeech.OnInitListener {
    private val main = Handler(Looper.getMainLooper())
    private val wakeStrip = Regex("^(hey )?(max|maks|maxx|mac|macs|mex|mags|marks|maxs)\\b[ ,.]*")
    private lateinit var wm: WindowManager
    private lateinit var orb: OrbView
    private lateinit var lp: WindowManager.LayoutParams
    private var rec: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var anim: ValueAnimator? = null
    private var started = false
    private var running = true
    private var busy = false
    private var awaiting = false
    private var homeX = 0
    private var homeY = 0
    private var size = 0

    // offline silent wake-word
    private var vosk: SpeechService? = null
    private var model: Model? = null
    private var loadingModel = false
    private var triggered = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun cornerY() = resources.displayMetrics.heightPixels - size - dp(140)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        if (!started) {
            started = true
            tts = TextToSpeech(this, this)
            setupOrb()
            startWake()
        }
        return START_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("max", "MAX", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "max")
            .setContentTitle("MAX is listening")
            .setContentText("Say \"Max\", wait, then speak")
            .setSmallIcon(R.drawable.ic_orb).build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts?.language = Locale.getDefault()
    }

    // ---------- orb ----------
    private fun setupOrb() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        size = dp(84)
        orb = OrbView(this)
        homeX = (resources.displayMetrics.widthPixels - size) / 2
        homeY = dp(36)
        lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = homeX; y = homeY }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        orb.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    anim?.cancel()
                    sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) { lp.x = ox + dx; lp.y = oy + dy; wm.updateViewLayout(orb, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) { if (!busy) activate() }
                    else if (!busy) { homeX = lp.x; homeY = lp.y }
                }
            }
            true
        }
        wm.addView(orb, lp)
    }

    private fun moveTo(x: Int, y: Int) {
        anim?.cancel()
        val sx = lp.x; val sy = lp.y
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                lp.x = (sx + (x - sx) * f).toInt()
                lp.y = (sy + (y - sy) * f).toInt()
                try { wm.updateViewLayout(orb, lp) } catch (_: Exception) {}
            }
            start()
        }
    }

    // ---------- silent wake word (Vosk, offline, no beeps) ----------
    private fun startWake() {
        if (!running || busy || awaiting || vosk != null) return
        if (!Prefs.always(this)) return
        val m = model
        if (m == null) {
            if (loadingModel) return
            loadingModel = true
            Prefs.log(this, "loading wake model...")
            StorageService.unpack(this, "model-en-us", "model",
                { mdl: Model -> main.post { model = mdl; loadingModel = false; Prefs.log(this, "wake model ready"); startWake() } },
                { e: IOException -> main.post { loadingModel = false; Prefs.log(this, "model error: ${e.message}") } })
            return
        }
        try {
            triggered = false
            val r = Recognizer(m, 16000.0f, "[\"max\", \"[unk]\"]")
            val s = SpeechService(r, 16000.0f)
            s.startListening(object : org.vosk.android.RecognitionListener {
                override fun onPartialResult(h: String?) = wakeHeard(h)
                override fun onResult(h: String?) = wakeHeard(h)
                override fun onFinalResult(h: String?) {}
                override fun onError(e: Exception?) { Prefs.log(this@MaxService, "wake error: ${e?.message}") }
                override fun onTimeout() {}
            })
            vosk = s
        } catch (e: Exception) {
            Prefs.log(this, "wake start failed: ${e.message}")
            main.postDelayed({ startWake() }, 3000)
        }
    }

    private fun wakeHeard(h: String?) {
        if (h != null && !triggered && h.contains("max")) {
            triggered = true
            main.post { onWake() }
        }
    }

    private fun stopWake() {
        vosk?.let { try { it.stop(); it.shutdown() } catch (_: Exception) {} }
        vosk = null
    }

    private fun onWake() {
        if (busy || awaiting) return
        stopWake()
        awaiting = true
        orb.state = OrbView.State.LISTENING
        main.postDelayed({ listen() }, 250)
    }

    // ---------- command listening (Google recognizer, only after wake/tap) ----------
    private fun speak(t: String) {
        if (ttsReady && t.isNotBlank()) tts?.speak(t, TextToSpeech.QUEUE_ADD, null, System.nanoTime().toString())
    }

    private fun whenQuiet(then: () -> Unit) {
        main.postDelayed({ if (tts?.isSpeaking == true) whenQuiet(then) else then() }, 500)
    }

    private fun activate() {          // tap on orb
        stopWake()
        rec?.cancel()
        awaiting = true
        orb.state = OrbView.State.LISTENING
        speak("Yes?")
        whenQuiet { listen() }
    }

    private fun listen() {
        if (!running || busy || !awaiting) return
        main.post {
            try {
                rec?.destroy()
                rec = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                rec?.startListening(i)
            } catch (e: Exception) {
                awaiting = false
                orb.state = OrbView.State.IDLE
                whenQuiet { startWake() }
            }
        }
    }

    override fun onResults(b: Bundle?) {
        val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase() ?: ""
        if (text.isNotBlank()) Prefs.log(this, "heard: $text")
        awaiting = false
        val cmd = wakeStrip.replace(text, "").trim()
        if (cmd.isEmpty()) {
            orb.state = OrbView.State.IDLE
            whenQuiet { startWake() }
        } else run(cmd)
    }

    override fun onError(code: Int) {
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopSelf(); return }
        awaiting = false
        orb.state = OrbView.State.IDLE
        whenQuiet { startWake() }
    }

    override fun onRmsChanged(rms: Float) { orb.level = ((rms + 2f) / 12f).coerceIn(0f, 1f) }
    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(p: Bundle?) {}
    override fun onEvent(t: Int, p: Bundle?) {}

    // ---------- agent ----------
    private fun run(cmd: String) {
        busy = true
        orb.state = OrbView.State.THINKING
        orb.animate().scaleX(0.7f).scaleY(0.7f).setDuration(300).start()
        moveTo(dp(12), cornerY())
        Thread {
            try { agent(cmd) } catch (e: Exception) {
                Prefs.log(this, "ERROR: ${e.message}")
                speak("Sorry. " + (e.message ?: "Error").take(80))
            }
            main.post { finish() }
        }.start()
    }

    private fun agent(cmd: String) {
        val acts = Actions(this)
        Regex("^(?:please )?(?:open|launch|start) (.+?)(?: app)?$").find(cmd)?.let {
            val r = acts.openApp(it.groupValues[1])
            Prefs.log(this, "open_app -> $r")
            speak(if (r.startsWith("opened")) "Opening ${it.groupValues[1]}" else r)
            return
        }
        Regex("^(?:please )?call (.+)$").find(cmd)?.let {
            val r = acts.call(it.groupValues[1])
            Prefs.log(this, "call -> $r")
            speak(if (r == "calling") "Calling ${it.groupValues[1]}" else r)
            return
        }
        val hist = ArrayList<String>()
        for (step in 1..8) {
            val screen = MaxAccessibilityService.instance?.dumpScreen()
                ?: "(accessibility service is OFF - cannot see screen)"
            val r = Brain.ask(this, cmd, hist, screen)
            speak(r.optString("say", ""))
            val arr = r.optJSONArray("actions") ?: JSONArray()
            main.post { orb.state = OrbView.State.WORKING }
            for (i in 0 until minOf(arr.length(), 5)) {
                val a = arr.getJSONObject(i)
                val res = acts.run(a)
                Prefs.log(this, "$a -> $res")
                hist.add("$a -> $res")
                Thread.sleep(900)
            }
            if (r.optBoolean("done", true)) break
            Thread.sleep(800)
        }
    }

    private fun finish() {
        busy = false
        orb.state = OrbView.State.IDLE
        orb.animate().scaleX(1f).scaleY(1f).setDuration(300).start()
        moveTo(homeX, homeY)
        whenQuiet { startWake() }
    }

    override fun onDestroy() {
        running = false
        stopWake()
        try { model?.close() } catch (_: Exception) {}
        anim?.cancel()
        try { wm.removeView(orb) } catch (_: Exception) {}
        rec?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
