package com.butler.ai.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.*
import android.speech.*

class SilentVoiceManager(private val context: Context, private val onText: (String) -> Unit, private val onFail: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var saved: Int? = null
    private var recognizer: SpeechRecognizer? = null
    private val restore = Runnable {
        saved?.let { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
        saved = null
    }

    private fun mute() {
        main.removeCallbacks(restore)
        if (saved == null) saved = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE)
    }
    private fun unmute() { main.postDelayed(restore, 350) }

    fun listen() {
        recognizer?.destroy()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ml-IN")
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
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText) ?: onFail()
                }
                override fun onError(error: Int) { unmute(); onFail() }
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
    fun destroy() { main.removeCallbacks(restore); restore.run(); recognizer?.destroy() }
}
