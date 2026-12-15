package app.max

sealed interface Action {
  data class Open(val app: String) : Action
  data class Call(val who: String) : Action
  data class Message(val who: String, val text: String) : Action
  data class Alarm(val hour: Int, val minute: Int, val days: List<Int> = emptyList()) : Action
  data class Play(val query: String) : Action
  data class Clarify(val en: String, val ml: String) : Action
}

private fun find(p: String, s: String) = Regex(p, RegexOption.IGNORE_CASE).find(s)?.groupValues

fun parse(raw: String, now: java.util.Calendar = java.util.Calendar.getInstance()): Action {
  val s = raw.trim().trimEnd('.', '?', '!')
  val unknown = Action.Clarify("I didn't understand. Please say it again.", "മനസ്സിലായില്ല. ഒന്നുകൂടി പറയാമോ?")
  if (find("\\b(don't|do not|never)\\b|വേണ്ട", s) != null) return unknown
  if (find("alarm|അലാറം", s) != null) return alarm(s, now)
  find("^(?:send (?:a )?)?(?:whatsapp )?(?:message|whatsapp) (?:to )?(.+?) (?:saying|that) (.+)$", s)?.let { return Action.Message(it[1], it[2]) }
  find("^(.+?)\\s*(?:ന്|നു)\\s+(?:മെസേജ്|സന്ദേശം) (?:അയക്കൂ|അയയ്ക്കൂ|അയക്കുക)\\s+(.+)$", s)?.let { return Action.Message(it[1], it[2]) }
  find("^whatsapp call (.+)$", s)?.let { return Action.Message(it[1], "") }
  find("^(?:please )?(?:call|phone|ring) (.+)$", s)?.let { return Action.Call(it[1]) }
  find("^(.+?)(?:നെ|യെ)?\\s*(?:വിളിക്കൂ|വിളിക്ക്|വിളിക്കുക|(?:call|കോൾ) ചെയ്യൂ)$", s)?.let { return Action.Call(it[1].trim()) }
  find("^(?:please )?play (.+)$", s)?.let { return Action.Play(it[1]) }
  find("^(.+?)\\s*(?:play ചെയ്യൂ|പ്ലേ ചെയ്യൂ|വെക്കൂ)$", s)?.let { return Action.Play(it[1]) }
  find("^(?:please )?(?:open|launch) (.+)$", s)?.let { return Action.Open(it[1]) }
  find("^(.+?)\\s*(?:തുറക്കൂ|തുറക്ക്|തുറക്കുക|open ചെയ്യൂ|ഓപ്പൺ ചെയ്യൂ)$", s)?.let { return Action.Open(it[1]) }
  return unknown
}

private fun alarm(s: String, now: java.util.Calendar): Action {
  val ask = Action.Clarify("Say the full request with a time and AM or PM, such as: alarm at 6:30 AM.", "സമയം വ്യക്തമായി പറയൂ. ഉദാ: രാവിലെ 6:30 അലാറം.")
  val no = Action.Clarify("The clock app can't take that date or change from me. Please do it there.", "അത് ക്ലോക്ക് ആപ്പിൽ നേരിട്ട് ചെയ്യൂ.")
  if (find("cancel|delete|stop", s) != null) return no
  val rel = find("(\\d+)\\s*(minute|മിനിറ്റ്|hour|മണിക്കൂർ)", s)
  if (rel != null) {
    val n = (rel[1].toIntOrNull() ?: return ask) * (if (rel[2].startsWith("h", true) || rel[2] == "മണിക്കൂർ") 60L else 1L)
    if (n !in 1L..1439L) return no
    val c = now.clone() as java.util.Calendar
    c.add(java.util.Calendar.MINUTE, n.toInt() + if (c.get(java.util.Calendar.SECOND) > 0) 1 else 0)
    return Action.Alarm(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
  }
  val names = listOf("sunday|ഞായർ", "monday|തിങ്കൾ", "tuesday|ചൊവ്വ", "wednesday|ബുധൻ", "thursday|വ്യാഴം", "friday|വെള്ളി", "saturday|ശനി")
  val named = names.indices.filter { find(names[it], s) != null }.map { it + 1 }
  val every = find("every|daily|എല്ലാ|ദിവസവും", s) != null
  val days = if (!every) emptyList() else named.ifEmpty { if (find("day|daily|ദിവസ", s) != null) (1..7).toList() else return no }
  if (!every && (named.isNotEmpty() || find("next week|ആഴ്ച", s) != null)) return no
  val m = find("(\\d{1,2})(?:[:. ](\\d{2}))?\\s*(a\\.?m\\b\\.?|p\\.?m\\b\\.?)?", s) ?: return ask
  var h = m[1].toInt()
  val min = m[2].toIntOrNull() ?: 0
  if (h > 23 || min > 59) return ask
  val am = m[3].startsWith("a", true) || "രാവിലെ" in s
  val pm = m[3].startsWith("p", true) || find("വൈകിട്ട്|വൈകുന്നേരം|ഉച്ച", s) != null || ("രാത്രി" in s && h in 7..11)
  if (h in 1..12) { if (am == pm) return ask; h = h % 12 + if (pm) 12 else 0 }
  val passed = h * 60 + min <= now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
  if (find("tomorrow|നാളെ", s) != null && !passed) return no
  return Action.Alarm(h, min, days)
}

interface Assistant { fun interpret(text: String): Action }
/** Mock assistant: offline rules only. A real service must return these same typed actions. */
object MockAssistant : Assistant { override fun interpret(text: String) = parse(text) }
