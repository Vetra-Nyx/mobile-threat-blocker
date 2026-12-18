package com.example.safetyfirst.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.safetyfirst.threat.Action
import com.example.safetyfirst.threat.Verdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.ZoneId

data class ThreatEvent(
    val id: Long,
    val ts: Long,
    val domain: String,
    val action: Action,
    val category: String,
    val source: String,
    val score: Double?,
)

data class Stats(val blocked: Int, val warned: Int, val allowed: Int) {
    val total get() = blocked + warned + allowed
}

/**
 * On-device storage. Only threats (blocked or warned) are stored one by one;
 * safe lookups are just counted per day, so no browsing history is kept.
 * Everything older than [RETENTION_DAYS] is deleted.
 */
class EventStore private constructor(context: Context) :
    SQLiteOpenHelper(context, "safetyfirst.db", null, 1) {

    private val _changes = MutableStateFlow(0L)
    /** Bumps whenever data changes, so screens know to re-query. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                domain TEXT NOT NULL,
                action TEXT NOT NULL,
                category TEXT NOT NULL,
                source TEXT NOT NULL,
                score REAL)"""
        )
        db.execSQL("CREATE INDEX events_ts ON events(ts)")
        db.execSQL(
            """CREATE TABLE daily (
                day TEXT PRIMARY KEY,
                allowed INTEGER NOT NULL DEFAULT 0,
                warned INTEGER NOT NULL DEFAULT 0,
                blocked INTEGER NOT NULL DEFAULT 0)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // Safe lookups happen constantly; batch their counter updates instead of one write each.
    private var pendingAllowed = 0
    private var lastFlush = 0L

    fun record(verdict: Verdict) {
        if (verdict.action == Action.ALLOW) {
            synchronized(this) {
                pendingAllowed++
                val now = System.currentTimeMillis()
                if (now - lastFlush < 10_000) return
                lastFlush = now
            }
            flushAllowed()
            return
        }
        val db = writableDatabase
        db.insert("events", null, ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("domain", verdict.matched)
            put("action", verdict.action.name)
            put("category", verdict.category)
            put("source", verdict.source)
            verdict.score?.let { put("score", it) }
        })
        bump(db, if (verdict.action == Action.BLOCK) "blocked" else "warned", 1)
        _changes.value++
    }

    fun flushAllowed() {
        val n = synchronized(this) { pendingAllowed.also { pendingAllowed = 0 } }
        if (n > 0) {
            bump(writableDatabase, "allowed", n)
            _changes.value++
        }
    }

    private fun bump(db: SQLiteDatabase, column: String, n: Int) {
        val day = LocalDate.now().toString()
        db.execSQL("INSERT OR IGNORE INTO daily(day) VALUES (?)", arrayOf(day))
        db.execSQL("UPDATE daily SET $column = $column + ? WHERE day = ?", arrayOf<Any>(n, day))
    }

    fun recent(limit: Int = 200): List<ThreatEvent> =
        readableDatabase.rawQuery(
            "SELECT id, ts, domain, action, category, source, score FROM events ORDER BY ts DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    ThreatEvent(
                        id = c.getLong(0),
                        ts = c.getLong(1),
                        domain = c.getString(2),
                        action = Action.valueOf(c.getString(3)),
                        category = c.getString(4),
                        source = c.getString(5),
                        score = if (c.isNull(6)) null else c.getDouble(6),
                    )
                )
            }
        }

    /** Totals for the last [days] days, including today. */
    fun stats(days: Int): Stats {
        val from = LocalDate.now().minusDays((days - 1).toLong()).toString()
        return readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(blocked),0), COALESCE(SUM(warned),0), COALESCE(SUM(allowed),0) FROM daily WHERE day >= ?",
            arrayOf(from),
        ).use { c ->
            c.moveToFirst()
            Stats(c.getInt(0), c.getInt(1), c.getInt(2))
        }
    }

    fun topThreats(days: Int, limit: Int = 5): List<Pair<String, Int>> {
        val from = LocalDate.now().minusDays((days - 1).toLong())
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return readableDatabase.rawQuery(
            "SELECT domain, COUNT(*) n FROM events WHERE ts >= ? GROUP BY domain ORDER BY n DESC LIMIT ?",
            arrayOf(from.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getInt(1)) } }
    }

    fun prune() {
        val cutoff = System.currentTimeMillis() - RETENTION_DAYS * 86_400_000L
        val db = writableDatabase
        db.delete("events", "ts < ?", arrayOf(cutoff.toString()))
        db.delete("daily", "day < ?", arrayOf(LocalDate.now().minusDays(RETENTION_DAYS.toLong()).toString()))
    }

    fun clear() {
        synchronized(this) { pendingAllowed = 0 }
        writableDatabase.apply {
            delete("events", null, null)
            delete("daily", null, null)
        }
        _changes.value++
    }

    companion object {
        const val RETENTION_DAYS = 30

        @Volatile private var instance: EventStore? = null

        fun get(context: Context): EventStore =
            instance ?: synchronized(this) {
                instance ?: EventStore(context.applicationContext).also { instance = it }
            }
    }
}
