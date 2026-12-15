package app.max

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

fun log(p: SharedPreferences, event: String) {
  if (p.getBoolean("diag", false)) p.edit().putString("log", (p.getString("log", "")!! + event + "\n").takeLast(2000)).apply()
}

@Composable
fun SettingsScreen(p: SharedPreferences, tts: TextToSpeech, changed: () -> Unit, wake: (Boolean) -> Unit, back: () -> Unit) {
  var version by remember { mutableIntStateOf(0) }
  val context = LocalContext.current
  fun save(edit: SharedPreferences.Editor.() -> Unit) { p.edit().apply(edit).apply(); version++; changed() }
  BackHandler(onBack = back)
  MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) {
    key(version) {
      Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable fun item(label: String, click: () -> Unit) = OutlinedButton(click, Modifier.fillMaxWidth()) { Text(label) }
        fun next(key: String, options: List<String>) = save { putString(key, options[(options.indexOf(p.getString(key, options[0])) + 1) % options.size]) }
        item("Back", back)
        item(if (WakeService.running) "Turn wake word off" else "Turn wake word on (uses battery, shows a notification)") { wake(!WakeService.running) }
        item("Listening language: ${p.getString("lang", "auto")}") { next("lang", listOf("auto", "en-IN", "ml-IN")) }
        item("Reply language: ${p.getString("reply", "auto")}") { next("reply", listOf("auto", "en", "ml")) }
        for (code in listOf("en", "ml")) {
          val voices = tts.voices.orEmpty().filter { it.locale.language == code && !it.isNetworkConnectionRequired }.map { it.name }.sorted()
          item("Voice ($code): ${p.getString("voice-$code", null) ?: if (voices.isEmpty()) "none installed" else "default"}") {
            if (voices.isNotEmpty()) next("voice-$code", voices)
          }
        }
        item("Diagnostics: ${if (p.getBoolean("diag", false)) "on" else "off"}") { save { putBoolean("diag", !p.getBoolean("diag", false)) } }
        item("Clear MAX data") { wake(false); save { clear() } }
        item("Android permissions") {
          context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
        Text("Assistant: mock, offline rules. No AI service is connected.")
        Text(p.getString("log", "")!!)
      }
    }
  } }
}
