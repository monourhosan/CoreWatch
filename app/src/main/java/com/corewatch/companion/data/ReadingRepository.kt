package com.corewatch.companion.data

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** An unchanging view of the stored readings, oldest first, already split by type so screens don't have to search. */
@Immutable
class Readings(val all: List<Reading>, /** False only until the first read from storage has finished. */ val loaded: Boolean = true) {
    private val byType = all.groupBy { it.type }

    fun of(type: ReadingType): List<Reading> = byType[type].orEmpty()

    fun latest(type: ReadingType): Reading? = of(type).lastOrNull()

    /** The readings of [type] that start at [time] or later. */
    fun since(type: ReadingType, time: Long): List<Reading> = of(type).takeLastWhile { it.time >= time }
}

/** The rules for what a fresh batch from the watch changes. No Android code, so it can be tested on its own. */
object ReadingMerge {
    /**
     * The watch resends the same history on every sync. Returns only the readings of [items] that are new or say
     * something different from [current]; they are not synced yet, so the change also reaches Health Connect.
     */
    fun changes(current: Map<String, Reading>, items: List<Reading>): List<Reading> {
        val out = LinkedHashMap<String, Reading>()
        for (r in items) {
            val old = out[r.id] ?: current[r.id]
            if (old == null || !(sameContent(old, r) || sameDayTotal(old, r))) out[r.id] = r
        }
        return out.values.toList()
    }

    /** Today's calories and distance come with "until now" as end time. An unchanged total is not worth writing again. */
    private fun sameDayTotal(old: Reading, new: Reading) =
        (new.type == ReadingType.CALORIES || new.type == ReadingType.DISTANCE) && old.time == new.time && old.value == new.value
    fun sameContent(a: Reading, b: Reading): Boolean =
        a.value == b.value && a.value2 == b.value2 && a.time == b.time && a.endTime == b.endTime &&
            a.segments == b.segments && a.workout == b.workout
}

/**
 * Up to version 1.6 the app took the steps a minute in the watch's workout details for heart rate. These wrong samples lie on
 * full minutes after the start of a workout. The watch's own samples lie on every tenth minute of the clock and stay.
 */
object WalkRepair {
    fun wrong(data: Readings): List<Reading> {
        val works = data.of(ReadingType.EXERCISE)
        return data.of(ReadingType.HEART_RATE).filter { r ->
            r.id.startsWith("hr-") && r.time % 600_000 != 0L && works.any { w -> r.time in w.time..(w.endTime ?: w.time) && (r.time - w.time) % 60_000 <= 3000 }
        }
    }
}

/**
 * Stores the watch's readings on the phone, so nothing is lost before it reaches Health Connect.
 *
 * All work happens on one background worker, in order. Nothing is ever dropped to save space: screens get the rare
 * types in full and the dense ones for the last [WINDOW_DAYS] days, and everything older stays in the database.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingRepository(private val context: Context, scope: CoroutineScope) {
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val db by lazy { ReadingDb(context) }

    // Used on [worker] only.
    private val byId = HashMap<String, Reading>()
    private val unsaved = LinkedHashMap<String, Reading>()

    private val _data = MutableStateFlow(Readings(emptyList(), loaded = false))
    val data: StateFlow<Readings> = _data.asStateFlow()

    private val loading = scope.launch(worker) {
        val t0 = System.currentTimeMillis()
        runCatching { importOldFile() }.onFailure { Log.e(TAG, "Couldn't move the old readings file into the database", it) }
        runCatching { db.load(t0 - WINDOW_DAYS * 86_400_000L) }
            .onSuccess { list -> list.forEach { byId[it.id] = it } }
            .onFailure { Log.e(TAG, "Couldn't read the stored readings", it) }
        publish()
        Log.i(TAG, "Loaded ${byId.size} readings in ${System.currentTimeMillis() - t0} ms")
    }

    private suspend fun <T> onWorker(block: () -> T): T {
        loading.join()
        return withContext(worker) { block() }
    }

    /** Adds what is new or changed. Returns how many readings that were. */
    suspend fun addAll(items: List<Reading>): Int = onWorker {
        val changed = ReadingMerge.changes(byId, items)
        store(changed)
        changed.size
    }

    /**
     * Marks readings as written to Health Connect. [written] holds them as they were sent: one that has changed since
     * then stays in the queue, so the newer value is sent too.
     */
    suspend fun markSynced(written: Collection<Reading>) = onWorker {
        store(
            written.mapNotNull { w ->
                byId[w.id]?.takeIf { !it.synced && ReadingMerge.sameContent(it, w) }?.copy(synced = true)
            },
        )
    }

    /** Queues matching readings to be written to Health Connect again. */
    suspend fun markUnsynced(predicate: (Reading) -> Boolean) = onWorker {
        store(byId.values.filter { it.synced && predicate(it) }.map { it.copy(synced = false) })
    }

    /** Deletes readings that turned out to be wrong. [pick] gets all readings in memory. Returns how many were deleted. */
    suspend fun remove(pick: (Readings) -> List<Reading>): Int = onWorker {
        val ids = pick(_data.value).map { it.id }.toSet()
        if (ids.isNotEmpty()) {
            db.delete(ids)
            ids.forEach { byId.remove(it); unsaved.remove(it) }
            publish()
        }
        ids.size
    }

    /** Every reading ever stored, straight from the database (for the CSV export). */
    suspend fun everything(): List<Reading> = onWorker { db.all() }

    /** True when all readings are safely on disk (a write can fail, for example when the phone is full). */
    suspend fun allSaved(): Boolean = onWorker {
        if (unsaved.isNotEmpty()) save(emptyList())
        unsaved.isEmpty()
    }

    // ---- on the worker ----

    private fun store(changed: List<Reading>) {
        if (changed.isEmpty()) return
        changed.forEach { byId[it.id] = it }
        save(changed)
        publish()
    }

    private fun save(changed: List<Reading>) {
        changed.forEach { unsaved[it.id] = it }
        runCatching { db.upsert(unsaved.values) }
            .onSuccess { unsaved.clear() }
            .onFailure { Log.e(TAG, "Couldn't save ${unsaved.size} readings; trying again with the next batch", it) }
    }

    private fun publish() {
        _data.value = Readings(byId.values.sortedBy { it.time })
    }

    /** Earlier versions kept everything in one JSON file. Moves it into the database once and keeps the file as a backup. */
    private fun importOldFile() {
        val old = File(context.filesDir, "readings.json")
        if (!old.exists()) return
        val list = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<List<Reading>>(old.readText()) }.getOrElse {
            Log.e(TAG, "The old readings file can't be read; keeping it aside", it)
            old.renameTo(File(context.filesDir, "readings.unreadable-${System.currentTimeMillis()}.json"))
            return
        }
        // Early test builds stored step counts that were wrong (running totals, and a doubled midnight sample).
        val good = list.filterNot { it.type == ReadingType.STEPS && (it.id.startsWith("st-") || it.id.startsWith("sd-")) }
        db.upsert(good, keepExisting = true)
        check(db.count() >= good.distinctBy { it.id }.size) { "not every reading arrived in the database" }
        old.renameTo(File(context.filesDir, "readings.before-db.json"))
        Log.i(TAG, "Moved ${good.size} readings into the database")
    }

    companion object {
        private const val TAG = "CoreWatch"

        /** Heart rate, oxygen, blood pressure and steps are kept in memory this far back. */
        const val WINDOW_DAYS = 120
    }
}
