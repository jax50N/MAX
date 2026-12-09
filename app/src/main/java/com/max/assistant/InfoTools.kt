package com.max.assistant

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.CalendarContract
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Weather, news, Wikipedia, calendar, battery and time. All free, no extra keys. */
class InfoTools(private val ctx: Context) {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", "MAX/2.0").build()).execute().use { it.body?.string().orEmpty() }

    private fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun time(): String {
        val f = DateTimeFormatter.ofPattern("h:mm a 'on' EEEE, d MMMM", Locale.getDefault())
        return "It's " + LocalDateTime.now().format(f) + "."
    }

    fun battery(): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        if (level < 0) return "I can't read the battery."
        return "Battery is at ${level * 100 / scale} percent" + if (charging) " and charging." else "."
    }

    private fun lastLocation(): Location? {
        if (!granted(Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val lm = ctx.getSystemService(LocationManager::class.java)
        return lm.getProviders(true).mapNotNull {
            try { lm.getLastKnownLocation(it) } catch (e: SecurityException) { null }
        }.maxByOrNull { it.time }
    }

    private fun wmo(c: Int): String = when (c) {
        0 -> "clear sky"; 1 -> "mostly clear"; 2 -> "partly cloudy"; 3 -> "overcast"
        45, 48 -> "foggy"; 51, 53, 55 -> "drizzle"; 56, 57 -> "freezing drizzle"
        61 -> "light rain"; 63 -> "rain"; 65 -> "heavy rain"; 66, 67 -> "freezing rain"
        71, 73, 75, 77 -> "snow"; 80, 81 -> "rain showers"; 82 -> "violent rain showers"
        85, 86 -> "snow showers"; 95 -> "thunderstorms"; 96, 99 -> "thunderstorms with hail"
        else -> "mixed weather"
    }

    fun weather(place: String): String {
        var lat = 0.0
        var lon = 0.0
        var label = "Here"
        if (place.isBlank()) {
            val l = lastLocation() ?: return "I can't get your location. Tell me a city, or allow Location in the MAX app."
            lat = l.latitude
            lon = l.longitude
        } else {
            val res = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(place))).optJSONArray("results")
                ?: return "I couldn't find a place called $place."
            val r = res.getJSONObject(0)
            lat = r.getDouble("latitude")
            lon = r.getDouble("longitude")
            label = r.optString("name", place)
        }
        val j = JSONObject(get(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,apparent_temperature,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=1"
        ))
        val c = j.getJSONObject("current")
        val d = j.getJSONObject("daily")
        return "$label: ${wmo(c.getInt("weather_code"))}, ${c.getDouble("temperature_2m").roundToInt()} degrees, feels like " +
            "${c.getDouble("apparent_temperature").roundToInt()}. Today's high ${d.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()}, " +
            "low ${d.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()}, ${d.getJSONArray("precipitation_probability_max").optInt(0)} percent chance of rain."
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    fun news(topic: String): String {
        val cc = Locale.getDefault().country.ifBlank { "US" }
        val base = if (topic.isBlank()) "https://news.google.com/rss?" else "https://news.google.com/rss/search?q=" + Uri.encode(topic) + "&"
        val xml = get(base + "hl=en&gl=$cc&ceid=$cc:en")
        val titles = Regex("<item>\\s*<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .map { unescape(it.groupValues[1].replace("<![CDATA[", "").replace("]]>", "").trim()) }.take(5).toList()
        if (titles.isEmpty()) return "I couldn't fetch the news right now."
        return titles.joinToString(". ")
    }

    fun lookup(topic: String): String {
        val s = JSONObject(get("https://en.wikipedia.org/w/api.php?action=query&list=search&srlimit=1&format=json&srsearch=" + Uri.encode(topic)))
        val title = s.getJSONObject("query").getJSONArray("search").optJSONObject(0)?.getString("title")
            ?: return "I found nothing about $topic."
        val sum = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/" + Uri.encode(title.replace(' ', '_'))))
        return sum.optString("extract", "").take(600).ifBlank { "I found $title but no summary." }
    }

    private fun calendarId(): Long? {
        ctx.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = 1", arrayOf("500"),
            "${CalendarContract.Calendars.IS_PRIMARY} DESC"
        )?.use { cur -> if (cur.moveToFirst()) return cur.getLong(0) }
        return null
    }

    fun createEvent(title: String, start: String, end: String, location: String, description: String, reminder: Int): String {
        val zone = ZoneId.systemDefault()
        val s = LocalDateTime.parse(start).atZone(zone).toInstant().toEpochMilli()
        val e = if (end.isNotBlank()) LocalDateTime.parse(end).atZone(zone).toInstant().toEpochMilli() else s + 3_600_000L
        val id = if (granted(Manifest.permission.WRITE_CALENDAR)) calendarId() else null
        if (id == null) {
            launchIntent(ctx, Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e)
                .putExtra(CalendarContract.Events.EVENT_LOCATION, location)
                .putExtra(CalendarContract.Events.DESCRIPTION, description))
            return "I opened the calendar form. Allow Calendar in the MAX app and I can add events myself."
        }
        val cv = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, id)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, s)
            put(CalendarContract.Events.DTEND, e)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.HAS_ALARM, 1)
        }
        val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, cv) ?: return "I couldn't add that to the calendar."
        val rv = ContentValues().apply {
            put(CalendarContract.Reminders.EVENT_ID, ContentUris.parseId(uri))
            put(CalendarContract.Reminders.MINUTES, reminder)
            put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
        }
        ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rv)
        val t = LocalDateTime.parse(start).format(DateTimeFormatter.ofPattern("EEEE d MMMM 'at' h:mm a", Locale.getDefault()))
        return "Added $title on $t."
    }

    fun listEvents(day: String, days: Int): String {
        if (!granted(Manifest.permission.READ_CALENDAR)) return "I need Calendar permission. You can allow it in the MAX app."
        val zone = ZoneId.systemDefault()
        val d0 = when (day.lowercase()) {
            "", "today" -> LocalDate.now()
            "tomorrow" -> LocalDate.now().plusDays(1)
            else -> LocalDate.parse(day)
        }
        val start = d0.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = d0.plusDays(days.toLong().coerceAtLeast(1)).atStartOfDay(zone).toInstant().toEpochMilli()
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, start)
        ContentUris.appendId(b, end)
        val out = ArrayList<String>()
        ctx.contentResolver.query(
            b.build(),
            arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
            null, null, "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { c ->
            while (c.moveToNext() && out.size < 10) {
                val t = Instant.ofEpochMilli(c.getLong(1)).atZone(zone).toLocalTime()
                out.add(if (c.getInt(2) == 1) c.getString(0) + ", all day" else c.getString(0) + " at " + t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())))
            }
        }
        return if (out.isEmpty()) "You have nothing scheduled." else "You have: " + out.joinToString("; ") + "."
    }
}
