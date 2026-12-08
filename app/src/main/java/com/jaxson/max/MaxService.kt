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
import java.util.Locale
import kotlin.math.abs

class MaxService : Service(), RecognitionListener, TextToSpeech.OnInitListener {
    private val main = Handler(Looper.getMainLooper())
    private val wake = Regex("\\b(max|maks|maxx|mac|macs|mex|mags|marks|maxs)\\b")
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
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }

    private fun beeps(mute: Boolean) {
        val d = if (mute) android.media.AudioManager.ADJUST_MUTE else android.media.AudioManager.ADJUST_UNMUTE
        for (s in intArrayOf(android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.STREAM_SYSTEM))
            try { audio.adjustStreamVolume(s, d, 0) } catch (_: Exception) {}
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun cornerY() = resources.displayMetrics.heightPixels - size - dp(140)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        if (!started) {
            started = true
            tts = TextToSpeech(this, this)
            setupOrb()
            listen()
        }
        return START_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("max", "MAX", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "max")
            .setContentTitle("MAX is listening")
            .setContentText("Say \"Max ...\"")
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

    // ---------- voice ----------
    private fun speak(t: String) {
        if (ttsReady && t.isNotBlank()) tts?.speak(t, TextToSpeech.QUEUE_ADD, null, System.nanoTime().toString())
    }

    private fun listenWhenQuiet() {
        main.postDelayed({
            if (tts?.isSpeaking == true) listenWhenQuiet() else listen()
        }, 500)
    }

    private fun activate() {          // tap on orb
        rec?.cancel()
        awaiting = true
        orb.state = OrbView.State.LISTENING
        speak("Yes?")
        listenWhenQuiet()
    }

    private fun listen() {
        if (!running || busy) return
        if (!Prefs.always(this) && !awaiting) return
        main.post {
            try {
                beeps(true)
                rec?.destroy()
                rec = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                rec?.startListening(i)
            } catch (e: Exception) { main.postDelayed({ listen() }, 1500) }
        }
    }

    override fun onResults(b: Bundle?) {
        beeps(false)
        val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase() ?: ""
        if (text.isNotBlank()) Prefs.log(this, "heard: $text")
        if (awaiting) {
            awaiting = false
            if (text.isNotBlank()) run(text) else { orb.state = OrbView.State.IDLE; listen() }
            return
        }
        val m = wake.find(text)
        if (m == null) { listen(); return }
        val cmd = text.substring(m.range.last + 1).trim().trim(',', '.', ' ')
        if (cmd.isEmpty()) {
            awaiting = true
            orb.state = OrbView.State.LISTENING
            speak("Yes?")
            listenWhenQuiet()
        } else run(cmd)
    }

    override fun onError(code: Int) {
        beeps(false)
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopSelf(); return }
        if (awaiting) { awaiting = false; orb.state = OrbView.State.IDLE }
        main.postDelayed({ listen() }, if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 900)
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
        listenWhenQuiet()
    }

    override fun onDestroy() {
        running = false
        beeps(false)
        anim?.cancel()
        try { wm.removeView(orb) } catch (_: Exception) {}
        rec?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
