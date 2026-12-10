package com.butler.ai.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.*
import android.speech.*

class SilentVoiceManager(private val context: Context, private val onText: (String) -> Unit, private val onFail: (String) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private val muted = mutableSetOf<Int>()
    private val restore = Runnable {
        muted.forEach { runCatching { audio.adjustStreamVolume(it, AudioManager.ADJUST_UNMUTE, 0) } }
        muted.clear()
    }
    // Stays muted for the whole listening session, covering both start and stop tones.
    private fun mute() {
        main.removeCallbacks(restore)
        listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION).forEach {
            if (!audio.isStreamMute(it)) runCatching { audio.adjustStreamVolume(it, AudioManager.ADJUST_MUTE, 0); muted += it }
        }
    }
    private fun unmute() { main.postDelayed(restore, 600) }
    fun restoreNow() { main.removeCallbacks(restore); restore.run() }

    fun listen() {
        recognizer?.destroy()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return onFail("No speech recognition service. Install or enable the Google app.")
        val language = com.butler.ai.securePrefs(context).getString("lang", "ml-IN")!!
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        if (Build.VERSION.SDK_INT >= 34) intent
            .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
            .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
            .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf("ml-IN", "en-IN"))
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onEndOfSpeech() {}
                override fun onResults(results: Bundle?) {
                    unmute()
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText) ?: onFail("I heard nothing.")
                }
                override fun onError(error: Int) { unmute(); onFail("Speech error $error") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            mute()
            startListening(intent)
        }
    }
    fun cancel() { recognizer?.cancel(); unmute() }
    fun destroy() { main.removeCallbacks(restore); restore.run(); recognizer?.destroy() }
}
