package com.jaxson.bubbleai

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * Max: a floating face, no chat box. Say "Hey Max" (or tap the face), speak, and it acts and answers aloud.
 * The thinking happens in a hidden web page (brain.html) so it can be updated without reinstalling.
 */
class BubbleService : Service() {

    companion object {
        @Volatile var instance: BubbleService? = null
    }

    private lateinit var wm: WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val face = FaceRenderer()

    private var bubbleView: OrbView? = null
    private var bubbleLp: LP? = null
    private var brain: WebView? = null
    private var recognizer: SpeechRecognizer? = null
    private var glide: ValueAnimator? = null

    private val actions by lazy { Actions(this) }
    private val prefs by lazy { getSharedPreferences("bubble", MODE_PRIVATE) }
    private val wake by lazy { WakeWord(this) { ui.post { startListeningNow() } } }

    private var busy = false
    private var docked = false
    private var homeX = 0
    private var homeY = 0
    private var maxH = 0

    private var capturing = false
    private var captureDeadline = 0L
    private var speaking = false
    private var speakDeadline = 0L
    private var expectNext = false
    private var hasMicType = false
    private var lastMicTry = 0L
    private var tts: TextToSpeech? = null

    private val tick = object : Runnable {
        override fun run() { wakeTick(); ui.postDelayed(this, 4000) }
    }
    private val sleepR = Runnable {
        if (!busy && !capturing && !speaking && bubbleView?.ringMode == 0) face.setMood("sleep")
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        createBrain()
        createBubble()
        ui.postDelayed(tick, 2500)
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (i?.action == "STOP") stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        ui.removeCallbacksAndMessages(null)
        glide?.cancel()
        wake.release()
        tts?.shutdown(); tts = null
        recognizer?.destroy(); recognizer = null
        bubbleView?.let { wm.removeView(it) }
        brain?.let { wm.removeView(it); it.destroy() }
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- foreground notification ----------
    private fun startAsForeground() {
        val ch = "bubble"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(ch, "Max", NotificationManager.IMPORTANCE_MIN))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, BubbleService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE
        )
        val action = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Stop", stop
        ).build()
        val n = Notification.Builder(this, ch)
            .setContentTitle("Max is on")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .addAction(action).build()
        if (Build.VERSION.SDK_INT >= 34) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (mic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            try {
                startForeground(1, n, type)
                hasMicType = mic
            } catch (e: Exception) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                hasMicType = false
            }
        } else {
            startForeground(1, n)
            hasMicType = true
        }
    }

    // ---------- face ----------
    private fun resetSleep() { ui.removeCallbacks(sleepR); ui.postDelayed(sleepR, 45000) }

    private fun setMood(m: String) {
        face.setMood(m)
        bubbleView?.invalidate()
        resetSleep()
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
    }

    fun remind(text: String) {
        ui.post {
            setMood("wow")
            bubbleView?.ringMode = 2
            sayAloud("Reminder. $text", false)
        }
    }

    // ---------- size helpers ----------
    private fun areaW() = resources.displayMetrics.widthPixels

    private fun areaH(): Int {
        val h = resources.displayMetrics.heightPixels
        if (h > maxH) maxH = h
        return maxH
    }

    // ---------- the floating face ----------
    @SuppressLint("ClickableViewAccessibility")
    private fun createBubble() {
        val v = OrbView(this, face)
        val size = dp(72)
        val lp = LP(
            size, size, LP.TYPE_APPLICATION_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = areaW() - size - dp(4)
            y = dp(260)
        }
        ObjectAnimator.ofFloat(v, "translationY", 0f, -dp(3).toFloat()).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }

        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false; var longFired = false
        val longR = Runnable {
            longFired = true
            buzz()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false; longFired = false
                    ui.postDelayed(longR, 700)
                    if (face.mood == "sleep") setMood("wow") else resetSleep()
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx
                    val my = e.rawY - dy
                    if (abs(mx) + abs(my) > dp(6)) { moved = true; ui.removeCallbacks(longR) }
                    if (moved) {
                        lp.x = (sx + mx.toInt()).coerceIn(0, areaW() - size)
                        lp.y = (sy + my.toInt()).coerceIn(0, areaH() - size)
                        docked = false
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    ui.removeCallbacks(longR)
                    if (!moved && !longFired) onOrbTap()
                    else if (moved) {
                        val tx = if (lp.x + size / 2 < areaW() / 2) dp(4) else areaW() - size - dp(4)
                        glideTo(tx, lp.y, 250)
                    }
                }
                MotionEvent.ACTION_CANCEL -> ui.removeCallbacks(longR)
            }
            true
        }
        wm.addView(v, lp)
        bubbleView = v
        bubbleLp = lp
        resetSleep()
    }

    private fun glideTo(x: Int, y: Int, dur: Long) {
        val lp = bubbleLp ?: return
        val v = bubbleView ?: return
        glide?.cancel()
        val x0 = lp.x
        val y0 = lp.y
        glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                val f = it.animatedValue as Float
                lp.x = x0 + ((x - x0) * f).toInt()
                lp.y = y0 + ((y - y0) * f).toInt()
                if (v.isAttachedToWindow) wm.updateViewLayout(v, lp)
            }
            start()
        }
    }

    private fun dockOrb() {
        val lp = bubbleLp ?: return
        if (!docked) { homeX = lp.x; homeY = lp.y; docked = true }
        glideTo(dp(10), areaH() - dp(72) - dp(14), 480)
    }

    private fun maybeGoHome() {
        if (docked && !busy && !speaking && !capturing) {
            docked = false
            glideTo(homeX, homeY, 480)
        }
    }

    // ---------- hidden brain page ----------
    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun createBrain() {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        val remote = "https://jax50n.github.io/The-personal-AI/brain.html"
        val local = "https://appassets.androidplatform.net/assets/brain.html"
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest) =
                    loader.shouldInterceptRequest(r.url)
                override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (r.isForMainFrame && r.url.toString() == remote) view.loadUrl(local)
                }
            }
            addJavascriptInterface(Bridge(), "Android")
            loadUrl(remote)
        }
        val lp = LP(
            1, 1, LP.TYPE_APPLICATION_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        wm.addView(web, lp)
        brain = web
        Thread { actions.warm() }.start()
    }

    private fun js(code: String) { brain?.evaluateJavascript(code, null) }

    inner class Bridge {
        @JavascriptInterface fun listen() { ui.post { startListeningNow() } }
        @JavascriptInterface fun mood(m: String) { ui.post { setMood(m) } }
        @JavascriptInterface fun work(on: Boolean, dock: Boolean) { ui.post { onWork(on, dock) } }
        @JavascriptInterface fun run(name: String, args: String): String = actions.run(name, args)
        @JavascriptInterface fun speak(text: String, expect: Boolean) { ui.post { sayAloud(text, expect) } }
        @JavascriptInterface fun newTurn() { actions.turn = actions.turn + 1 }
        @JavascriptInterface fun getKey(): String = prefs.getString("key", "") ?: ""
        @JavascriptInterface fun getModel(): String = prefs.getString("model", "") ?: ""
        @JavascriptInterface fun getAbout(): String = prefs.getString("about", "") ?: ""
        @JavascriptInterface fun version(): String =
            try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
    }

    // ---------- task state ----------
    private fun onWork(on: Boolean, dock: Boolean) {
        busy = on
        val bv = bubbleView ?: return
        if (on) {
            bv.ringMode = 1
            if (dock) dockOrb()
        } else {
            bv.ringMode = 0
            ui.postDelayed({ maybeGoHome() }, 1200)
        }
    }

    // ---------- listening ----------
    private fun wakeOn(): Boolean = prefs.getBoolean("wake", true)

    private fun wakeTick() {
        val now = System.currentTimeMillis()
        if (capturing && now > captureDeadline) capturing = false
        if (speaking && now > speakDeadline) { speaking = false; setMood("smile") }
        if (!wakeOn()) { wake.stop(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (Build.VERSION.SDK_INT >= 34 && !hasMicType && now - lastMicTry > 60000) {
            lastMicTry = now
            startAsForeground()
        }
        if (capturing || speaking) { wake.stop(); return }
        if (!wake.hasModel()) { wake.prepare(); return }
        wake.start()
    }

    private fun onOrbTap() {
        if (speaking) {
            tts?.stop(); speaking = false; expectNext = false
            setMood("smile")
            return
        }
        if (busy) return
        startListeningNow()
    }

    private fun startListeningNow() {
        if (capturing) return
        wake.stop()
        tts?.stop(); speaking = false
        buzz()
        setMood("wow")
        bubbleView?.ringMode = 2
        beginVoice()
    }

    private fun endCapture() {
        capturing = false
        if (!busy) bubbleView?.ringMode = 0
    }

    private fun beginVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            endCapture()
            Toast.makeText(this, "Open the Max app and allow the microphone", Toast.LENGTH_LONG).show()
            setMood("sad")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            endCapture()
            Toast.makeText(this, "No speech recognition service on this phone", Toast.LENGTH_LONG).show()
            setMood("sad")
            return
        }
        wake.stop()
        capturing = true
        captureDeadline = System.currentTimeMillis() + 15000
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { setMood("wow") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(e: Int) { endCapture(); js("window.onVoiceError&&onVoiceError('nothing heard')") }
                override fun onResults(b: Bundle?) {
                    endCapture()
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    js("window.onVoiceResult&&onVoiceResult(" + JSONObject.quote(t) + ")")
                }
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            )
        }
    }

    // ---------- speaking ----------
    private fun afterSpeech() {
        speaking = false
        setMood("smile")
        if (expectNext) { expectNext = false; startListeningNow() } else maybeGoHome()
    }

    private fun sayAloud(text: String, expect: Boolean) {
        if (text.isBlank()) { if (expect) startListeningNow(); return }
        wake.stop()
        if (!prefs.getBoolean("speak", true)) {
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
            setMood("grin")
            expectNext = expect
            ui.postDelayed({ afterSpeech() }, 1800)
            return
        }
        speaking = true
        expectNext = expect
        speakDeadline = System.currentTimeMillis() + text.length * 90L + 6000L
        setMood("talk")
        val say = text.take(1500)
        if (tts == null) {
            tts = TextToSpeech(this) { st ->
                ui.post {
                    if (st == TextToSpeech.SUCCESS) {
                        tts?.setLanguage(Locale.UK)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { ui.post { afterSpeech() } }
                            override fun onError(id: String?) { ui.post { afterSpeech() } }
                        })
                        tts?.speak(say, TextToSpeech.QUEUE_FLUSH, null, "max")
                    } else {
                        afterSpeech()
                    }
                }
            }
        } else {
            tts?.speak(say, TextToSpeech.QUEUE_FLUSH, null, "max")
        }
    }
}
