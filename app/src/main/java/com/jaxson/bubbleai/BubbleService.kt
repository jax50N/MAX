package com.jaxson.bubbleai

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.webkit.*
import android.widget.FrameLayout
import androidx.webkit.WebViewAssetLoader

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var bubbleLp: LP? = null
    private var panel: View? = null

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
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val v = View(this)
        v.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF7AD7C2.toInt(), 0xFF3B7EA1.toInt())
        ).apply { shape = GradientDrawable.OVAL }
        val lp = LP(dp(56), dp(56), LP.TYPE_APPLICATION_OVERLAY, LP.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - dp(72)
            y = dp(300)
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false }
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
        panel?.let { wm.removeView(it) }
        panel = null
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
            }, "Android")
            loadUrl(remote)
        }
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
