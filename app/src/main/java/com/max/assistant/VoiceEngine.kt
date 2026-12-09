package com.max.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Command speech-to-text + text-to-speech with audio focus (music pauses while MAX talks). Main thread only. */
class VoiceEngine(private val ctx: Context, private val cb: Callbacks) {
    interface Callbacks {
        fun onPartial(t: String)
        fun onResult(t: String)
        fun onLevel(l: Float)
        fun onListenEnd()
        fun onSpeakDone()
    }

    private val main = Handler(Looper.getMainLooper())
    private val am = ctx.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    private var sr: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    var speaking = false
        private set
    var listening = false
        private set

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(ctx) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val t = tts
                if (t != null) {
                    if (t.isLanguageAvailable(Locale.getDefault()) >= TextToSpeech.LANG_AVAILABLE) t.language = Locale.getDefault()
                    t.setAudioAttributes(attrs)
                    t.setSpeechRate(1.05f)
                    t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { finishSpeak() }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) { finishSpeak() }
                    })
                }
            }
        }
    }

    private fun finishSpeak() {
        main.post {
            if (speaking) {
                speaking = false
                dropFocus()
                cb.onSpeakDone()
            }
        }
    }

    private fun takeFocus() {
        if (focus != null) return
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build()
        am.requestAudioFocus(r)
        focus = r
    }

    private fun dropFocus() {
        focus?.let { am.abandonAudioFocusRequest(it) }
        focus = null
    }

    fun startListening() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            cb.onListenEnd()
            return
        }
        takeFocus()
        sr?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        sr = r
        listening = true
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { cb.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                listening = false
                dropFocus()
                cb.onListenEnd()
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) {
                    dropFocus()
                    cb.onListenEnd()
                } else cb.onResult(t)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) cb.onPartial(t)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
        )
    }

    fun stopListening() {
        sr?.cancel()
        listening = false
        dropFocus()
    }

    fun speak(text: String) {
        val clean = text.replace(Regex("[*_#`>]"), "").replace(Regex("https?://\\S+"), "").take(900)
        if (!ttsReady || clean.isBlank()) {
            main.post { cb.onSpeakDone() }
            return
        }
        takeFocus()
        speaking = true
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "max")
    }

    fun stopSpeaking() {
        if (speaking) {
            tts?.stop()
            speaking = false
            dropFocus()
        }
    }

    fun shutdown() {
        sr?.destroy()
        tts?.shutdown()
        dropFocus()
    }
}
