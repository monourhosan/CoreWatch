package com.corewatch.companion.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Stores readings on the phone (a JSON file in app storage) so nothing is lost before it reaches Health Connect. */
class ReadingRepository(context: Context) {
    private val file = File(context.filesDir, "readings.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val _readings = MutableStateFlow(load())
    val readings: StateFlow<List<Reading>> = _readings.asStateFlow()

    private fun load(): List<Reading> =
        runCatching { json.decodeFromString<List<Reading>>(file.readText()) }.getOrDefault(emptyList())

    fun add(reading: Reading) = addAll(listOf(reading))

    fun addAll(items: List<Reading>) {
        if (items.isEmpty()) return
        update { current ->
            // The watch resends the same history on every sync: merge by id.
            // A reading whose value changed is replaced (and becomes unsynced so the update reaches Health Connect).
            val byId = LinkedHashMap<String, Reading>(current.size + items.size)
            current.forEach { byId[it.id] = it }
            for (r in items) {
                val old = byId[r.id]
                if (old == null || old.value != r.value || old.value2 != r.value2 || old.endTime != r.endTime || old.segments != r.segments || old.workout != r.workout) byId[r.id] = r
            }
            byId.values.sortedBy { it.time }.takeLast(MAX_READINGS)
        }
    }

    fun markSynced(ids: Set<String>) {
        if (ids.isEmpty()) return
        update { list -> list.map { if (it.id in ids) it.copy(synced = true) else it } }
    }

    /** Queues matching readings to be written to Health Connect again. */
    fun markUnsynced(predicate: (Reading) -> Boolean) = update { list -> list.map { if (predicate(it)) it.copy(synced = false) else it } }

    fun clear() = update { emptyList() }

    fun removeIf(predicate: (Reading) -> Boolean) = update { list -> list.filterNot(predicate) }

    fun latest(type: ReadingType): Reading? = _readings.value.lastOrNull { it.type == type }

    fun today(type: ReadingType): List<Reading> {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return _readings.value.filter { it.type == type && it.time >= start }
    }

    private fun update(transform: (List<Reading>) -> List<Reading>) {
        synchronized(lock) {
            val next = transform(_readings.value)
            _readings.value = next
            runCatching { file.writeText(json.encodeToString(next)) }
        }
    }

    companion object {
        const val MAX_READINGS = 20_000
    }
}
