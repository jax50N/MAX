package com.jaxson.bubbleai

import android.Manifest
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.view.animation.AccelerateDecelerateInterpolator
import android.webkit.*
import android.widget.FrameLayout
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var bubbleLp: LP? = null
    private var panel: View? = null
    private var webView: WebView? = null
    private var recognizer: SpeechRecognizer? = null
    private var face: FaceView? = null
    private val ui = Handler(Looper.getMainLooper())
    private val sleepR = Runnable { if (panel == null) face?.mood = "sleep" }

    private fun resetSleep() { ui.removeCallbacks(sleepR); ui.postDelayed(sleepR, 45000) }

    private fun setMood(m: String) {
        val f = face ?: return
        f.mood = m
        f.animate().cancel()
        f.animate().scaleX(1.2f).scaleY(1.2f).setDuration(110).withEndAction {
            f.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
        }.start()
        resetSleep()
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        showBubble()
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (i?.action == "STOP") stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        hidePanel()
        bubble?.let { wm.removeView(it) }
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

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
            .setContentTitle("Bubble AI is on")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .addAction(action).build()
        if (Build.VERSION.SDK_INT >= 34) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            try {
                startForeground(1, n, type)
            } catch (e: Exception) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            }
        } else startForeground(1, n)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val v = FaceView(this)
        face = v
        // gentle floating bob
        ObjectAnimator.ofFloat(v, "translationY", 0f, -dp(3).toFloat()).apply {
            duration = 1500; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator(); start()
        }
        resetSleep()

        val lp = LP(dp(56), dp(56), LP.TYPE_APPLICATION_OVERLAY, LP.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - dp(72)
            y = dp(300)
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false
                    if (v.mood == "sleep") setMood("wow") else resetSleep()
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx; val my = e.rawY - dy
                    if (Math.abs(mx) + Math.abs(my) > dp(6)) moved = true
                    if (moved) { lp.x = sx + mx.toInt(); lp.y = sy + my.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) togglePanel()
            }
            true
        }
        wm.addView(v, lp)
        bubble = v; bubbleLp = lp
    }

    private fun togglePanel() { if (panel == null) showPanel() else hidePanel() }

    private fun hidePanel() {
        recognizer?.destroy(); recognizer = null
        panel?.let { wm.removeView(it) }
        panel = null
        webView?.destroy(); webView = null
        if (face != null && face?.mood != "smile") setMood("smile")
    }

    // ---- voice input (called from chat page via Android.listen()) ----
    private fun js(code: String) { webView?.evaluateJavascript(code, null) }

    private fun beginVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            js("onVoiceError('Mic not allowed. Open the Bubble AI app once and allow microphone.')"); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("onVoiceError('No speech service on this phone')"); return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { js("onVoiceState(true)") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { js("onVoiceState(false)") }
                override fun onError(e: Int) { js("onVoiceError('Did not catch that')") }
                override fun onResults(b: Bundle?) {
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

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun showPanel() {
        val dm = resources.displayMetrics
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        val remote = "https://jax50n.github.io/The-personal-AI/chat.html"
        val local = "https://appassets.androidplatform.net/assets/chat.html"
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
            addJavascriptInterface(object {
                @JavascriptInterface fun close() { Handler(Looper.getMainLooper()).post { hidePanel() } }
                @JavascriptInterface fun listen() { Handler(Looper.getMainLooper()).post { beginVoice() } }
                @JavascriptInterface fun mood(m: String) { Handler(Looper.getMainLooper()).post { setMood(m) } }
            }, "Android")
            loadUrl(remote)
        }
        webView = web
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(0xFF1A222D.toInt()); cornerRadius = dp(18).toFloat() }
            clipToOutline = true
            addView(web, FrameLayout.LayoutParams(-1, -1))
        }
        val lp = LP((dm.widthPixels * 0.92).toInt(), (dm.heightPixels * 0.55).toInt(),
            LP.TYPE_APPLICATION_OVERLAY, LP.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
            softInputMode = LP.SOFT_INPUT_ADJUST_RESIZE
        }
        wm.addView(frame, lp)
        panel = frame
        // keep bubble above panel
        bubble?.let { wm.removeView(it); wm.addView(it, bubbleLp) }
    }
}
