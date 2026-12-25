package com.corewatch.companion.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.toDay
import com.corewatch.companion.insights.DayFacts
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Metric
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Trend
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** One line of the report: the average of the period, the period before, and the change. */
class ReportLine(val metric: Metric, val now: String, val before: String?, val change: Int?)

/** The last 7 or 30 days in numbers, on the screen and as a PDF to keep or to give to a doctor. */
class Report(val from: LocalDate, val to: LocalDate, val lines: List<ReportLine>, val notes: List<Pair<String, String>>, val days: List<DayFacts>) {
    companion object {
        private val METRICS = listOf(
            Metric.WALKING, Metric.WALK_HR, Metric.STEPS, Metric.DISTANCE, Metric.BURN, Metric.ACTIVE, Metric.EFFORT, Metric.SLEEP, Metric.SLEEP_SCORE, Metric.REGULAR, Metric.READINESS, Metric.RESTING, Metric.NIGHT, Metric.HEART,
            Metric.STRESS, Metric.OXYGEN, Metric.PRESSURE, Metric.WEIGHT, Metric.WATER, Metric.EATEN, Metric.MOOD,
        )

        /** [length] full days up to yesterday. Today isn't over yet and would pull every average down. */
        fun of(x: Insights, logs: Logs, length: Int): Report {
            val to = x.date.minusDays(1)
            val from = to.minusDays(length - 1L)
            val days = x.days.filter { it.date in from..to }
            val lines = METRICS.mapNotNull { m ->
                val t = Trend.of(m.series(x, logs), to, length)
                t.average?.let { a -> ReportLine(m, m.withUnit(a), t.before?.let(m::withUnit), t.change?.roundToInt()) }
            }
            val worn = days.count { it.hrAvg != null }
            fun entries(k: LogKind) = logs.of(k).filter { it.time.toDay(x.zone) in from..to }
            val notes = buildList {
                add("Days with data" to "$worn of $length")
                days.mapNotNull { it.worn }.takeIf { it.isNotEmpty() }?.let { add("Watch worn a day, average" to "%.0f h".format(it.average() * 0.24)) }
                days.count { it.ill }.takeIf { it > 0 }?.let { add("Days in rest mode" to "$it") }
                days.count { (it.signs ?: 0) > 0 }.takeIf { it > 0 }?.let { add("Mornings with body signs" to "$it") }
                add("Step goal reached" to "${days.count { it.steps >= x.goals.steps }} days")
                add("Sleep goal reached" to "${days.count { (it.sleepMin ?: 0) >= x.goals.sleepMin }} nights")
                add("Active minutes" to "${days.sumOf { it.activeMin }}")
                add("Workouts" to "${days.sumOf { it.workouts }}, ${Scores.hm(days.sumOf { it.workoutMin })}")
                val sys = days.mapNotNull { it.sys }
                val dia = days.mapNotNull { it.dia }
                if (sys.isNotEmpty() && dia.isNotEmpty()) add("Blood pressure, average (wrist estimate)" to "${sys.average().roundToInt()}/${dia.average().roundToInt()} mmHg")
                entries(LogKind.GLUCOSE).takeIf { it.isNotEmpty() }?.let { g -> add("Blood sugar, ${g.size} readings" to "%.1f to %.1f mmol/L".format(g.minOf { it.value }, g.maxOf { it.value })) }
                entries(LogKind.MEDICINE).groupBy { it.text }.forEach { (n, l) -> add("$n taken" to "${l.size} times") }
            }
            return Report(from, to, lines, notes, days)
        }
    }

    private val day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    val title get() = "${from.format(day)} to ${to.format(day)}"

    /** Writes the report into the app's cache and returns the file. A4, in points. */
    fun writePdf(context: Context): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Core Health report $from to $to.pdf")
        val doc = PdfDocument()
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 20, 22); textSize = 10f }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val grey = Paint(text).apply { color = Color.rgb(105, 105, 112) }
        val rule = Paint().apply { color = Color.rgb(215, 215, 220); strokeWidth = 0.6f }
        var number = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun canvas(): Canvas = page!!.canvas
        fun next() { page?.let(doc::finishPage); number++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create()); y = 56f }
        fun room(h: Float) { if (page == null || y + h > 800f) next() }
        fun heading(s: String) { room(60f); y += 14; bold.textSize = 13f; canvas().drawText(s, 40f, y, bold); y += 18; bold.textSize = 10f }
        fun row(cells: List<String>, at: List<Float>, p: Paint = text) {
            room(18f)
            cells.forEachIndexed { i, c -> canvas().drawText(c, at[i], y, p) }
            canvas().drawLine(40f, y + 5, 555f, y + 5, rule)
            y += 17
        }
        next()
        bold.textSize = 22f; canvas().drawText("Health report", 40f, y, bold); y += 20
        grey.textSize = 12f; canvas().drawText(title, 40f, y, grey); grey.textSize = 10f; y += 12
        heading("Averages")
        row(listOf("", "This period", "Before", "Change"), listOf(40f, 260f, 370f, 480f), grey)
        lines.forEach { l -> row(listOf(l.metric.label, l.now, l.before ?: "--", l.change?.let { "%+d%%".format(it) } ?: "--"), listOf(40f, 260f, 370f, 480f)) }
        heading("In numbers")
        notes.forEach { (a, b) -> row(listOf(a, b), listOf(40f, 320f)) }
        heading("Day by day")
        val at = listOf(40f, 130f, 185f, 240f, 300f, 350f, 410f, 470f, 520f)
        row(listOf("Day", "Steps", "Active", "Sleep", "Score", "Resting HR", "Avg HR", "SpO₂", "BP"), at, grey)
        days.forEach { d ->
            row(
                listOf(
                    d.date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), "%,d".format(d.steps), "${d.activeMin} min", d.sleepMin?.let { "%d:%02d".format(it / 60, it % 60) } ?: "--",
                    d.sleepScore?.toString() ?: "--", d.restingHr?.toString() ?: "--", d.hrAvg?.toString() ?: "--", d.spo2?.let { "$it%" } ?: "--", if (d.sys != null && d.dia != null) "${d.sys}/${d.dia}" else "--",
                ),
                at,
            )
        }
        room(40f); y += 14
        canvas().drawText("Measured by a wrist watch and worked out by the Core Health app. Estimates, not a medical examination.", 40f, y, grey)
        page?.let(doc::finishPage)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun shareIntent(context: Context, file: File): Intent = shareFile(context, file, "application/pdf", "Share report")
}

/** Lets the user choose an app for a file in the cache's "reports" folder. */
fun shareFile(context: Context, file: File, type: String, title: String): Intent {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    return Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = android.content.ClipData.newRawUri(null, uri) },
        title,
    )
}
