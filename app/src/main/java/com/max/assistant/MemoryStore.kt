package com.max.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlin.math.sqrt

data class Mem(val kind: String, val text: String, val ts: Long)

/** SQLite store with a hashed bag-of-words vector per row and cosine search. Fully on-device. */
class MemoryStore(ctx: Context) : SQLiteOpenHelper(ctx, "max_memory.db", null, 1) {
    private val dim = 128

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE mem(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT, text TEXT, vec TEXT, ts INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun embed(s: String): FloatArray {
        val v = FloatArray(dim)
        val words = Regex("[a-z0-9]+").findAll(s.lowercase()).map { it.value }.filter { it.length > 1 }.toList()
        for (w in words) v[Math.floorMod(w.hashCode(), dim)] += 1f
        for (i in 0 until words.size - 1) v[Math.floorMod((words[i] + " " + words[i + 1]).hashCode(), dim)] += 0.5f
        var sum = 0.0
        for (x in v) sum += (x * x).toDouble()
        val n = sqrt(sum).toFloat()
        if (n > 0f) for (i in v.indices) v[i] = v[i] / n
        return v
    }

    @Synchronized
    fun add(kind: String, text: String) {
        if (text.isBlank()) return
        val cv = ContentValues().apply {
            put("kind", kind)
            put("text", text.take(2000))
            put("vec", embed(text).joinToString(","))
            put("ts", System.currentTimeMillis())
        }
        val db = writableDatabase
        db.insert("mem", null, cv)
        db.execSQL("DELETE FROM mem WHERE id NOT IN (SELECT id FROM mem ORDER BY id DESC LIMIT 2000)")
    }

    @Synchronized
    fun search(q: String, k: Int): List<String> {
        val qv = embed(q)
        val scored = ArrayList<Pair<Float, String>>()
        readableDatabase.rawQuery("SELECT text, vec FROM mem ORDER BY id DESC LIMIT 1000", null).use { c ->
            while (c.moveToNext()) {
                val vec = c.getString(1).split(',').map { it.toFloat() }
                var dot = 0f
                for (i in 0 until dim) dot += qv[i] * vec[i]
                if (dot > 0.2f) scored.add(Pair(dot, c.getString(0)))
            }
        }
        return scored.sortedByDescending { it.first }.take(k).map { it.second }
    }

    @Synchronized
    fun recent(n: Int): List<Mem> {
        val out = ArrayList<Mem>()
        readableDatabase.rawQuery("SELECT kind, text, ts FROM mem ORDER BY id DESC LIMIT $n", null).use { c ->
            while (c.moveToNext()) out.add(Mem(c.getString(0), c.getString(1), c.getLong(2)))
        }
        return out
    }

    @Synchronized
    fun clear() {
        writableDatabase.execSQL("DELETE FROM mem")
    }
}
