package com.jaxson.max

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * WAKE mode: listens in a loop for the word "Max".
 * COMMAND mode: listens for one utterance and returns it.
 * All callbacks run on the main thread.
 */
class WakeListener(
    private val ctx: Context,
    private val prefs: Prefs,
    private val cb: Callback
) {
    interface Callback {
        fun onWake(rest: String)
        fun onCommand(text: String?)
        fun onLevel(rms: Float)
        fun onError(msg: String)
    }

    enum class Mode { OFF, WAKE, COMMAND }

    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var mode = Mode.OFF
    private val wakeRe = Regex("\\b(?:max|maks|macks?|mex|mac)\\b", RegexOption.IGNORE_CASE)
    private val beginRunnable = Runnable { begin() }

    fun setMode(m: Mode) {
        main.post {
            mode = m
            restart(0)
        }
    }

    fun release() = setMode(Mode.OFF)

    private fun restart(delay: Long) {
        main.removeCallbacks(beginRunnable)
        destroy()
        if (mode == Mode.OFF) return
        main.postDelayed(beginRunnable, delay)
    }

    private fun destroy() {
        val r = rec
        rec = null
        if (r != null) {
            try {
                r.cancel()
                r.destroy()
            } catch (e: Exception) {
            }
        }
    }

    private fun begin() {
        if (mode == Mode.OFF) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            mode = Mode.OFF
            cb.onError("No speech recognition service found. Install or enable Google speech services.")
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { cb.onLevel(rmsdB) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { handleError(error) }
            override fun onResults(results: Bundle?) { handleResults(results) }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.speechLang)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        try {
            r.startListening(i)
        } catch (e: Exception) {
            restart(1500)
        }
    }

    private fun handleError(error: Int) {
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            mode = Mode.OFF
            destroy()
            cb.onError("I need the microphone permission.")
            return
        }
        if (mode == Mode.COMMAND) {
            mode = Mode.OFF
            destroy()
            cb.onCommand(null)
            return
        }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(200)
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> restart(1200)
            else -> restart(1000)
        }
    }

    private fun handleResults(b: Bundle?) {
        val list: List<String> = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
        when (mode) {
            Mode.WAKE -> {
                for (t in list) {
                    val m = wakeRe.find(t)
                    if (m != null) {
                        val rest = t.substring(m.range.last + 1).trim().trimStart(',', '.', '!', ' ')
                        mode = Mode.OFF
                        destroy()
                        cb.onWake(rest)
                        return
                    }
                }
                restart(100)
            }
            Mode.COMMAND -> {
                mode = Mode.OFF
                destroy()
                cb.onCommand(list.firstOrNull())
            }
            Mode.OFF -> {}
        }
    }
}
