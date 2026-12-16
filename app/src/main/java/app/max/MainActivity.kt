package app.max
import android.Manifest.permission.*
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.*
import java.util.Locale
import java.util.concurrent.FutureTask

class MainActivity : Activity(), RecognitionListener {
    private lateinit var s: Store
    private lateinit var actions: Actions
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var orb: Button
    private var ear: SpeechRecognizer? = null
    private var busy = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        s = Store(this); actions = Actions(this, s); tts = TextToSpeech(this) {}
        setShowWhenLocked(true); setTurnScreenOn(true)
        val root = LinearLayout(this).apply { orientation = 1; gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(Color.rgb(8, 12, 22)); setPadding(40, 60, 40, 40) }
        status = TextView(this).apply { text = "Tap to talk"; textSize = 20f; setTextColor(Color.CYAN); gravity = Gravity.CENTER }
        orb = Button(this).apply { text = "MAX"; textSize = 28f; setBackgroundResource(R.drawable.icon); setTextColor(Color.BLACK); setOnClickListener { listen() } }
        log = TextView(this).apply { textSize = 16f; setTextColor(Color.WHITE) }
        root.addView(orb, LinearLayout.LayoutParams(420, 420))
        root.addView(status)
        root.addView(ScrollView(this).apply { addView(log) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply { text = "Settings"; setOnClickListener { settings() } })
        setContentView(root)
        requestPermissions(arrayOf(RECORD_AUDIO, CALL_PHONE, READ_CONTACTS, "android.permission.POST_NOTIFICATIONS"), 1)
        if (s.key.isEmpty()) settings()
        onNewIntent(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.getBooleanExtra("wake", false) || i.action == Intent.ACTION_ASSIST) { i.removeExtra("wake"); orb.postDelayed({ listen() }, 500) }
    }
    override fun onResume() { super.onResume(); WakeService.paused = true; WakeService.live?.mute(); wake() }
    override fun onStop() { super.onStop(); ear?.destroy(); ear = null; tts.stop(); WakeService.paused = false; WakeService.live?.listen() }
    override fun onDestroy() { tts.shutdown(); super.onDestroy() }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) = wake()

    private fun wake() {
        val i = Intent(this, WakeService::class.java)
        if (!s.wake) stopService(i)
        else if (checkSelfPermission(RECORD_AUDIO) == 0) startForegroundService(i)
    }

    private fun listen() {
        if (busy) return
        tts.stop(); ear?.destroy()
        ear = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(this)
            it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, s.lang))
        }
        status.text = "Listening..."
    }

    private fun ask(text: String) {
        busy = true; status.text = "Thinking..."; log.append("\nYou: $text\n")
        Thread {
            val reply = try {
                Brain(s).ask(text) { n, j -> FutureTask { actions.run(n, j) }.also { runOnUiThread(it) }.get() }
            } catch (e: Exception) { "Error: ${e.message}" }
            runOnUiThread {
                busy = false; status.text = "Tap to talk"; log.append("MAX: $reply\n")
                tts.language = Locale.forLanguageTag(if (reply.any { it in '\u0D00'..'\u0D7F' }) "ml-IN" else "en-IN")
                tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "r")
            }
        }.start()
    }

    private fun settings() {
        fun field(h: String, v: String) = EditText(this).apply { hint = h; setText(v) }
        val key = field("Gemini API key", s.key).apply { inputType = 129 }
        val model = field("Model", s.model)
        val lang = field("Speech language: ml-IN or en-IN", s.lang)
        val mem = field("Memory (edit or delete lines)", s.memory)
        val wake = Switch(this).apply { text = "Hey MAX wake word"; isChecked = s.wake }
        val box = LinearLayout(this).apply { orientation = 1; listOf(key, model, lang, mem, wake).forEach { addView(it) } }
        AlertDialog.Builder(this).setTitle("Settings").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                s.key = key.text.toString().trim(); s.model = model.text.toString().trim()
                s.lang = lang.text.toString().trim(); s.memory = mem.text.toString(); s.wake = wake.isChecked
                wake()
                if (s.wake && !Settings.canDrawOverlays(this))
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            .setNeutralButton("Clear history") { _, _ -> s.history = org.json.JSONArray(); log.text = "" }.show()
    }

    override fun onResults(r: Bundle) { r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { ask(it) } }
    override fun onError(e: Int) { status.text = "Didn't hear (error $e). Tap again" }
    override fun onRmsChanged(v: Float) { val k = 1f + v.coerceIn(0f, 10f) / 40f; orb.scaleX = k; orb.scaleY = k }
    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(p: Bundle?) {}
    override fun onEvent(t: Int, p: Bundle?) {}
}
