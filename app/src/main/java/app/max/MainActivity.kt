package app.max

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.*
import android.speech.*
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.util.Locale

class MainActivity : ComponentActivity() {
  private var status by mutableStateOf("Ready")
  private var detail by mutableStateOf("Tap and speak")
  private var lang by mutableStateOf("auto")
  private var settings by mutableStateOf(false)
  private val prefs by lazy { getSharedPreferences("max", MODE_PRIVATE) }
  private var listening by mutableStateOf(false)
  private var recognizer: SpeechRecognizer? = null
  private lateinit var tts: TextToSpeech
  private var ttsReady = false
  private var pending: (() -> Unit)? = null
  private var picking: Action? = null
  private var replyMl = false

  private val mic = registerForActivityResult(RequestPermission()) {
    if (it) listen() else say("I need microphone permission to hear you.", "കേൾക്കാൻ മൈക്രോഫോൺ അനുമതി വേണം.")
  }
  private val picker = registerForActivityResult(StartActivityForResult()) { r ->
    val action = picking; picking = null
    val uri = r.data?.data
    if (r.resultCode != RESULT_OK || uri == null || action == null) { cancel(); return@registerForActivityResult }
    val cols = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
    contentResolver.query(uri, cols, null, null, null)?.use { c ->
      if (c.moveToFirst()) confirm(action, c.getString(0).orEmpty(), c.getString(1).orEmpty())
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    lang = prefs.getString("lang", "auto")!!
    tts = TextToSpeech(this) { ttsReady = it == TextToSpeech.SUCCESS }
    setContent { if (settings) SettingsScreen(prefs, tts, { lang = prefs.getString("lang", "auto")!! }, { setWake(it) }, { settings = false }) else Home() }
    fromNotification(intent)
  }
  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); fromNotification(intent) }
  private fun fromNotification(i: Intent) { if (i.getBooleanExtra("listen", false)) { i.removeExtra("listen"); window.decorView.post { listen() } } }
  override fun onStart() { super.onStart(); WakeService.onWake = { listen() } }

  private val wakePerms = registerForActivityResult(RequestMultiplePermissions()) {
    if (it.values.all { ok -> ok }) startForegroundService(Intent(this, WakeService::class.java))
    else say("The wake word needs microphone and notification permission.", "മൈക്രോഫോൺ, നോട്ടിഫിക്കേഷൻ അനുമതികൾ വേണം.")
  }
  private fun setWake(on: Boolean) {
    if (!on) { stopService(Intent(this, WakeService::class.java)); return }
    var p = arrayOf(Manifest.permission.RECORD_AUDIO)
    if (android.os.Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
    wakePerms.launch(p)
  }
  override fun onStop() { super.onStop(); WakeService.onWake = null; stopMic(); WakeService.live?.resumeSoon() }
  override fun onDestroy() { tts.shutdown(); super.onDestroy() }

  private fun stopMic() { recognizer?.destroy(); recognizer = null; listening = false }
  private fun cancel() { stopMic(); tts.stop(); pending = null; picking = null; status = "Ready"; detail = "Cancelled"; WakeService.live?.resumeSoon() }

  private fun say(en: String, ml: String) {
    val pref = prefs.getString("reply", "auto")
    val wantMl = if (pref == "auto") replyMl else pref == "ml"
    detail = if (wantMl) ml else en
    if (!ttsReady) return
    val ok = tts.setLanguage(Locale.forLanguageTag(if (wantMl) "ml-IN" else "en-GB")) >= TextToSpeech.LANG_AVAILABLE
    if (!ok) {
      detail += "\nThis voice isn't installed. Add it in Android text-to-speech settings."
      if (wantMl) return
    }
    tts.voices?.firstOrNull { it.name == prefs.getString(if (wantMl) "voice-ml" else "voice-en", null) }?.let { tts.voice = it }
    tts.speak(if (wantMl) ml else en, TextToSpeech.QUEUE_FLUSH, null, "max")
  }

  private fun listen() {
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { mic.launch(Manifest.permission.RECORD_AUDIO); return }
    WakeService.live?.pause(); stopMic(); tts.stop()
    replyMl = lang == "ml-IN"
    if (!SpeechRecognizer.isRecognitionAvailable(this)) { say("No speech service is available on this phone.", "ഈ ഫോണിൽ സ്പീച്ച് സേവനം ലഭ്യമല്ല."); return }
    recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
      setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) { status = "Listening" }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { status = "Thinking" }
        override fun onPartialResults(b: Bundle?) {}
        override fun onEvent(t: Int, b: Bundle?) {}
        override fun onError(e: Int) {
          stopMic(); WakeService.live?.resumeSoon(); log(prefs, "speech error $e"); status = if (pending != null) "Confirm" else "Ready"
          say("I couldn't hear that (error $e). Try again, or check the language and network.", "കേൾക്കാനായില്ല. വീണ്ടും ശ്രമിക്കൂ, അല്ലെങ്കിൽ ഭാഷ മാറ്റൂ.")
        }
        override fun onResults(b: Bundle?) {
          stopMic(); WakeService.live?.resumeSoon()
          val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          val score = b?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull() ?: -1f
          if (text.isBlank() || (score > 0f && score < 0.45f)) {
            status = if (pending != null) "Confirm" else "Ready"
            say("I'm not sure I heard you. Please repeat.", "വ്യക്തമായില്ല. ഒന്നുകൂടി പറയൂ.")
          } else heard(text)
        }
      })
      val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "auto") "en-IN" else lang)
      if (lang == "auto" && android.os.Build.VERSION.SDK_INT >= 34) request
        .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
        .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
        .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, arrayListOf("en-IN", "ml-IN"))
        .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf("en-IN", "ml-IN"))
      startListening(request)
    }
    listening = true; status = "Starting"
  }

  private fun heard(text: String) {
    replyMl = text.any { it in '\u0D00'..'\u0D7F' }
    status = "Ready"
    val word = text.lowercase().trim().trimEnd('.', '!')
    val run = pending
    pending = null
    if (run != null && word in listOf("yes", "yes please", "confirm", "yes call", "yes send", "അതെ", "ശരി")) { run(); return }
    if (word in listOf("no", "cancel", "stop", "വേണ്ട", "നിർത്തൂ")) { cancel(); return }
    val a = MockAssistant.interpret(text)
    log(prefs, "action ${a.javaClass.simpleName}")
    when (a) {
      is Action.Clarify -> say(a.en, a.ml)
      is Action.Call, is Action.Message -> {
        picking = a
        val who = if (a is Action.Call) a.who else (a as Action.Message).who
        say("Please choose $who from your contacts.", "കോൺടാക്റ്റിൽ നിന്ന് $who തിരഞ്ഞെടുക്കൂ.")
        launchSafe { picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
      }
      is Action.Alarm -> {
        val t = String.format(Locale.US, "%02d:%02d", a.hour, a.minute)
        val rep = if (a.days.isEmpty()) "" else " repeating on ${a.days.joinToString { java.text.DateFormatSymbols(Locale.US).weekdays[it] }}"
        ask("Set an alarm for $t$rep, ${java.util.TimeZone.getDefault().id} time, labelled MAX?", "$t$rep ന് MAX എന്ന അലാറം വെക്കട്ടേ?") {
          open(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, a.minute).apply { if (a.days.isNotEmpty()) putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(a.days)) }.putExtra(AlarmClock.EXTRA_MESSAGE, "MAX"))
        }
      }
      is Action.Play -> open(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(android.app.SearchManager.QUERY, a.query))
      is Action.Open -> {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val all = packageManager.queryIntentActivities(main, 0)
        val exact = all.filter { it.loadLabel(packageManager).toString().equals(a.app, true) }
        val hits = exact.ifEmpty { all.filter { it.loadLabel(packageManager).toString().contains(a.app, true) } }
        val hit = hits.singleOrNull()
        if (hit == null) say("I couldn't find one clear match. Say the full app name, or open it yourself.", "കൃത്യമായ ആപ്പ് കണ്ടെത്താനായില്ല. മുഴുവൻ പേര് പറയൂ.")
        else open(main.setClassName(hit.activityInfo.packageName, hit.activityInfo.name))
      }
    }
  }

  private fun ask(en: String, ml: String, run: () -> Unit) {
    pending = run; status = "Confirm"
    say("$en Tap the microphone and say yes.", "$ml മൈക്ക് അമർത്തി അതെ എന്ന് പറയൂ.")
  }

  private fun confirm(a: Action, name: String, number: String) {
    if (a is Action.Call) ask("Open the dialer for $name, $number?", "$name, $number: ഡയലർ തുറക്കട്ടേ?") {
      open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } else if (a is Action.Message) ask("Open WhatsApp for $name, $number, with: ${a.text}?", "$name, $number: \"${a.text}\" വാട്സ്ആപ്പിൽ തുറക്കട്ടേ?") {
      val digits = number.filter { it.isDigit() }
      // Without a country code, let the user pick the chat instead of guessing one.
      val intent = if (number.trim().startsWith("+")) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=${Uri.encode(a.text)}"))
        else if (a.text.isEmpty()) packageManager.getLaunchIntentForPackage("com.whatsapp")
        else Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.text)
      if (intent == null) say("WhatsApp isn't available.", "വാട്സ്ആപ്പ് ലഭ്യമല്ല.") else open(intent.setPackage("com.whatsapp"))
    }
  }

  private fun launchSafe(block: () -> Unit) {
    try { block() } catch (e: Exception) {
      picking = null
      say("No app on this phone can do that.", "ഇത് ചെയ്യാൻ കഴിയുന്ന ആപ്പ് ഇല്ല.")
    }
  }
  private fun open(i: Intent) = launchSafe {
    startActivity(i)
    status = "Ready"; detail = "Handed to the other app. Check there to finish."
  }

  @Composable private fun Home() {
    val brass = Color(0xFFD7B46A); val ivory = Color(0xFFF3F1E7)
    Column(Modifier.fillMaxSize().background(Color(0xFF10342B)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
      Text("MAX", color = brass, fontSize = 56.sp, fontFamily = FontFamily.Serif)
      Button(onClick = { listen() }, shape = CircleShape, modifier = Modifier.semantics { contentDescription = if (listening) "Microphone is on" else "Speak to MAX" }.size(208.dp).border(3.dp, brass, CircleShape).padding(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (listening) Color(0xFFB3362D) else brass, contentColor = if (listening) Color.White else Color(0xFF10342B))) {
        Text(if (listening) "Mic on" else "Speak", fontSize = 24.sp, textAlign = TextAlign.Center)
      }
      Text(status, color = ivory, fontSize = 28.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
      Text(detail, color = ivory, fontSize = 18.sp, textAlign = TextAlign.Center)
      OutlinedButton(onClick = { cancel() }) { Text("Stop / cancel", color = ivory) }
      TextButton(onClick = { cancel(); settings = true }) { Text("Settings", color = brass) }
      if (WakeService.running) TextButton(onClick = { setWake(false) }) { Text("Wake word is on. Turn off", color = brass) }
    }
  }
}
