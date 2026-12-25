package com.corewatch.companion.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.compose.runtime.Immutable
import com.corewatch.companion.insights.DayFacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** What the user writes down themselves, or finishes in the app. Names are stored in the database: don't rename them. */
enum class LogKind {
    /** value = ml */
    WATER,
    /** value = kg, value2 = body fat % when it was typed in, text = note, extra = what the scale sent (see scale.Weighing) */
    WEIGHT,
    /** text = name, value = kcal, extra = "protein;carbs;fat" in grams, value2 = meal (0 breakfast … 3 snack) */
    FOOD,
    /** value = 1 (bad) … 5 (great), text = note. One per day. */
    MOOD,
    /** text = habit, value = 1 yes / 0 no. One per habit and day. */
    HABIT,
    /** value = mmol/L, text = when (fasting, after a meal …) */
    GLUCOSE,
    /** text = medicine, extra = its id, value2 = planned minute of the day */
    MEDICINE,
    /** One per day of bleeding, value = flow 1 … 3 */
    PERIOD,
    /** value = minutes, text = exercise */
    BREATHE,
    /** A guided workout done in the app. value = minutes, text = name, extra = its id, value2 = 1 when the watch recorded it too */
    GUIDED,
    /** One set. text = exercise, value = kg, value2 = repetitions */
    STRENGTH,
    /** A finished session of a training plan. extra = plan id, value = session number */
    PLAN,
    /** A badge, on the day it was earned. extra = badge id */
    BADGE,
    /** Rest mode for days of illness. value = 1 on the day it begins, 0 on the day it is over. One per day. See RestMode. */
    REST,
    /** Somebody else's weight from the shared scale. Like WEIGHT, but text = that person's id, empty = nobody has said yet whose it is */
    GUEST_WEIGHT,
    /** Tape measure. text = part of the body (see scale.Part), value = cm */
    MEASURE,
    /** A fast that is over. time = its start, value = minutes, value2 = planned hours */
    FAST,
}

data class LogEntry(
    val kind: LogKind,
    val time: Long,
    val value: Double = 0.0,
    val value2: Double? = null,
    val text: String = "",
    val extra: String? = null,
    val id: String = UUID.randomUUID().toString(),
)

/** An unchanging view of everything logged, oldest first. */
@Immutable
class Logs(val all: List<LogEntry>, val loaded: Boolean = true) {
    private val byKind = all.groupBy { it.kind }
    fun of(kind: LogKind): List<LogEntry> = byKind[kind].orEmpty()
    fun latest(kind: LogKind): LogEntry? = of(kind).lastOrNull()
    fun on(kind: LogKind, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LogEntry> {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return of(kind).filter { it.time in from until until }
    }
}

/** A medicine with the times it should be taken (minutes after midnight). */
@kotlinx.serialization.Serializable
data class Medicine(val id: String, val name: String, val dose: String, val times: List<Int>, val on: Boolean = true)

fun Long.toDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

/**
 * The user's own entries, plus one line of results per finished day. A file of its own (`logs.db`), so nothing here can
 * damage the watch's readings.
 */
private class LogDb(context: Context) : SQLiteOpenHelper(context, "logs.db", null, 1) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE log(id TEXT PRIMARY KEY NOT NULL, kind TEXT NOT NULL, time INTEGER NOT NULL, value REAL NOT NULL, value2 REAL, text TEXT NOT NULL, extra TEXT)")
        db.execSQL("CREATE TABLE day(day TEXT PRIMARY KEY NOT NULL, facts TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun load(): List<LogEntry> = readableDatabase.rawQuery("SELECT id,kind,time,value,value2,text,extra FROM log ORDER BY time", null).use { c ->
        val out = ArrayList<LogEntry>(c.count)
        while (c.moveToNext()) {
            val kind = LogKind.entries.firstOrNull { it.name == c.getString(1) } ?: continue
            out += LogEntry(
                kind, c.getLong(2), c.getDouble(3), if (c.isNull(4)) null else c.getDouble(4), c.getString(5), c.getString(6), c.getString(0),
            )
        }
        out
    }

