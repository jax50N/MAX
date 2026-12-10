package com.jaxson.max

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

object Contacts {

    /** Returns a phone number for a name or number string, or null. */
    fun findNumber(ctx: Context, who: String): String? {
        val q = who.trim()
        if (q.isEmpty()) return null
        if (Regex("^[+0-9 ()\\-]{5,}$").matches(q)) return q
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null

        val cur = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%" + q + "%"),
            null
        ) ?: return null

        var best: String? = null
        var bestScore = -1
        val ql = q.lowercase()
        cur.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                val n = name.lowercase()
                val score = when {
                    n == ql -> 3
                    n.startsWith(ql) -> 2
                    else -> 1
                }
                if (score > bestScore) {
                    bestScore = score
                    best = num
                }
            }
        }
        return best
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
