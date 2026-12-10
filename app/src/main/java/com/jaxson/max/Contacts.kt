package com.jaxson.max

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/** Reads the whole contact book and resolves spoken names to numbers, asking when it is unsure. */
object Contacts {

    data class Entry(val id: Long, val name: String, val number: String, val type: Int)

    sealed class Resolve {
        data class Found(val name: String, val number: String) : Resolve()
        data class Ambiguous(val options: List<String>) : Resolve()
        object None : Resolve()
    }

    private var cache: List<Entry> = emptyList()
    private var cacheAt = 0L

    @Synchronized
    fun all(ctx: Context): List<Entry> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val now = System.currentTimeMillis()
        if (cache.isNotEmpty() && now - cacheAt < 30000) return cache
        val out = ArrayList<Entry>()
        val cur = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE
            ),
            null, null, null
        )
        cur?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                val num = it.getString(2) ?: continue
                out.add(Entry(it.getLong(0), name.trim(), num.trim(), it.getInt(3)))
            }
        }
        cache = out
        cacheAt = now
        return out
    }

    /** Distinct contact names for the Gemini prompt (names only, never numbers). */
    fun names(ctx: Context, limit: Int): List<String> =
        all(ctx).map { it.name.replace("\n", " ") }.distinct().sortedBy { it.lowercase() }.take(limit)

    private fun norm(s: String): String =
        s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun lev(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + (if (a[i - 1] == b[j - 1]) 0 else 1))
                prev = tmp
            }
        }
        return dp[b.length]
    }

    private fun fuzzy(a: String, b: String): Boolean {
        if (a.length < 4 || b.length < 4) return false
        return lev(a, b) <= (if (a.length >= 7) 2 else 1)
    }

    private fun score(q: String, n: String): Int {
        if (q.isEmpty()) return 0
        if (n == q) return 100
        val qt = q.split(" ")
        val nt = n.split(" ")
        if (qt.all { t -> nt.contains(t) }) return 80
        if (n.startsWith(q)) return 70
        if (qt.all { t -> nt.any { it.startsWith(t) } }) return 60
        if (n.contains(q)) return 40
        if (qt.all { t -> nt.any { fuzzy(t, it) } }) return 30
        return 0
    }

    private fun digits(s: String) = s.filter { it.isDigit() }

    private fun pickNumber(list: List<Entry>, suffix: String?): Entry {
        if (suffix != null) {
            val m = list.firstOrNull { digits(it.number).endsWith(suffix) }
            if (m != null) return m
        }
        return list.firstOrNull { it.type == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE } ?: list[0]
    }

    /**
     * Name or number in, one contact out. If several contacts fit equally well,
     * returns Ambiguous so Max can ask which one. Options may look like "Mom ends 42".
     */
    fun resolve(ctx: Context, whoRaw: String): Resolve {
        var who = whoRaw.trim()
        if (who.isEmpty()) return Resolve.None
        if (Regex("^[+0-9 ()\\-]{5,}$").matches(who)) return Resolve.Found(who, who)

        var suffix: String? = null
        val m = Regex("\\s+ends\\s+(\\d{2,4})$", RegexOption.IGNORE_CASE).find(who)
        if (m != null) {
            suffix = m.groupValues[1]
            who = who.substring(0, m.range.first).trim()
        }

        val entries = all(ctx)
        if (entries.isEmpty()) return Resolve.None
        val q = norm(who)

        val byId = LinkedHashMap<Long, MutableList<Entry>>()
        for (e in entries) byId.getOrPut(e.id) { ArrayList() }.add(e)

        val scored = HashMap<Long, Int>()
        for ((id, list) in byId) {
            val s = score(q, norm(list[0].name))
            if (s > 0) scored[id] = s
        }
        if (scored.isEmpty()) return Resolve.None

        val top = scored.values.max()
        var ids = scored.filter { it.value == top }.keys.toList()
        if (suffix != null) {
            val sfx = suffix
            val narrowed = ids.filter { id -> byId[id]!!.any { digits(it.number).endsWith(sfx) } }
            if (narrowed.isNotEmpty()) ids = narrowed
        }

        if (ids.size == 1) {
            val list = byId[ids[0]]!!
            val pick = pickNumber(list, suffix)
            return Resolve.Found(list[0].name, pick.number)
        }

        val names = ids.map { byId[it]!![0].name }
        val dupNames = names.size != names.distinct().size
        val options = ids.take(4).map { id ->
            val e = byId[id]!![0]
            if (dupNames) e.name + " ends " + digits(e.number).takeLast(2) else e.name
        }
        return Resolve.Ambiguous(options)
    }

    /** Digits only, with country code, for wa.me links. */
    fun waDigits(raw: String, countryCode: String): String {
        var d = raw.filter { it.isDigit() }
        if (raw.trim().startsWith("+")) return d
        if (d.startsWith("00")) return d.substring(2)
        if (d.startsWith("0")) d = d.substring(1)
        return if (d.length <= 10) countryCode + d else d
    }
}
