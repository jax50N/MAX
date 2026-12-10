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
    private lateinit var wake: com.butler.ai.voice.WakeWord
    private var job: Job? = null
    private val history = mutableListOf<Pair<String, String>>()
    private fun toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("butler", "Butler", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "butler").setContentTitle("MAX is standing by")
            .addAction(Notification.Action.Builder(null, "Summon MAX", PendingIntent.getActivity(this, 0,
                Intent(this, com.butler.ai.SummonActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (Build.VERSION.SDK_INT >= 30) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, note)
        tts = ButlerTtsManager(this) {
            busy = false; orb.set(OrbState.IDLE)
            // Listen again after a clarifying question.
            if (history.lastOrNull()?.second?.trimEnd()?.endsWith("?") == true) listen()
        }
        voice = SilentVoiceManager(this, { heard -> handle(heard, false) }, { why -> busy = false; orb.set(OrbState.IDLE); toast(why) })
        orb = FloatingOrbManager(this) {
            if (busy) { job?.cancel(); voice.cancel(); tts.stop(); history.clear(); busy = false; orb.set(OrbState.IDLE) }
            else listen()
        }
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("proactive", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProactiveWorker>(1, TimeUnit.HOURS).build())
        wake = com.butler.ai.voice.WakeWord(this) { if (!busy) listen() }
        orb.onState = { if (it == OrbState.IDLE) wake.start() else wake.stop() }
        wake.start()
        instance = this
    }

    private fun listen() { busy = true; tts.stop(); orb.set(OrbState.LISTENING); voice.listen() }

    fun onEvent(event: String) { scope.launch { if (!busy) { busy = true; handle("EVENT: $event", true) } } }

    private fun handle(input: String, isEvent: Boolean) {
        if (!isEvent && PrivacyGuard.isSensitive(input)) return say("I do not handle sensitive matters.")
        orb.set(OrbState.PROCESSING)
        job = scope.launch {
            try {
                val provider = DeviceContextProvider(this@ButlerForegroundService)
                val (contacts, apps) = withContext(Dispatchers.IO) { provider.contacts() to provider.apps() }
                val reply = ButlerLlmClient(this@ButlerForegroundService)
                    .ask(ButlerPromptBuilder.system(contacts, apps), input, if (isEvent) emptyList() else history.toList())
                // Events may speak but never act.
                val error = if (isEvent) null else reply.action?.let {
                    ActionExecutor(this@ButlerForegroundService).execute(it, contacts, apps)
                }
                if (!isEvent) {
                    history += "user" to input
                    history += "assistant" to (error ?: reply.spoken_reply.orEmpty())
                    while (history.size > 6) history.removeAt(0)
                }
                say(error ?: reply.spoken_reply.orEmpty())
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { if (!isEvent) toast(e.message ?: e.javaClass.simpleName); say(if (isEvent) "" else "I am afraid I could not reach my services.") }
        }
    }

    private fun say(text: String) {
        voice.restoreNow()
        if (text.isBlank()) { busy = false; orb.set(OrbState.IDLE) } else { orb.set(OrbState.SPEAKING); tts.speak(text) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "summon" && !busy) listen()
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        wake.stop()
        instance = null; scope.cancel(); voice.destroy(); tts.destroy(); orb.hide()
        super.onDestroy()
    }
}
