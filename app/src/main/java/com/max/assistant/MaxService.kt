package com.max.assistant

import android.app.*
import android.content.Intent
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as WakeListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import kotlin.concurrent.thread

class MaxService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var tts: TextToSpeech
    private lateinit var actions: Actions
    private var model: Model? = null
    private var wake: SpeechService? = null
    private var ear: SpeechRecognizer? = null
    private var busy = false
    private var alive = true
    private val brain = Brain()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        actions = Actions(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("max", "MAX", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "max").setContentTitle("MAX is listening")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build())
        tts = TextToSpeech(this) {}
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { if (id == "ask") listen() else if (id == "done") sleep() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { sleep() } }
        })
        StorageService.unpack(this, "model-en-us", "model",
            { m -> model = m; if (!busy) sleep() }, { say("I could not load the wake word model") })
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "talk" && !busy) { busy = true; stopWake(); main.postDelayed({ listen() }, 500) }
        return START_NOT_STICKY
    }

    private fun stopWake() { wake?.stop(); wake?.shutdown(); wake = null }

    // Wait for the wake word, fully offline
    private fun sleep() {
        if (!alive) return
        busy = false
        val m = model ?: return
        stopWake()
        wake = SpeechService(Recognizer(m, 16000f, "[\"hey max\", \"[unk]\"]"), 16000f).also {
            it.startListening(object : WakeListener {
                override fun onPartialResult(h: String?) {}
                override fun onResult(h: String?) {
                    if (!busy && JSONObject(h ?: "{}").optString("text").contains("hey max")) {
                        busy = true; stopWake(); say("Yes?", ask = true)
                    }
                }
                override fun onFinalResult(h: String?) {}
                override fun onError(e: Exception?) {}
                override fun onTimeout() {}
            })
        }
    }

    private fun listen() {
        if (!alive) return
        ear?.destroy()
        ear = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle) {
                    val heard = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (heard == null) sleep() else handle(heard)
                }
                override fun onError(e: Int) { actions.pending = null; sleep() }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ml-IN"))
        }
    }

    private fun handle(heard: String) {
        // Calls and texts only happen after a clear spoken yes
        actions.pending?.let { act ->
            actions.pending = null
            val yes = heard.lowercase().trim() in listOf("yes", "yeah", "confirm", "യെസ്", "അതെ", "ശരി")
            say(if (yes) runCatching(act).getOrElse { "That failed" } else "Cancelled")
            return
        }
        val key = BuildConfig.GEMINI_KEY.ifBlank {
            getSharedPreferences("max", MODE_PRIVATE).getString("key", "") ?: ""
        }
        tts.speak("Hmm", TextToSpeech.QUEUE_FLUSH, null, "filler")
        thread {
            val result = runCatching { brain.think(key, heard) }
            main.post {
                if (!alive) return@post
                val reply = result.getOrNull()
                if (reply == null) say("I couldn't reach my brain. Check the internet and API key.")
                else if (reply.tool == null) say(reply.text, ask = true)
                else {
                    val out = runCatching { actions.run(reply.tool, reply.input) }.getOrElse { "That failed" }
                    say(out, ask = actions.pending != null)
                }
            }
        }
    }

    private fun say(text: String, ask: Boolean = false) {
        tts.language = java.util.Locale.forLanguageTag(if (text.any { it in '\u0D00'..'\u0D7F' }) "ml-IN" else "en-IN")
        tts.setSpeechRate(1.15f)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, if (ask) "ask" else "done")
    }

    override fun onDestroy() {
        alive = false; stopWake(); ear?.destroy(); tts.shutdown()
        super.onDestroy()
    }
}
