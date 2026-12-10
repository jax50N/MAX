package com.butler.ai.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.work.*
import com.butler.ai.actions.*
import com.butler.ai.brain.*
import com.butler.ai.security.PrivacyGuard
import com.butler.ai.ui.FloatingOrbManager
import com.butler.ai.ui.OrbState
import com.butler.ai.voice.*
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

class ButlerForegroundService : Service() {
    companion object { @Volatile var instance: ButlerForegroundService? = null }
    private val scope = MainScope()
    private lateinit var orb: FloatingOrbManager
    private lateinit var voice: SilentVoiceManager
    private lateinit var tts: ButlerTtsManager
    private var busy = false

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("butler", "Butler", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "butler").setContentTitle("Butler is at your service")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (Build.VERSION.SDK_INT >= 30) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, note)
        tts = ButlerTtsManager(this) { busy = false; orb.set(OrbState.IDLE) }
        voice = SilentVoiceManager(this, { heard -> handle(heard, false) }, { busy = false; orb.set(OrbState.IDLE) })
        orb = FloatingOrbManager(this) {
            if (!busy) { busy = true; tts.stop(); orb.set(OrbState.LISTENING); voice.listen() }
        }
        orb.show()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("proactive", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProactiveWorker>(1, TimeUnit.HOURS).build())
        instance = this
    }

    fun onEvent(event: String) { scope.launch { if (!busy) { busy = true; handle("EVENT: $event", true) } } }

    private fun handle(input: String, isEvent: Boolean) {
        if (!isEvent && PrivacyGuard.isSensitive(input)) return say("I do not handle sensitive matters.")
        orb.set(OrbState.PROCESSING)
        scope.launch {
            try {
                val provider = DeviceContextProvider(this@ButlerForegroundService)
                val (contacts, apps) = withContext(Dispatchers.IO) { provider.contacts() to provider.apps() }
                val reply = ButlerLlmClient(this@ButlerForegroundService)
                    .ask(ButlerPromptBuilder.system(contacts, apps), input)
                // Events may speak but never act.
                val error = if (isEvent) null else reply.action?.let {
                    ActionExecutor(this@ButlerForegroundService).execute(it, contacts, apps)
                }
                say(error ?: reply.spoken_reply.orEmpty())
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { say(if (isEvent) "" else "I am afraid I could not reach my services.") }
        }
    }

    private fun say(text: String) {
        if (text.isBlank()) { busy = false; orb.set(OrbState.IDLE) } else { orb.set(OrbState.SPEAKING); tts.speak(text) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        instance = null; scope.cancel(); voice.destroy(); tts.destroy(); orb.hide()
        super.onDestroy()
    }
}
