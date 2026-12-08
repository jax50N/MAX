package com.max.assistant

import android.Manifest
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.app.ServiceCompat
import java.util.concurrent.Executors
import kotlin.math.abs

/** Foreground service that owns the draggable, edge-snapping orb and the expanded HUD overlay. */
class OrbService : Service() {
    companion object {
        const val ACTION_STOP = "com.max.assistant.STOP"
        private const val CH = "max_orb"
    }

    private lateinit var wm: WindowManager
    private lateinit var orb: OrbView
    private lateinit var orbLp: WindowManager.LayoutParams
    private lateinit var prefs: Prefs
    private lateinit var brain: Brain
    private lateinit var voice: VoiceEngine
    private var hud: HudView? = null
    private var orbSize = 0
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        prefs = Prefs(this)
        brain = Brain(this)
        wm = getSystemService(WindowManager::class.java)

        voice = VoiceEngine(this, object : VoiceEngine.Callbacks {
            override fun onPartial(t: String) { hud?.setInputText(t) }
            override fun onResult(t: String) {
                hud?.setInputText("")
                runCommand(t, null, true)
            }
            override fun onLevel(l: Float) { orb.setLevel(l) }
            override fun onListenEnd() {
                if (orb.state == OrbView.S.LISTENING) orb.setState(idleState())
                hud?.setStatus("READY")
            }
            override fun onSpeakDone() {
                if (prefs.continuous && hud != null) startListening()
            }
        })

        orbSize = dp(60)
        val dm = resources.displayMetrics
        orb = OrbView(this)
        orbLp = WindowManager.LayoutParams(
            orbSize, orbSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (prefs.orbX >= 0) prefs.orbX else dm.widthPixels - orbSize - dp(4)
            y = if (prefs.orbY >= 0) prefs.orbY else dp(300)
        }
        orb.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f
            var sy = 0f
            var ox = 0
            var oy = 0
            var moved = false
            var longFired = false
            val slop = ViewConfiguration.get(this@OrbService).scaledTouchSlop
            val longRun = Runnable {
                longFired = true
                startListening()
            }

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = e.rawX; sy = e.rawY; ox = orbLp.x; oy = orbLp.y
                        moved = false; longFired = false
                        main.postDelayed(longRun, 550)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - sx
                        val dy = e.rawY - sy
                        if (!moved && (abs(dx) > slop || abs(dy) > slop)) {
                            moved = true
                            main.removeCallbacks(longRun)
                        }
                        if (moved) {
                            orbLp.x = (ox + dx).toInt()
                            orbLp.y = (oy + dy).toInt()
                            wm.updateViewLayout(orb, orbLp)
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        main.removeCallbacks(longRun)
                        if (moved) snap() else if (!longFired) onOrbTap()
                    }
                    MotionEvent.ACTION_CANCEL -> main.removeCallbacks(longRun)
                }
                return true
            }
        })
        wm.addView(orb, orbLp)
    }

    private fun idleState() = if (hud != null) OrbView.S.HUD else OrbView.S.IDLE

    private fun snap() {
        val dm = resources.displayMetrics
        val target = if (orbLp.x + orbSize / 2 < dm.widthPixels / 2) dp(4) else dm.widthPixels - orbSize - dp(4)
        orbLp.y = orbLp.y.coerceIn(0, dm.heightPixels - orbSize)
        prefs.orbX = target
        prefs.orbY = orbLp.y
        ValueAnimator.ofInt(orbLp.x, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                orbLp.x = it.animatedValue as Int
                try { wm.updateViewLayout(orb, orbLp) } catch (e: Exception) { }
            }
        }.start()
    }

    private fun onOrbTap() {
        voice.stopSpeaking()
        if (hud != null) hideHud() else showHud()
    }

    private fun showHud() {
        // Snapshot the screen BEFORE the HUD takes focus so we capture the app underneath.
        val snap = MaxAccessibilityService.instance?.readScreen()
        brain.setScreen(snap)
        val h = HudView(this)
        h.setStatus(if (snap == null) "SCREEN: A11Y OFF" else "SCREEN: ${snap.length} CH")
        h.onClose = { hideHud() }
        h.onSend = { runCommand(it, null, false) }
        h.onMic = {
            if (orb.state == OrbView.S.LISTENING) {
                voice.stopListening()
                orb.setState(idleState())
                h.setStatus("READY")
            } else startListening()
        }
        h.onScreen = {
            brain.setScreen(MaxAccessibilityService.instance?.readScreen())
            val q = h.inputText().ifBlank { "Summarize what is on my screen and list any actions I could take." }
            h.setInputText("")
            runCommand(q, null, false)
        }
        h.onCam = {
            val q = h.inputText().ifBlank { "Describe what you see and extract any text." }
            h.setInputText("")
            CameraCaptureActivity.callback = { b64 ->
                main.post {
                    if (b64 == null) hud?.setStatus("CAMERA CANCELLED") else runCommand(q, b64, false)
                }
            }
            startActivity(Intent(this, CameraCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        val lp = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(24),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(56)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
        wm.addView(h, lp)
        hud = h
        orb.setState(OrbView.S.HUD)
    }

    private fun hideHud() {
        val h = hud ?: return
        try { wm.removeView(h) } catch (e: Exception) { }
        hud = null
        if (orb.state == OrbView.S.HUD) orb.setState(OrbView.S.IDLE)
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            val m = "Microphone permission missing. Open the MAX app and finish setup."
            if (hud != null) hud?.setOutput(m) else Toast.makeText(this, m, Toast.LENGTH_LONG).show()
            return
        }
        orb.setState(OrbView.S.LISTENING)
        hud?.setStatus("LISTENING")
        voice.startListening()
    }

    private fun runCommand(text: String, image: String?, speak: Boolean) {
        if (text.isBlank() && image == null) return
        orb.setState(OrbView.S.THINKING)
        hud?.setStatus("EXECUTING")
        hud?.setOutput("> $text")
        exec.execute {
            val reply = try {
                brain.handle(text, image)
            } catch (e: Exception) {
                "ERROR: ${e.message}"
            }
            main.post {
                orb.setState(idleState())
                hud?.setStatus("READY")
                if (hud != null) hud?.setOutput("> $text\n\n$reply")
                else Toast.makeText(this, reply.take(220), Toast.LENGTH_LONG).show()
                if (speak || prefs.autoSpeak) voice.speak(reply)
            }
        }
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "MAX orb", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, OrbService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_max)
            .setContentTitle("MAX online")
            .setContentText("Tap the orb to command. Long-press to talk.")
            .setContentIntent(open)
            .addAction(0, "STOP", stop)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    override fun onDestroy() {
        hideHud()
        if (::orb.isInitialized) {
            try { wm.removeView(orb) } catch (e: Exception) { }
        }
        if (::voice.isInitialized) voice.shutdown()
        exec.shutdownNow()
        super.onDestroy()
    }
}
