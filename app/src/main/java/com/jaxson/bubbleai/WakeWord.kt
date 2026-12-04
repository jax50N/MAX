package com.jaxson.bubbleai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Offline "Hey Max" detector (Vosk, small English model, grammar limited to the wake phrase).
 * Audio never leaves the phone. The 40 MB model is downloaded once on first run.
 */
class WakeWord(private val ctx: Context, private val onHeard: () -> Unit) {

    @Volatile var status: String = "starting"
    private var model: Model? = null
    private var service: SpeechService? = null
    @Volatile private var loading = false
    private var lastTry = 0L
    private var fired = false

    private val modelDir = File(ctx.filesDir, "vosk/vosk-model-small-en-us-0.15")

    fun hasModel(): Boolean = model != null

    private fun isOnDisk(): Boolean = File(modelDir, "am").exists() && File(modelDir, "conf").exists()

    /** loads (downloading first if needed) on a background thread; retries at most once a minute */
    fun prepare() {
        if (model != null || loading) return
        val now = System.currentTimeMillis()
        if (now - lastTry < 60000) return
        lastTry = now
        loading = true
        Thread {
            try {
                if (!isOnDisk()) {
                    status = "downloading 0%"
                    download()
                }
                status = "loading"
                model = Model(modelDir.absolutePath)
                status = "ready"
            } catch (e: Exception) {
                status = "error: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                loading = false
            }
        }.start()
    }

    private fun download() {
        val zip = File(ctx.cacheDir, "vosk.zip")
        val c = URL(MODEL_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        val total = c.contentLength.toLong()
        c.inputStream.use { inp ->
            zip.outputStream().use { out ->
                val buf = ByteArray(65536)
                var done = 0L
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0) status = "downloading " + (done * 100 / total) + "%"
                }
            }
        }
        status = "unpacking"
        val root = File(ctx.filesDir, "vosk")
        root.mkdirs()
        val rootPath = root.canonicalPath + File.separator
        ZipInputStream(zip.inputStream()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val f = File(root, e.name)
                if (!f.canonicalPath.startsWith(rootPath)) throw SecurityException("bad zip entry")
                if (e.isDirectory) f.mkdirs()
                else {
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zin.copyTo(it) }
                }
                e = zin.nextEntry
            }
        }
        zip.delete()
    }

    fun start() {
        if (service != null) return
        val m = model ?: return
        try {
            fired = false
            val rec = Recognizer(m, 16000.0f, "[\"hey max\", \"hey mac\", \"[unk]\"]")
            val svc = SpeechService(rec, 16000.0f)
            svc.startListening(object : RecognitionListener {
                override fun onPartialResult(h: String?) { check(h) }
                override fun onResult(h: String?) { check(h) }
                override fun onFinalResult(h: String?) {}
                override fun onError(e: Exception?) { status = "error: " + (e?.message ?: "mic"); }
                override fun onTimeout() {}
            })
            service = svc
            status = "listening for \"Hey Max\""
        } catch (e: Exception) {
            status = "error: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun check(h: String?) {
        val t = h ?: return
        if (!fired && (t.contains("hey max") || t.contains("hey mac"))) {
            fired = true
            onHeard()
        }
    }

    fun stop() {
        val s = service ?: return
        service = null
        try { s.stop(); s.shutdown() } catch (e: Exception) { }
        if (model != null) status = "ready"
    }

    fun release() {
        stop()
        try { model?.close() } catch (e: Exception) { }
        model = null
    }

    companion object {
        const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    }
}
