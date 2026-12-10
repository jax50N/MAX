package com.butler.ai.voice

import android.content.Context
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

class WakeWord(context: Context, private val onWake: () -> Unit) : RecognitionListener {
    private var model: Model? = null
    private var service: SpeechService? = null
    private var wanted = false

    init {
        StorageService.unpack(context, "model-en", "model",
            { model = it; if (wanted) start() },
            { android.widget.Toast.makeText(context, "Wake word failed: ${it.message}", android.widget.Toast.LENGTH_LONG).show() })
    }

    fun start() {
        wanted = true
        val m = model ?: return
        if (service != null) return
        runCatching {
            val recognizer = Recognizer(m, 16000f, "[\"hey max\", \"[unk]\"]")
            service = SpeechService(recognizer, 16000f).also { it.startListening(this) }
        }
    }

    fun stop() {
        wanted = false
        service?.stop()
        service?.shutdown()
        service = null
    }

    override fun onResult(hypothesis: String?) {
        if (service != null && hypothesis?.contains("hey max") == true) { stop(); onWake() }
    }
    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) { stop() }
    override fun onTimeout() {}
}
