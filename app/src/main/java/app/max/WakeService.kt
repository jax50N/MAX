package app.max
import android.app.*
import android.content.Intent
import android.os.IBinder
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Offline "hey max" detection. Audio never leaves the phone here. */
class WakeService : Service(), RecognitionListener {
    companion object { var live: WakeService? = null; var paused = false }
    private var model: Model? = null
    private var speech: SpeechService? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (live != null) return START_NOT_STICKY
        live = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("wake", "Wake word", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "wake").setSmallIcon(R.drawable.icon).setContentTitle("MAX listening for \"Hey MAX\"").build())
        StorageService.unpack(this, "model", "model", { m -> model = m; listen() }, { stopSelf() })
        return START_NOT_STICKY
    }

    fun listen() {
        val m = model ?: return
        if (paused || speech != null || live == null) return
        speech = SpeechService(Recognizer(m, 16000f, "[\"hey max\", \"[unk]\"]"), 16000f).also { it.startListening(this) }
    }
    fun mute() { speech?.stop(); speech?.shutdown(); speech = null }

    override fun onResult(h: String) {
        if (!h.contains("hey max")) return
        paused = true; mute()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("wake", true))
    }
    override fun onPartialResult(h: String) {}
    override fun onFinalResult(h: String) {}
    override fun onError(e: Exception) { mute() }
    override fun onTimeout() {}
    override fun onDestroy() { mute(); live = null }
}
