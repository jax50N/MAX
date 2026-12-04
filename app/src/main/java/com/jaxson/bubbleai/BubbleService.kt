package com.jaxson.bubbleai

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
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
import android.graphics.Color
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
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val face = FaceRenderer()

    private var bubbleView: OrbView? = null   // small floating orb
    private var bubbleLp: LP? = null
    private var orb: OrbView? = null          // big chat card (full-size window, hidden when collapsed)
    private var orbLp: LP? = null
    private var webView: WebView? = null
    private var recognizer: SpeechRecognizer? = null

    private var expanded = false
    private var morph: ValueAnimator? = null
    private var glide: ValueAnimator? = null
    private var busy = false
    private var docked = false
    private var homeX = 0
    private var homeY = 0
    private var maxH = 0
    private val actions by lazy { Actions(this) }
    private val leaving = setOf("open_app", "open_url", "web_search", "dial", "compose_sms", "navigate", "open_settings")

    // hands-free
    private val prefs by lazy { getSharedPreferences("bubble", MODE_PRIVATE) }
    private val wake by lazy { WakeWord(this) { ui.post { onWake() } } }
    private var capturing = false
    private var captureDeadline = 0L
    private var speaking = false
    private var speakDeadline = 0L
    private var hasMicType = false
    private var lastMicTry = 0L
    private var tts: TextToSpeech? = null
    private val tick = object : Runnable {
        override fun run() { wakeTick(); ui.postDelayed(this, 4000) }
    }

    private val sleepR = Runnable {
        if (!expanded && !busy && bubbleView?.ringMode == 0) face.setMood("sleep")
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        createExpanded()
        createBubble()
        ui.postDelayed(tick, 2500)
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (i?.action == "STOP") stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        morph?.cancel(); glide?.cancel()
        wake.release()
        tts?.shutdown(); tts = null
        recognizer?.destroy(); recognizer = null
        bubbleView?.let { wm.removeView(it) }
        orb?.let { wm.removeView(it) }
        webView?.destroy(); webView = null
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- foreground notification ----------
    private fun startAsForeground() {
        val ch = "bubble"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(ch, "Bubble AI", NotificationManager.IMPORTANCE_MIN))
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

    // ---------- mood ----------
    private fun resetSleep() { ui.removeCallbacks(sleepR); ui.postDelayed(sleepR, 45000) }

    private fun setMood(m: String) {
        face.setMood(m)
        bubbleView?.invalidate()
        orb?.invalidate()
        resetSleep()
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
    }

    // ---------- size helpers ----------
    private fun areaW(): Int {
        val w = orb?.width ?: 0
        return if (w > 0) w else resources.displayMetrics.widthPixels
    }

    private fun areaH(): Int {
        val h = orb?.height ?: 0
        if (h > maxH) maxH = h
        return if (maxH > 0) maxH else resources.displayMetrics.heightPixels
    }

    // ---------- the small floating orb ----------
    @SuppressLint("ClickableViewAccessibility")
    private fun createBubble() {
        val v = OrbView(this, face, true)
        val size = dp(72)
        val lp = LP(
            size, size, LP.TYPE_APPLICATION_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - dp(4)
            y = dp(260)
        }
        ObjectAnimator.ofFloat(v, "translationY", 0f, -dp(3).toFloat()).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }

        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false
                    if (face.mood == "sleep") setMood("wow") else resetSleep()
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx
                    val my = e.rawY - dy
                    if (abs(mx) + abs(my) > dp(6)) moved = true
                    if (moved) {
                        lp.x = (sx + mx.toInt()).coerceIn(0, areaW() - size)
                        lp.y = (sy + my.toInt()).coerceIn(0, areaH() - size)
                        docked = false
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) expandOrb()
                    else {
                        val tx = if (lp.x + size / 2 < areaW() / 2) dp(4) else areaW() - size - dp(4)
                        glideTo(tx, lp.y, 250)
                    }
                }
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

    // ---------- the big chat card ----------
    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun createExpanded() {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        val remote = "https://jax50n.github.io/The-personal-AI/chat.html"
        val local = "https://appassets.androidplatform.net/assets/chat.html"
        val web = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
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
        webView = web

        val o = OrbView(this, face, false)
        o.addWeb(web)
        o.onOutside = { collapseOrb() }
        o.onBack = { collapseOrb() }
        o.alpha = 0f
        val lp = LP(
            -1, -1, LP.TYPE_APPLICATION_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        lp.softInputMode = LP.SOFT_INPUT_ADJUST_RESIZE
        wm.addView(o, lp)
        orb = o
        orbLp = lp
    }

    private fun runMorph(from: Float, to: Float, dur: Long, ip: TimeInterpolator, end: () -> Unit) {
        morph?.cancel()
        val o = orb ?: return
        morph = ValueAnimator.ofFloat(from, to).apply {
            duration = dur
            interpolator = ip
            addUpdateListener { o.p = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) { if (!cancelled) end() }
            })
            start()
        }
    }

    private fun expandOrb() {
        val o = orb ?: return
        val lp = orbLp ?: return
        val bl = bubbleLp ?: return
        val bv = bubbleView ?: return
        if (expanded) return
        glide?.cancel()
        bv.ringMode = 0
        ui.removeCallbacks(sleepR)
        tts?.stop(); speaking = false

        val ins = dp(8).toFloat()
        val size = dp(72).toFloat()
        val ty = bv.translationY
        o.startRect.set(bl.x + ins, bl.y + ins + ty, bl.x + size - ins, bl.y + size - ins + ty)

        expanded = true
        lp.flags = lp.flags and (LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE).inv()
        wm.updateViewLayout(o, lp)
        o.alpha = 1f
        bv.visibility = View.INVISIBLE
        setMood("wink")
        ui.postDelayed({ if (expanded && !busy && face.mood == "wink") setMood("smile") }, 1700)
        runMorph(o.p, 1f, 380, DecelerateInterpolator(1.8f)) {
            webView?.evaluateJavascript("window.onOpen&&onOpen()", null)
        }
    }

    private fun collapseOrb() {
        val o = orb ?: return
        val lp = orbLp ?: return
        val bv = bubbleView ?: return
        if (!expanded) return
        hideKeyboard()
        expanded = false
        runMorph(o.p, 0f, 300, AccelerateDecelerateInterpolator()) {
            o.alpha = 0f
            lp.flags = lp.flags or LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE
            wm.updateViewLayout(o, lp)
            bv.visibility = View.VISIBLE
            bv.ringMode = if (busy) 1 else 0
            resetSleep()
            if (busy) dockOrb()
            else if (docked) { docked = false; glideTo(homeX, homeY, 480) }
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        orb?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
    }

    // ---------- task state (called from the chat page) ----------
    private fun onWork(on: Boolean, dock: Boolean) {
        busy = on
        val bv = bubbleView ?: return
        if (on) {
            if (expanded) { if (dock) collapseOrb() }
            else { bv.ringMode = 1; dockOrb() }
        } else {
            bv.ringMode = if (expanded) 0 else 2   // collapsed -> pulse to say "done"
        }
    }

    // ---------- hands-free: "Hey Max" ----------
    private fun wakeOn(): Boolean = prefs.getBoolean("wake", true)

    private fun wakeTick() {
        val now = System.currentTimeMillis()
        if (capturing && now > captureDeadline) capturing = false
        if (speaking && now > speakDeadline) speaking = false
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

    private fun onWake() {
        if (capturing) return
        wake.stop()
        tts?.stop(); speaking = false
        buzz()
        setMood("wow")
        bubbleView?.ringMode = 2
        beginVoice()
    }

    private fun sayAloud(text: String) {
        if (text.isBlank()) return
        wake.stop()
        speaking = true
        speakDeadline = System.currentTimeMillis() + text.length * 90L + 6000L
        if (tts == null) {
            tts = TextToSpeech(this) { st ->
                ui.post {
                    if (st == TextToSpeech.SUCCESS) {
                        tts?.setLanguage(Locale.UK)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { ui.post { speaking = false } }
                            override fun onError(id: String?) { ui.post { speaking = false } }
                        })
                        tts?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "max")
                    } else speaking = false
                }
            }
        } else {
            tts?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "max")
        }
    }

    inner class Bridge {
        @JavascriptInterface fun close() { ui.post { collapseOrb() } }
        @JavascriptInterface fun listen() { ui.post { beginVoice() } }
        @JavascriptInterface fun mood(m: String) { ui.post { setMood(m) } }
        @JavascriptInterface fun work(on: Boolean, dock: Boolean) { ui.post { onWork(on, dock) } }
        @JavascriptInterface fun run(name: String, args: String): String {
            if (name in leaving) ui.post { collapseOrb() }   // get the card out of the way of the app we open
            return actions.run(name, args)
        }
        @JavascriptInterface fun speak(text: String) { ui.post { sayAloud(text) } }
        @JavascriptInterface fun version(): String =
            try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
        @JavascriptInterface fun wakeEnabled(): Boolean = wakeOn()
        @JavascriptInterface fun setWake(on: Boolean) {
            prefs.edit().putBoolean("wake", on).apply()
            ui.post { wakeTick() }
        }
        @JavascriptInterface fun wakeStatus(): String {
            if (!wakeOn()) return "off"
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return "needs microphone permission - open the Bubble AI app icon once"
            if (capturing) return "listening to your command"
            if (speaking) return "speaking"
            return wake.status
        }
    }

    // ---------- voice command capture ----------
    private fun js(code: String) { webView?.evaluateJavascript(code, null) }

    private fun endCapture() {
        capturing = false
        if (!busy) bubbleView?.ringMode = 0
    }

    private fun beginVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            js("onVoiceError('Mic not allowed. Open the Bubble AI app once and allow microphone.')"); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("onVoiceError('No speech service on this phone')"); return
        }
        wake.stop()
        capturing = true
        captureDeadline = System.currentTimeMillis() + 15000
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { js("onVoiceState(true)") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { js("onVoiceState(false)") }
                override fun onError(e: Int) { endCapture(); js("onVoiceError('Did not catch that')") }
                override fun onResults(b: Bundle?) {
                    endCapture()
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    js("onVoiceResult(" + JSONObject.quote(t) + ")")
                }
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            )
        }
    }
}
