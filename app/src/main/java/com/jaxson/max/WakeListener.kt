package com.jaxson.max

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.RecognitionListener as VoskListener

/**
 * WAKE mode: offline Vosk catches the word "Max". It reads the mic directly, so there are NO beeps.
 * COMMAND mode: Google speech recognizer hears one sentence. Its start/stop beeps are muted.
 * All callbacks run on the main thread.
 */
class WakeListener(
    private val ctx: Context,
    private val prefs: Prefs,
    private val cb: Callback
) {
    interface Callback {
        fun onWake()
        fun onCommand(text: String?)
        fun onLevel(rms: Float)
        fun onError(msg: String)
        fun onStatus(msg: String)
    }

    enum class Mode { OFF, WAKE, COMMAND }

    private val main = Handler(Looper.getMainLooper())
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var rec: SpeechRecognizer? = null
    private var vosk: SpeechService? = null
    private var voskRec: Recognizer? = null
    private var mode = Mode.OFF
    private var loading = false
    private var fallback = false
    private val muted = ArrayList<Int>()
    private val wakeRe = Regex("\\b(?:max|maks|macks?|mex|mac)\\b", RegexOption.IGNORE_CASE)
    private val beginRunnable = Runnable { begin() }
    private val unmuteRunnable = Runnable { unmuteBeeps() }

    fun setMode(m: Mode) {
        main.post {
            mode = m
            restart(if (m == Mode.COMMAND) 120L else 0L)
        }
    }

    fun release() {
        main.post {
            mode = Mode.OFF
            restart(0)
            main.removeCallbacks(unmuteRunnable)
            unmuteBeeps()
        }
    }

    private fun restart(delay: Long) {
        main.removeCallbacks(beginRunnable)
        destroy()
        if (mode != Mode.COMMAND) scheduleUnmute()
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
        stopVosk()
    }

    private fun begin() {
        when (mode) {
            Mode.OFF -> return
            Mode.COMMAND -> startRecognizer(true)
            Mode.WAKE -> startWake()
        }
    }

    // ---------- beep muting ----------

    private fun muteBeeps() {
        main.removeCallbacks(unmuteRunnable)
        val streams = intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
        for (s in streams) {
            if (muted.contains(s)) continue
            try {
                if (!audio.isStreamMute(s)) {
                    audio.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0)
                    muted.add(s)
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun scheduleUnmute() {
        if (muted.isEmpty()) return
        main.removeCallbacks(unmuteRunnable)
        main.postDelayed(unmuteRunnable, 600)
    }

    private fun unmuteBeeps() {
        for (s in muted) {
            try {
                audio.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0)
            } catch (e: Exception) {
            }
        }
        muted.clear()
    }

    // ---------- wake word (offline, silent) ----------

    private fun startWake() {
        val m = VoskModel.model
        if (m != null) {
            startVosk(m)
            return
        }
        if (fallback) {
            startRecognizer(false)
            return
        }
        if (loading) return
        loading = true
        Thread {
            var ok = VoskModel.isDownloaded(ctx)
            if (!ok) {
                main.post { cb.onStatus("Downloading my wake word ears (40 MB). One time only.") }
                ok = VoskModel.download(ctx) { p -> main.post { cb.onStatus("Downloading wake word model " + p + "%") } }
            }
            val model = if (ok) VoskModel.load(ctx) else null
            main.post {
                loading = false
                if (model == null) {
                    fallback = true
                    cb.onStatus("Offline wake word failed. Using backup listening, it may beep.")
                } else {
                    cb.onStatus("Wake word ready. Say Max.")
                }
                if (mode == Mode.WAKE) restart(0)
            }
        }.start()
    }

    private fun startVosk(m: Model) {
        stopVosk()
        try {
            val r = Recognizer(m, 16000.0f, "[\"max\", \"macs\", \"[unk]\"]")
            val s = SpeechService(r, 16000.0f)
            voskRec = r
            vosk = s
            s.startListening(object : VoskListener {
                override fun onPartialResult(hypothesis: String?) { voskHeard(hypothesis, "partial") }
                override fun onResult(hypothesis: String?) { voskHeard(hypothesis, "text") }
                override fun onFinalResult(hypothesis: String?) {}
                override fun onError(exception: Exception?) {
                    main.post { if (mode == Mode.WAKE) restart(1000) }
                }
                override fun onTimeout() {}
            })
        } catch (e: Exception) {
            stopVosk()
            restart(1500)
        }
    }

    private fun voskHeard(h: String?, key: String) {
        if (h == null) return
        main.post {
            if (mode == Mode.WAKE) {
                val txt = try { JSONObject(h).optString(key) } catch (e: Exception) { "" }
                val words = txt.split(" ")
                if (words.contains("max") || words.contains("macs")) {
                    mode = Mode.OFF
                    stopVosk()
                    cb.onWake()
                }
            }
        }
    }

    private fun stopVosk() {
        val s = vosk
        val r = voskRec
        vosk = null
        voskRec = null
        try {
            s?.cancel()
            s?.shutdown()
        } catch (e: Exception) {
        }
        try {
            r?.close()
        } catch (e: Exception) {
        }
    }

    // ---------- Google recognizer (commands, and backup wake) ----------

    private fun startRecognizer(command: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            mode = Mode.OFF
            cb.onError("No speech recognition service found. Install or enable Google speech services.")
            return
        }
        if (command) muteBeeps()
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
            scheduleUnmute()
            cb.onError("I need the microphone permission.")
            return
        }
        if (mode == Mode.COMMAND) {
            mode = Mode.OFF
            destroy()
            scheduleUnmute()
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
                    if (wakeRe.containsMatchIn(t)) {
                        mode = Mode.OFF
                        destroy()
                        cb.onWake()
                        return
                    }
                }
                restart(100)
            }
            Mode.COMMAND -> {
                mode = Mode.OFF
                destroy()
                scheduleUnmute()
                cb.onCommand(list.firstOrNull())
            }
            Mode.OFF -> {}
        }
    }
}
