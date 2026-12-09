package com.max.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Always-on, offline wake word "Max" (Vosk, grammar limited to the wake phrases). No account or key needed. */
class WakeWord(
    private val ctx: Context,
    private val onWake: () -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var rec: Recognizer? = null
    private var svc: SpeechService? = null
    private var wanted = false
    private var fired = false

    fun load() {
        onStatus("Loading wake word model (first start can take a minute)...")
        StorageService.unpack(
            ctx, "model-en-us", "model",
            { m -> main.post { model = m; if (wanted) begin() else onStatus("ready") } },
            { e -> main.post { onStatus("Wake word model failed: ${e.message}") } }
        )
    }

    fun start() {
        wanted = true
        begin()
    }

    private fun begin() {
        val m = model ?: return
        if (svc != null) return
        try {
            fired = false
            val r = Recognizer(m, 16000.0f, "[\"max\", \"hey max\", \"okay max\", \"[unk]\"]")
            val s = SpeechService(r, 16000.0f)
            rec = r
            svc = s
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) { check(hypothesis) }
                override fun onResult(hypothesis: String?) { check(hypothesis) }
                override fun onFinalResult(hypothesis: String?) {}
                override fun onError(exception: Exception?) { onStatus("Microphone error: ${exception?.message}") }
                override fun onTimeout() {}
            })
            onStatus("ready")
        } catch (e: Exception) {
            onStatus("Wake word error: ${e.message}")
        }
    }

    private fun check(h: String?) {
        if (h == null || fired || svc == null) return
        if (Regex("\\bmax\\b").containsMatchIn(h)) {
            fired = true
            main.post { onWake() }
        }
    }

    fun stop() {
        wanted = false
        val s = svc
        val r = rec
        svc = null
        rec = null
        try { s?.stop() } catch (e: Exception) { }
        try { s?.shutdown() } catch (e: Exception) { }
        try { r?.close() } catch (e: Exception) { }
    }

    fun release() {
        stop()
        try { model?.close() } catch (e: Exception) { }
        model = null
    }
}
