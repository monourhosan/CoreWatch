package com.corewatch.companion.data

import android.content.Context
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The readings on disk (SQLite). Only changed rows are written, each batch in one transaction, so a crash or a
 * killed app can never leave a half-written file. Used from [ReadingRepository]'s single worker only.
 */
internal class ReadingDb(context: Context) :
    SQLiteOpenHelper(context, NAME, null, VERSION, KeepDamagedFile) {

    private val json = Json { ignoreUnknownKeys = true }

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE reading(id TEXT PRIMARY KEY NOT NULL, type TEXT NOT NULL, time INTEGER NOT NULL, value REAL NOT NULL, " +
                "value2 REAL, end_time INTEGER, synced INTEGER NOT NULL, segments TEXT, workout TEXT)",
        )
        db.execSQL("CREATE INDEX reading_time ON reading(time)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Everything that is rare (nights, workouts, day totals) or still waiting to sync, plus the dense types since [denseSince]. */
    fun load(denseSince: Long): List<Reading> {
        val dense = DENSE.joinToString(",") { "'${it.name}'" }
        return read("WHERE type NOT IN ($dense) OR time >= ? OR synced = 0", arrayOf(denseSince.toString()))
    }

    fun all(): List<Reading> = read("", null)

    fun count(): Long = readableDatabase.compileStatement("SELECT COUNT(*) FROM reading").use { it.simpleQueryForLong() }

    fun upsert(items: Collection<Reading>, keepExisting: Boolean = false) {
        if (items.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val onConflict = if (keepExisting) "IGNORE" else "REPLACE"
            db.compileStatement(
                "INSERT OR $onConflict INTO reading(id,type,time,value,value2,end_time,synced,segments,workout) VALUES(?,?,?,?,?,?,?,?,?)",
            ).use { s ->
                for (r in items) {
                    s.clearBindings()
                    s.bindString(1, r.id)
                    s.bindString(2, r.type.name)
                    s.bindLong(3, r.time)
                    s.bindDouble(4, r.value)
                    r.value2?.let { s.bindDouble(5, it) }
                    r.endTime?.let { s.bindLong(6, it) }
                    s.bindLong(7, if (r.synced) 1 else 0)
                    r.segments?.let { s.bindString(8, json.encodeToString(it)) }
                    r.workout?.let { s.bindString(9, json.encodeToString(it)) }
                    s.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun delete(ids: Collection<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.compileStatement("DELETE FROM reading WHERE id = ?").use { s -> ids.forEach { s.bindString(1, it); s.executeUpdateDelete() } }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun read(where: String, args: Array<String>?): List<Reading> =
        readableDatabase.rawQuery("SELECT id,type,time,value,value2,end_time,synced,segments,workout FROM reading $where ORDER BY time", args).use { c ->
            val out = ArrayList<Reading>(c.count)
            while (c.moveToNext()) row(c)?.let { out += it }
            out
        }

    private fun row(c: Cursor): Reading? {
        // A type written by a newer version of the app is left alone in the database.
        val type = ReadingType.entries.firstOrNull { it.name == c.getString(1) } ?: return null
        return Reading(
            id = c.getString(0),
            type = type,
            time = c.getLong(2),
            value = c.getDouble(3),
            value2 = if (c.isNull(4)) null else c.getDouble(4),
            endTime = if (c.isNull(5)) null else c.getLong(5),
            synced = c.getInt(6) != 0,
            segments = if (c.isNull(7)) null else runCatching { json.decodeFromString<List<SleepSegment>>(c.getString(7)) }.getOrNull(),
            workout = if (c.isNull(8)) null else runCatching { json.decodeFromString<Workout>(c.getString(8)) }.getOrNull(),
        )
    }

    /** Android's own handler deletes a damaged database. This one moves it aside, so the data can still be rescued. */
    private object KeepDamagedFile : DatabaseErrorHandler {
        override fun onCorruption(db: SQLiteDatabase) {
            val path = db.path
            Log.e("CoreWatch", "The readings database is damaged; keeping a copy and starting a new one")
            runCatching { db.close() }
            val stamp = System.currentTimeMillis()
            for (suffix in listOf("", "-wal", "-shm")) {
                val f = File(path + suffix)
                if (f.exists()) f.renameTo(File("$path.damaged-$stamp$suffix"))
            }
        }
    }

    companion object {
        const val NAME = "readings.db"
        private const val VERSION = 1

        /** Types with many samples a day. */
        val DENSE = listOf(ReadingType.HEART_RATE, ReadingType.SPO2, ReadingType.BLOOD_PRESSURE, ReadingType.STEPS, ReadingType.CADENCE)
    }
}
