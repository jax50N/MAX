package app.max

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import androidx.compose.runtime.*
import org.json.JSONObject
import org.vosk.*
import org.vosk.android.*

class WakeService : Service(), RecognitionListener {
  companion object {
    var live: WakeService? = null
    var onWake: (() -> Unit)? = null
    var running by mutableStateOf(false)
  }
  private var model: Model? = null
  private var speech: SpeechService? = null
  private var recognizer: Recognizer? = null
  private val handler = Handler(Looper.getMainLooper())
  private val start = Runnable { begin() }

  override fun onBind(i: Intent?): IBinder? = null

  private fun notice(text: String, channel: String): Notification {
    val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).putExtra("listen", true),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val stop = PendingIntent.getService(this, 2, Intent(this, WakeService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(this, channel).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("MAX").setContentText(text)
      .setContentIntent(open).addAction(Notification.Action.Builder(null, "Stop", stop).build()).setOnlyAlertOnce(true).build()
  }

  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
    if (i?.action == "stop") { stopSelf(); return START_NOT_STICKY }
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("wake", "Wake word listening", NotificationManager.IMPORTANCE_LOW))
    // High importance so it is seen, but silent: no alert sounds.
    nm.createNotificationChannel(NotificationChannel("heard", "Wake word heard", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
    val n = notice("Microphone is listening for \"Max\"", "wake")
    if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
    if (live == null) {
      live = this; running = true
      StorageService.unpack(this, "model-en-us", "model", { if (live === this) { model = it; begin() } }, { fail() })
    }
    return START_NOT_STICKY
  }

  private fun begin() {
    val m = model ?: return
    if (speech != null) return
    try {
      val r = Recognizer(m, 16000f, "[\"max\", \"[unk]\"]")
      recognizer = r
      speech = SpeechService(r, 16000f).also { it.startListening(this) }
    } catch (e: Exception) { fail() }
  }
  fun pause() { handler.removeCallbacks(start); speech?.stop(); speech?.shutdown(); speech = null; recognizer?.close(); recognizer = null }
  fun resumeSoon() { handler.removeCallbacks(start); handler.postDelayed(start, 4000) }
  private fun fail() {
    android.widget.Toast.makeText(this, "Wake word couldn't start. The speech model or microphone is unavailable.", 1).show()
    stopSelf()
  }

  override fun onResult(h: String?) {
    if (h == null || speech == null || JSONObject(h).optString("text") != "max") return
    handler.post {
      pause()
      val direct = onWake
      if (direct != null) direct()
      else getSystemService(NotificationManager::class.java).notify(2, notice("I heard you. Tap to speak.", "heard"))
    }
  }
  override fun onPartialResult(h: String?) {}
  override fun onFinalResult(h: String?) {}
  override fun onError(e: Exception?) { fail() }
  override fun onTimeout() {}
  override fun onDestroy() { pause(); model?.close(); model = null; live = null; running = false; super.onDestroy() }
}
