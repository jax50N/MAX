package com.butler.ai.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class ButlerTtsManager(private val context: Context, private val onDone: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context) { ready = it == TextToSpeech.SUCCESS }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post(onDone) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post(onDone) }
        })
    }
    fun speak(text: String) {
        if (!ready) return onDone()
        val result = tts.setLanguage(if (text.any { it in '\u0D00'..'\u0D7F' }) Locale("ml", "IN") else Locale.UK)
        if (result < 0) android.widget.Toast.makeText(context, "Voice data missing for this language", android.widget.Toast.LENGTH_LONG).show()
        // Android does not report voice gender: prefer known British male voices, and lower the pitch.
        val male = listOf("en-gb-x-rjs", "en-gb-x-gbd", "en-gb-x-gbb")
        if (text.none { it in '\u0D00'..'\u0D7F' }) male.firstNotNullOfOrNull { id ->
            runCatching { tts.voices.firstOrNull { it.name.startsWith(id) && !it.isNetworkConnectionRequired } }.getOrNull()
        }?.let { tts.voice = it }
        tts.setPitch(0.85f)
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "butler") != TextToSpeech.SUCCESS) onDone()
    }
    fun stop() { tts.stop() }
    fun destroy() { tts.shutdown() }
}
