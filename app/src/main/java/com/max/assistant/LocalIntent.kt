package com.max.assistant

import org.json.JSONObject

/** Instant, offline classifier for simple device commands. Returns (tool, args) or null to fall through to the cloud LLM. */
object LocalIntent {
    private fun o(vararg p: Pair<String, Any>): JSONObject {
        val j = JSONObject()
        for (x in p) j.put(x.first, x.second)
        return j
    }

    fun parse(raw: String): Pair<String, JSONObject>? {
        val t = raw.trim().lowercase().trimEnd('.', '!', '?')
        val off = Regex("\\b(off|disable|deactivate)\\b").containsMatchIn(t)

        if (Regex("\\b(flashlight|torch)\\b").containsMatchIn(t)) return Pair("set_flashlight", o("on" to !off))
        if (Regex("\\bwi-?fi\\b").containsMatchIn(t)) return Pair("open_settings_panel", o("panel" to "wifi"))
        if (t.contains("bluetooth")) return Pair("open_settings_panel", o("panel" to "bluetooth"))
        if (Regex("do not disturb|\\bdnd\\b").containsMatchIn(t)) return Pair("set_dnd", o("on" to !off))

        Regex("volume (?:to )?(\\d{1,3})").find(t)?.let {
            return Pair("set_volume", o("level" to it.groupValues[1].toInt().coerceIn(0, 100)))
        }
        if (Regex("\\bvolume up\\b|\\blouder\\b").containsMatchIn(t)) return Pair("set_volume", o("direction" to "up"))
        if (Regex("\\bvolume down\\b|\\bquieter\\b").containsMatchIn(t)) return Pair("set_volume", o("direction" to "down"))
        if (t == "mute" || t == "mute volume") return Pair("set_volume", o("direction" to "mute"))

        Regex("brightness (?:to )?(\\d{1,3})").find(t)?.let {
            return Pair("set_brightness", o("level" to it.groupValues[1].toInt().coerceIn(0, 100)))
        }

        Regex("alarm (?:for|at) (\\d{1,2})(?::(\\d{2}))? ?(am|pm)?").find(t)?.let {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[3]
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h in 0..23 && m in 0..59) return Pair("set_alarm", o("hour" to h, "minute" to m))
        }

        Regex("timer (?:for )?(\\d+) ?(second|sec|minute|min|hour|hr)").find(t)?.let {
            val n = it.groupValues[1].toInt()
            val unit = it.groupValues[2]
            val secs = if (unit.startsWith("sec")) n else if (unit.startsWith("min")) n * 60 else n * 3600
            return Pair("set_timer", o("seconds" to secs))
        }

        Regex("^(?:go )?(back|home)$").find(t)?.let {
            return Pair("global_action", o("action" to it.groupValues[1]))
        }

        Regex("^(?:open|launch|start) ([a-z0-9 .&+'-]+)$").find(t)?.let {
            val n = it.groupValues[1].trim()
            if (!n.contains(" and ") && !n.contains(" then ") && n.split(" ").size <= 3) {
                return Pair("open_app", o("name" to n))
            }
        }

        Regex("^call ([a-z0-9 +()-]+)$").find(t)?.let {
            return Pair("call_phone", o("target" to it.groupValues[1].trim()))
        }
        return null
    }
}
