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
import android.media.AudioManager
import android.media.ToneGenerator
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
import androidx.core.app.ServiceCompat
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * The assistant itself. Sleeps listening for "Max" (offline), then listens, thinks, speaks and,
 * if it asked a question, listens again. The orb is only a status light; tapping it is optional.
 */
class AssistantService : Service() {
    companion object {
        const val ACTION_STOP = "com.max.assistant.STOP"
        private const val CH = "max_orb"
        @Volatile var running = false
        @Volatile var status = "Starting..."
    }

    private lateinit var wm: WindowManager
    private lateinit var orb: OrbView
    private lateinit var orbLp: WindowManager.LayoutParams
    private lateinit var prefs: Prefs
    private lateinit var brain: Brain
    private lateinit var voice: VoiceEngine
    private var wake: WakeWord? = null
    private var caption: CaptionView? = null
    private var orbSize = 0
    private var busy = false
    private var followUpPending = false
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private val hideCaption = Runnable { removeCaption() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        startForegroundNotification(hasMic())
        if (!Settings.canDrawOverlays(this)) {
            status = "Overlay permission missing"
            stopSelf()
            return
        }
        brain = Brain(this)
        wm = getSystemService(WindowManager::class.java)
        voice = VoiceEngine(this, object : VoiceEngine.Callbacks {
            override fun onPartial(t: String) { showCaption("LISTENING", t) }
            override fun onResult(t: String) { runCommand(t) }
            override fun onLevel(l: Float) { orb.setLevel(l) }
            override fun onListenEnd() { sleep() }
            override fun onSpeakDone() { afterSpeak() }
        })
        buildOrb()
        running = true

        if (!hasMic()) {
            status = "Microphone permission missing"
        } else if (!prefs.wakeEnabled) {
            status = "Wake word off. Tap the orb to talk."
        } else {
            val w = WakeWord(this, { onWake() }, { s -> main.post { onWakeStatus(s) } })
            wake = w
            w.load()
            w.start()
        }
        if (!prefs.greeted) {
            prefs.greeted = true
            main.postDelayed({ say("MAX is online. Just say Max, then ask me anything.") }, 1500)
        }
    }

    private fun onWakeStatus(s: String) {
        status = if (s == "ready") "Listening for \"Max\"" else s
        if (s != "ready" && !busy) showCaption("WAKE WORD", s + "\nTap the orb to talk instead.")
        if (s == "ready") removeCaptionSoon()
    }

    // ---- conversation flow -------------------------------------------------------------------

    private fun onWake() {
        if (busy) return
        wake?.stop()
        beep()
        beginCommand()
    }

    private fun beginCommand() {
        busy = true
        main.removeCallbacks(hideCaption)
        if (!hasMic()) {
            showCaption("ERROR", "Microphone permission missing.")
            sleep()
            return
        }
        orb.setState(OrbView.S.LISTENING)
        showCaption("LISTENING", "...")
        voice.startListening()
    }

    private fun sleep() {
        busy = false
        followUpPending = false
        orb.setState(OrbView.S.IDLE)
        removeCaptionSoon()
        if (hasMic() && prefs.wakeEnabled) wake?.start()
    }

    private fun runCommand(text: String) {
        orb.setState(OrbView.S.THINKING)
        showCaption("THINKING", text)
        exec.execute {
            val reply = try {
                brain.handle(text)
            } catch (e: Exception) {
                "Sorry, I couldn't reach my brain. Check your internet and API key in the MAX app. ${e.message?.take(60) ?: ""}"
            }
            main.post { deliver(reply) }
        }
    }

    private fun deliver(reply: String) {
        val r = reply.trim()
        if (r.isEmpty()) {
            sleep()
            return
        }
        showCaption("MAX", r)
        followUpPending = prefs.followUp && r.endsWith("?")
        orb.setState(OrbView.S.SPEAKING)
        voice.speak(r)
    }

    private fun say(text: String) {
        busy = true
        wake?.stop()
        followUpPending = false
        showCaption("MAX", text)
        orb.setState(OrbView.S.SPEAKING)
        voice.speak(text)
    }

    private fun afterSpeak() {
        if (followUpPending) {
            followUpPending = false
            beginCommand()
        } else {
            sleep()
        }
    }

    private fun onOrbTap() {
        if (voice.speaking) {
            voice.stopSpeaking()
            sleep()
            return
        }
        if (busy) {
            voice.stopListening()
            sleep()
            return
        }
        wake?.stop()
        beep()
        beginCommand()
    }

    private fun beep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 140)
            main.postDelayed({ tg.release() }, 400)
        } catch (e: Exception) { }
    }

    // ---- overlay -----------------------------------------------------------------------------

    private fun showCaption(statusText: String, text: String) {
        main.removeCallbacks(hideCaption)
        val existing = caption
        if (existing != null) {
            existing.set(statusText, text)
            return
        }
        val v = CaptionView(this)
        v.set(statusText, text)
        val lp = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(24),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }
        try {
            wm.addView(v, lp)
            caption = v
        } catch (e: Exception) { }
    }

    private fun removeCaptionSoon() {
        main.removeCallbacks(hideCaption)
        main.postDelayed(hideCaption, 3500)
    }

    private fun removeCaption() {
        val v = caption ?: return
        try { wm.removeView(v) } catch (e: Exception) { }
        caption = null
    }

    private fun buildOrb() {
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
            val slop = ViewConfiguration.get(this@AssistantService).scaledTouchSlop

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = e.rawX; sy = e.rawY; ox = orbLp.x; oy = orbLp.y; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - sx
                        val dy = e.rawY - sy
                        if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                        if (moved) {
                            orbLp.x = (ox + dx).toInt()
                            orbLp.y = (oy + dy).toInt()
                            wm.updateViewLayout(orb, orbLp)
                        }
                    }
                    MotionEvent.ACTION_UP -> if (moved) snap() else onOrbTap()
                }
                return true
            }
        })
        wm.addView(orb, orbLp)
    }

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

    private fun startForegroundNotification(mic: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "MAX is listening", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, AssistantService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_max)
            .setContentTitle("MAX is on")
            .setContentText("Say \"Max\" to talk.")
            .setContentIntent(open)
            .addAction(0, "STOP", stop)
            .setOngoing(true)
            .build()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (mic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        ServiceCompat.startForeground(this, 1, n, type)
    }

    override fun onDestroy() {
        running = false
        status = "Stopped"
        main.removeCallbacksAndMessages(null)
        wake?.release()
        removeCaption()
        if (::orb.isInitialized) {
            try { wm.removeView(orb) } catch (e: Exception) { }
        }
        if (::voice.isInitialized) voice.shutdown()
        exec.shutdownNow()
        super.onDestroy()
    }
}
