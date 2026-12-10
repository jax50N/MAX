package com.jaxson.max

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class Speaker(ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private val cbs = HashMap<String, () -> Unit>()
    var onTalking: ((Boolean) -> Unit)? = null

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setPitch(0.92f)
                tts?.setSpeechRate(1.05f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        main.post { onTalking?.invoke(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        finish(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        finish(utteranceId)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        finish(utteranceId)
                    }
                })
                ready = true
            }
        }
    }

    private fun finish(id: String?) {
        val cb = synchronized(cbs) { cbs.remove(id ?: "") }
        main.post {
            onTalking?.invoke(false)
            cb?.invoke()
        }
    }

    private fun pick(text: String): Locale = when {
        text.any { it in '\u0D00'..'\u0D7F' } -> Locale("ml", "IN")
        text.any { it in '\u0900'..'\u097F' } -> Locale("hi", "IN")
        else -> Locale("en", "IN")
    }

    fun speak(text: String, finished: () -> Unit) {
        val t = tts
        val clean = text.replace(Regex("[*_#`]"), "").trim().take(1500)
        if (!ready || t == null || clean.isEmpty()) {
            main.post { finished() }
            return
        }
        val id = "u" + System.nanoTime()
        synchronized(cbs) { cbs[id] = finished }
        val r = t.setLanguage(pick(clean))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            t.setLanguage(Locale.US)
        }
        if (t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
            finish(id)
        }
    }

    fun isSpeaking(): Boolean = tts?.isSpeaking == true

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }
}
