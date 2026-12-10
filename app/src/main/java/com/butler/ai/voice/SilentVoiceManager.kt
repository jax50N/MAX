package com.butler.ai.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.*
import android.speech.*

class SilentVoiceManager(private val context: Context, private val onText: (String) -> Unit, private val onFail: (String) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var saved: Int? = null
    private var recognizer: SpeechRecognizer? = null
    private val restore = Runnable {
        saved?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) } }
        saved = null
    }

    private fun mute() {
        main.removeCallbacks(restore)
        if (saved == null) saved = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE) }
    }
    private fun unmute() { main.postDelayed(restore, 350) }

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
                override fun onReadyForSpeech(params: Bundle?) = unmute()
                override fun onEndOfSpeech() = mute()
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
