package com.max.assistant

import org.json.JSONObject

/** Instant offline classifier for common commands. Returns (tool, args) or null to fall through to the cloud LLM. */
object LocalIntent {
    private fun o(vararg p: Pair<String, Any>): JSONObject {
        val j = JSONObject()
        for (x in p) j.put(x.first, x.second)
        return j
    }
    private fun has(t: String, re: String) = Regex(re).containsMatchIn(t)
    private fun tool(n: String, vararg p: Pair<String, Any>) = Pair(n, o(*p))

    fun parse(raw: String): Pair<String, JSONObject>? {
        val t = raw.trim().lowercase()
            .replace(Regex("^(hey |ok |okay )?max[, ]+"), "")
            .replace(Regex("^(please |can you |could you )"), "")
            .trimEnd('.', '!', '?').trim()
        if (t.isEmpty()) return null
        val off = has(t, "\\b(off|disable|deactivate)\\b")

        if (Regex("^(stop|cancel|never ?mind|forget it|be quiet|quiet|shut up|that's all|thanks|thank you)$").matches(t)) return tool("dismiss")

        if (has(t, "\\b(flashlight|torch)\\b")) return tool("set_flashlight", "on" to !off)
        if (has(t, "\\bwi-?fi\\b")) return if (has(t, "settings")) tool("open_settings_panel", "panel" to "wifi") else tool("toggle_setting", "setting" to "wifi", "on" to !off)
        if (has(t, "bluetooth")) return if (has(t, "settings")) tool("open_settings_panel", "panel" to "bluetooth") else tool("toggle_setting", "setting" to "bluetooth", "on" to !off)
        if (has(t, "airplane mode|flight mode")) return tool("toggle_setting", "setting" to "airplane", "on" to !off)
        if (has(t, "do not disturb|\\bdnd\\b")) return tool("set_dnd", "on" to !off)

        Regex("volume (?:to )?(\\d{1,3})").find(t)?.let { return tool("set_volume", "level" to it.groupValues[1].toInt().coerceIn(0, 100)) }
        if (has(t, "\\bvolume up\\b|\\blouder\\b|turn it up")) return tool("set_volume", "direction" to "up")
        if (has(t, "\\bvolume down\\b|\\bquieter\\b|turn it down")) return tool("set_volume", "direction" to "down")
        if (t == "mute" || t == "mute volume" || t == "mute the phone") return tool("set_volume", "direction" to "mute")
        Regex("brightness (?:to )?(\\d{1,3})").find(t)?.let { return tool("set_brightness", "level" to it.groupValues[1].toInt().coerceIn(0, 100)) }

        if (has(t, "^(what'?s|what is) the time|what time is it|tell me the time|current time|what'?s the date|today'?s date|what day is it|what'?s today")) return tool("tell_time")
        if (has(t, "battery")) return tool("battery_status")

        if (has(t, "^(take a )?screenshot$|^take a screenshot")) return tool("global_action", "action" to "screenshot")
        if (has(t, "^lock (the )?(phone|screen)$")) return tool("global_action", "action" to "lock_screen")
        if (has(t, "^(read|check) (my )?(notifications|messages)|^what are my notifications|^any (new )?(notifications|messages)")) return tool("read_notifications", "limit" to 6)

        if (has(t, "^(pause|stop)( the)?( music| song| video| playback| it)?$")) return tool("media_control", "action" to "pause")
        if (has(t, "^(resume|play)( the)?( music| song| video| playback| it)?$")) return tool("media_control", "action" to "play")
        if (has(t, "^(next|skip)( this| the)?( song| track)?$")) return tool("media_control", "action" to "next")
        if (has(t, "^(previous|last)( song| track)?$|^go back to the previous (song|track)$")) return tool("media_control", "action" to "previous")
        Regex("^play (.+?)(?: on (spotify|youtube music|youtube|gaana|jiosaavn|wynk music|amazon music))?$").find(t)?.let {
            return tool("play_music", "query" to it.groupValues[1].trim(), "app" to it.groupValues[2])
        }

        Regex("(?:set (?:an |the |my )?alarm|wake me up) (?:for|at) (\\d{1,2})(?::(\\d{2}))? ?(am|pm|a\\.m\\.|p\\.m\\.)?").find(t)?.let {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[3].replace(".", "")
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h in 0..23 && m in 0..59) return tool("set_alarm", "hour" to h, "minute" to m)
        }
        Regex("timer (?:for )?(\\d+) ?(second|sec|minute|min|hour|hr)").find(t)?.let {
            val n = it.groupValues[1].toInt()
            val u = it.groupValues[2]
            return tool("set_timer", "seconds" to (if (u.startsWith("sec")) n else if (u.startsWith("min")) n * 60 else n * 3600))
        }
        if (has(t, "^(cancel|stop|dismiss) (the |my )?timer$")) return tool("cancel_timer")
        if (has(t, "^(show|open) (my )?alarms$")) return tool("show_alarms")

        if (has(t, "^(hang up|end (the )?call|cut (the )?call)$")) return tool("end_call")
        if (has(t, "^(answer|pick up)( the)?( call| phone)?$")) return tool("answer_call")
        Regex("^(?:call|phone|dial|ring) (.+)$").find(t)?.let { return tool("call_phone", "target" to it.groupValues[1].trim()) }

        Regex("^(?:open )?(?:whatsapp )?chat with (.+)$").find(t)?.let { return tool("open_whatsapp_chat", "target" to it.groupValues[1].trim()) }
        Regex("^open (.+?) (?:chat )?on whatsapp$").find(t)?.let { return tool("open_whatsapp_chat", "target" to it.groupValues[1].trim()) }

        Regex("^(?:what'?s |what is )?(?:the )?weather(?: like)?(?: in ([a-z ]+?))?(?: today| now| right now| outside)?$").find(t)?.let {
            return tool("get_weather", "location" to it.groupValues[1].trim())
        }

        if (has(t, "^(go )?back$")) return tool("global_action", "action" to "back")
        if (has(t, "^(go )?home$|^go to the home screen$")) return tool("global_action", "action" to "home")

        Regex("^(?:open|launch|start) ([a-z0-9 .&+'-]+)$").find(t)?.let {
            val n = it.groupValues[1].trim()
            if (!n.contains(" and ") && !n.contains(" then ") && n.split(" ").size <= 3) return tool("open_app", "name" to n)
        }
        return null
    }
}
