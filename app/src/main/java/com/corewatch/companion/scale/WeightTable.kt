package com.corewatch.companion.scale

import com.corewatch.companion.data.LogKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The weights as a table that Excel and Google Sheets open. */
object WeightTable {
    private const val HEAD = "date,time,weight_kg,bmi,body_fat_percent,body_fat_from,fat_kg,without_fat_kg,muscle_kg,water_kg,resistance_ohm,note"

    fun csv(rows: List<Pair<Weighing, BodyReport>>, zone: ZoneId): String = buildString {
        append(HEAD).append("\r\n")
        rows.forEach { (w, r) ->
            val t = Instant.ofEpochMilli(w.time).atZone(zone)
            append(
                listOf(
                    t.format(DateTimeFormatter.ISO_LOCAL_DATE), t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)), n(w.kg, 2), n(r.bmi), n(r.fat?.percent), r.fat?.source?.name?.lowercase().orEmpty(),
                    n(r.fatKg), n(r.leanKg), n(r.muscleKg), n(r.waterKg), n(w.ohm), if (w.entry.kind == LogKind.WEIGHT) quoted(w.entry.text) else "",
                ).joinToString(","),
            ).append("\r\n")
        }
    }

    /** Always with a point, whatever the phone's language is. */
    private fun n(v: Double?, digits: Int = 1) = v?.let { "%.${digits}f".format(Locale.US, it) }.orEmpty()

    /** In quotes; a note that begins like a formula gets an apostrophe, so no program runs it. */
    private fun quoted(s: String) = if (s.isBlank()) "" else "\"" + (if (s.first() in "=+-@") "'" else "") + s.replace("\"", "\"\"").replace('\n', ' ') + "\""
}