    fun put(items: List<LogEntry>) = batch { db ->
        db.compileStatement("INSERT OR REPLACE INTO log(id,kind,time,value,value2,text,extra) VALUES(?,?,?,?,?,?,?)").use { s ->
            for (e in items) {
                s.clearBindings()
                s.bindString(1, e.id); s.bindString(2, e.kind.name); s.bindLong(3, e.time); s.bindDouble(4, e.value)
                e.value2?.let { s.bindDouble(5, it) }
                s.bindString(6, e.text)
                e.extra?.let { s.bindString(7, it) }
                s.executeInsert()
            }
        }
    }

    fun remove(ids: List<String>) = batch { db -> ids.forEach { db.delete("log", "id = ?", arrayOf(it)) } }

    fun days(): Map<String, String> = readableDatabase.rawQuery("SELECT day,facts FROM day", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }

    fun putDays(days: Map<String, String>) = batch { db ->
        db.compileStatement("INSERT OR REPLACE INTO day(day,facts) VALUES(?,?)").use { s ->
            days.forEach { (d, f) -> s.bindString(1, d); s.bindString(2, f); s.executeInsert() }
        }
    }

    private inline fun batch(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try { block(db); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }
}

/** Keeps the [LogEntry]s. All disk work runs on one background worker, in order. */
@OptIn(ExperimentalCoroutinesApi::class)
class LogRepository(context: Context, private val scope: CoroutineScope) {
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val db by lazy { LogDb(context) }
    private val json = Json { ignoreUnknownKeys = true }

    private val _data = MutableStateFlow(Logs(emptyList(), loaded = false))
    val data: StateFlow<Logs> = _data.asStateFlow()

    // Used on [worker] only.
    private val byId = LinkedHashMap<String, LogEntry>()
    private val savedDays = HashMap<String, DayFacts>()

    private val loading = scope.launch(worker) {
        runCatching { db.load().forEach { byId[it.id] = it } }.onFailure { Log.e(TAG, "Couldn't read the log", it) }
        runCatching {
            db.days().forEach { (d, f) -> runCatching { savedDays[d] = json.decodeFromString<DayFacts>(f) } }
        }.onFailure { Log.e(TAG, "Couldn't read the day results", it) }
        publish()
    }

    private suspend fun <T> onWorker(block: () -> T): T {
        loading.join()
        return withContext(worker) { block() }
    }

    fun add(vararg e: LogEntry) { scope.launch { put(e.toList()) } }

    suspend fun put(items: List<LogEntry>) = onWorker {
        if (items.isEmpty()) return@onWorker
        runCatching { db.put(items) }
            .onSuccess { items.forEach { byId[it.id] = it }; publish() }
            .onFailure { Log.e(TAG, "Couldn't save ${items.size} log entries", it) }
    }

    fun remove(vararg id: String) { scope.launch { delete(id.toList()) } }

    suspend fun delete(ids: List<String>) = onWorker {
        runCatching { db.remove(ids) }
            .onSuccess { ids.forEach { byId.remove(it) }; publish() }
            .onFailure { Log.e(TAG, "Couldn't delete a log entry", it) }
    }

    /** Results of earlier days, also of those whose readings are too old to be in memory. */
    suspend fun days(): Map<String, DayFacts> = onWorker { HashMap(savedDays) }

    suspend fun saveDays(days: List<DayFacts>) = onWorker {
        val changed = days.filter { savedDays[it.day] != it }
        if (changed.isEmpty()) return@onWorker
        runCatching { db.putDays(changed.associate { it.day to json.encodeToString(it) }) }
            .onSuccess { changed.forEach { savedDays[it.day] = it } }
            .onFailure { Log.e(TAG, "Couldn't save the day results", it) }
    }

    private fun publish() { _data.value = Logs(byId.values.sortedBy { it.time }) }

    private companion object { const val TAG = "CoreWatch" }
}
