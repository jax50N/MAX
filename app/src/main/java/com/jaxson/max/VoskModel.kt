package com.jaxson.max

import android.content.Context
import org.vosk.Model
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Small offline English model used only to catch the wake word "Max". Downloaded once (about 40 MB). */
object VoskModel {
    private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    private const val DIR = "vosk-model-small-en"

    @Volatile var model: Model? = null

    private fun dir(ctx: Context) = File(ctx.filesDir, DIR)

    fun isDownloaded(ctx: Context): Boolean = File(dir(ctx), "am/final.mdl").exists()

    fun download(ctx: Context, onProgress: (Int) -> Unit): Boolean {
        val tmp = File(ctx.filesDir, "vosk-tmp")
        return try {
            tmp.deleteRecursively()
            tmp.mkdirs()
            val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            val total = conn.contentLength.toLong()
            var lastPct = -1
            val counting = Counting(BufferedInputStream(conn.inputStream)) { n ->
                if (total > 0) {
                    val pct = (n * 100 / total).toInt()
                    if (pct / 10 != lastPct / 10) {
                        lastPct = pct
                        onProgress(pct)
                    }
                }
            }
            ZipInputStream(counting).use { zin ->
                var e = zin.nextEntry
                while (e != null) {
                    val name = e.name.substringAfter('/', "")
                    if (name.isNotEmpty()) {
                        val f = File(tmp, name)
                        if (!f.canonicalPath.startsWith(tmp.canonicalPath)) throw SecurityException("bad zip")
                        if (e.isDirectory) {
                            f.mkdirs()
                        } else {
                            f.parentFile?.mkdirs()
                            FileOutputStream(f).use { out -> zin.copyTo(out) }
                        }
                    }
                    e = zin.nextEntry
                }
            }
            conn.disconnect()
            val target = dir(ctx)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) return false
            isDownloaded(ctx)
        } catch (e: Exception) {
            tmp.deleteRecursively()
            false
        }
    }

    @Synchronized
    fun load(ctx: Context): Model? {
        val existing = model
        if (existing != null) return existing
        return try {
            val m = Model(dir(ctx).absolutePath)
            model = m
            m
        } catch (e: Throwable) {
            null
        }
    }

    private class Counting(inp: InputStream, val onRead: (Long) -> Unit) : FilterInputStream(inp) {
        private var n = 0L

        override fun read(): Int {
            val r = super.read()
            if (r >= 0) bump(1)
            return r
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val r = super.read(b, off, len)
            if (r > 0) bump(r.toLong())
            return r
        }

        private fun bump(k: Long) {
            n += k
            onRead(n)
        }
    }
}
