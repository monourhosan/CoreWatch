package com.corewatch.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.corewatch.companion.sleep.SleepRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

// Pieces shared by the pages of the Today tab.

/** Status colours. They always come with a word, never alone. */
internal val GoodGreen = Color(0xFF30B050)
internal val FairAmber = Color(0xFFE59A12)
internal val PoorRed = Color(0xFFFF3B30)
internal fun scoreTint(points: Int) = if (points >= 75) GoodGreen else if (points >= 50) FairAmber else PoorRed

internal val EnergyBlue = Color(0xFF0A7AFF)

/** Heart-rate zones from light to hard: one hue, stronger with every zone. */
internal val ZoneTints = listOf(Color(0xFFF6B8A6), Color(0xFFEF8A72), Color(0xFFDD5743), Color(0xFFA92B22))

@Composable
internal fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun Dim(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The first line of a card: icon and name in the colour of the data, and on the right when it was measured. */
@Composable
internal fun CardTitle(icon: ImageVector, tint: Color, name: String, note: String? = null) {
    val c = ink(tint)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(19.dp), tint = c)
        Text(name, Modifier.weight(1f).padding(horizontal = 6.dp), color = c, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        note?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    }
}

/** Cuts "8 h 31 min" into its numbers (true) and units (false). Text without any number stays whole and counts as a number. */
internal fun valueParts(text: String): List<Pair<String, Boolean>> {
    val numbers = Regex("[0-9][0-9.,:/%-]*").findAll(text).toList()
    if (numbers.isEmpty()) return listOf(text to true)
    val out = mutableListOf<Pair<String, Boolean>>()
    var at = 0
    numbers.forEach { n ->
        if (n.range.first > at) out += text.substring(at, n.range.first) to false
        out += n.value to true
        at = n.range.last + 1
    }
    if (at < text.length) out += text.substring(at) to false
    return out
}

/** A value with big numbers and small grey units. */
@Composable
internal fun ValueText(text: String, modifier: Modifier = Modifier) {
    val unit = SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        buildAnnotatedString { valueParts(text).forEach { (s, big) -> if (big) append(s) else withStyle(unit) { append(s) } } },
        modifier, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** The round button at the top of a tab that opens "About you". */
@Composable
internal fun PersonButton(onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Person, "About you", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A row of choices of which one is on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Choices(options: List<T>, selected: T?, label: (T) -> String, onPick: (T) -> Unit) {
    val scroll = rememberScrollState()
    // A choice that is already made when the page opens may be far to the right. Only this row may move, not the page.
    val first = remember { selected }
    var place by remember { mutableStateOf<IntRange?>(null) }
    LaunchedEffect(place) { place?.let { if (it.last > scroll.viewportSize) scroll.scrollTo((it.first + it.last - scroll.viewportSize) / 2) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected, onClick = { onPick(o) }, label = { Text(label(o)) },
                modifier = if (o == first && place == null) Modifier.onGloballyPositioned { val x = it.positionInParent().x.toInt(); place = x..x + it.size.width } else Modifier,
            )
        }
    }
}

/** A name, a value and a bar from 0 to 1. */
@Composable
internal fun BarRow(name: String, value: String, share: Float, color: Color, explain: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(name, Modifier.weight(1f))
            Text(value, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (share > 0f) Box(Modifier.fillMaxWidth(share.coerceIn(0.02f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
        explain?.let { Dim(it) }
    }
}

/** Instead of an empty page or a weak number: how far the app is with getting to know the user. */
@Composable
internal fun Learning(have: Int, need: Int, what: String, text: String) {
    BarRow("Learning", "$have of $need $what", have / need.toFloat(), LightSleep, text)
}

/** A ring that can be tapped, with its value inside and its name below. */
@Composable
internal fun Dial(progress: Float, color: Color, value: String, label: String, sub: String?, size: Dp = 88.dp, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val track = MaterialTheme.colorScheme.surfaceVariant
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 9.dp.toPx()
                val stroke = Stroke(w, cap = StrokeCap.Round)
                val at = Offset(w / 2, w / 2)
                val box = Size(this.size.width - w, this.size.height - w)
                drawArc(track, 0f, 360f, false, at, box, style = stroke)
                if (progress > 0f) drawArc(color, -90f, 360f * progress.coerceIn(0.02f, 1f), false, at, box, style = stroke)
            }
            // A word needs more room than a number.
            Text(value, fontSize = if (value.firstOrNull()?.isLetter() == true) 17.sp else 21.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(sub ?: " ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** One thing in a list that can be deleted. */
@Composable
internal fun EntryRow(title: String, sub: String, value: String, onDelete: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Dim(sub)
        }
        Text(value, fontWeight = FontWeight.SemiBold)
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Filled.Close, "Delete $title", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

// ---------------------------------------------------------------- charts

/** Round axis values around [lo] … [hi], three or four of them. */
internal fun ticks(lo: Double, hi: Double): List<Double> {
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    val raw = span / 3
    val unit = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * unit >= raw * 0.999 } * unit
    val from = floor(lo / step + 1e-9) * step
    val n = ceil((hi - from) / step - 1e-9).toInt().coerceAtLeast(1)
    return (0..n).map { from + it * step }
}

private class Axis(val ticks: List<Double>, val left: Float, val right: Float, val top: Float, val bottom: Float) {
    fun y(v: Double) = (bottom - (v - ticks.first()) / (ticks.last() - ticks.first()) * (bottom - top)).toFloat()
}

private fun DrawScope.axis(ticks: List<Double>, label: (Double) -> String, m: TextMeasurer, style: TextStyle, grid: Color): Axis {
    val texts = ticks.map { m.measure(label(it), style) }
    val right = size.width - texts.maxOf { it.size.width } - 6.dp.toPx()
    val a = Axis(ticks, 0f, right, 8.dp.toPx(), size.height - 20.dp.toPx())
    ticks.forEachIndexed { i, t ->
        val y = a.y(t)
        drawLine(grid, Offset(0f, y), Offset(right, y), 1.dp.toPx())
        drawText(texts[i], topLeft = Offset(size.width - texts[i].size.width, y - texts[i].size.height / 2))
    }
    return a
}

/** Labels under the axis; one that would run into its neighbour is left out. */
private fun DrawScope.below(labels: List<Pair<Float, String>>, a: Axis, m: TextMeasurer, style: TextStyle) {
    var free = -1f
    labels.forEach { (x, s) ->
        val t = m.measure(s, style)
        val left = (x - t.size.width / 2).coerceIn(0f, (a.right - t.size.width).coerceAtLeast(0f))
        if (left > free) { drawText(t, topLeft = Offset(left, size.height - t.size.height)); free = left + t.size.width + 8.dp.toPx() }
    }
}

/** Calls [onPick] with the horizontal place (0 … 1) that is touched. Scrolling the page up and down still works. */
private fun Modifier.touch(onPick: (Float) -> Unit) = this
    .pointerInput(Unit) { detectTapGestures { onPick(it.x / size.width) } }
    .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> onPick(c.position.x / size.width) } }

/**
 * A line over time. Touching it shows the value at that place in the line above the chart. Where there was no sample for
 * longer than [gap] the line is broken, instead of inventing values. [band] is a range of values drawn behind the line.
 */
@Composable
internal fun TimeChart(
    points: List<Pair<Long, Double>>, color: Color, from: Long, to: Long, title: String, read: (Pair<Long, Double>) -> String,
    x: List<Pair<Long, String>>, y: (Double) -> String = { "%.0f".format(it) }, lo: Double? = null, hi: Double? = null,
    gap: Long = 45 * 60_000L, height: Dp = 170.dp, dots: Boolean = false, line: Double? = null, shade: List<LongRange> = emptyList(),
    band: ClosedFloatingPointRange<Double>? = null,
) {
    var at by remember(points) { mutableStateOf<Float?>(null) }
    val m = rememberTextMeasurer()
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val shadeColor = MaterialTheme.colorScheme.surfaceVariant
    val span = (to - from).coerceAtLeast(1)
    var plot by remember { mutableStateOf(1f) }
    val picked = at?.let { f -> val t = from + (f / plot * span).toLong(); points.minByOrNull { abs(it.first - t) } }
    Text(picked?.let(read) ?: title, fontSize = 13.sp, color = if (picked != null) ink else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (picked != null) FontWeight.SemiBold else null)
    Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Chart. $title" }.touch { at = it }) {
        val values = points.map { it.second } + listOfNotNull(line, band?.start, band?.endInclusive)
        val a = axis(ticks(lo ?: (values.minOrNull() ?: 0.0), hi ?: (values.maxOrNull() ?: 1.0)), y, m, style, grid)
        plot = a.right / size.width
        fun px(t: Long) = ((t - from).toDouble() / span * a.right).toFloat()
        shade.forEach { r ->
            val l = px(r.first).coerceIn(0f, a.right)
            val e = px(r.last).coerceIn(0f, a.right)
            if (e > l) drawRect(shadeColor.copy(alpha = 0.5f), Offset(l, a.top), Size(e - l, a.bottom - a.top))
        }
        band?.let { drawRect(color.copy(alpha = 0.14f), Offset(0f, a.y(it.endInclusive)), Size(a.right, a.y(it.start) - a.y(it.endInclusive))) }
        line?.let { drawLine(ink.copy(alpha = 0.5f), Offset(0f, a.y(it)), Offset(a.right, a.y(it)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) }
        val path = Path()
        points.forEachIndexed { i, p ->
            val o = Offset(px(p.first), a.y(p.second))
            val broken = i == 0 || p.first - points[i - 1].first > gap
            if (broken) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            // A sample all on its own would be invisible as a line.
            val alone = broken && (i == points.lastIndex || points[i + 1].first - p.first > gap)
            if (dots || alone) drawCircle(color, 3.dp.toPx(), o)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        picked?.let { p ->
            val o = Offset(px(p.first), a.y(p.second))
            drawLine(ink.copy(alpha = 0.4f), Offset(o.x, a.top), Offset(o.x, a.bottom), 1.dp.toPx())
            drawCircle(surface, 7.dp.toPx(), o)
            drawCircle(color, 5.dp.toPx(), o)
        }
        below(x.map { (t, s) -> px(t) to s }, a, m, style)
    }
}

/** Bars next to each other. Touching one shows its value in the line above. [goal] is a dashed line. */
@Composable
internal fun BarChart(
    values: List<Double?>, color: Color, title: String, read: (Int) -> String, labels: (Int) -> String?, y: (Double) -> String = { "%,.0f".format(it) },
    goal: Double? = null, height: Dp = 150.dp,
) {
    var picked by remember(values) { mutableStateOf<Int?>(null) }
    val m = rememberTextMeasurer()
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    var plot by remember { mutableStateOf(1f) }
    Text(picked?.let(read) ?: title, fontSize = 13.sp, color = if (picked != null) ink else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (picked != null) FontWeight.SemiBold else null)
    Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Chart. $title" }.touch { f -> picked = (f / plot * values.size).toInt().coerceIn(0, values.lastIndex) }) {
        val a = axis(ticks(0.0, maxOf(values.maxOf { it ?: 0.0 }, goal ?: 0.0).coerceAtLeast(1e-6)), y, m, style, grid)
        plot = a.right / size.width
        val slot = a.right / values.size
        val w = (slot * 0.7f).coerceAtMost(24.dp.toPx())
        values.forEachIndexed { i, v ->
            if (v == null || v <= 0) return@forEachIndexed
            val top = a.y(v).coerceAtMost(a.bottom - 2.dp.toPx())
            val left = slot * i + (slot - w) / 2
            val r = minOf(4.dp.toPx(), w / 2, a.bottom - top)
            val c = if (picked == null || picked == i) color else color.copy(alpha = 0.4f)
            // Round at the value, square on the axis.
            val bar = Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + w, a.bottom, CornerRadius(r), CornerRadius(r), CornerRadius.Zero, CornerRadius.Zero))
            }
            drawPath(bar, c)
        }
        goal?.let { drawLine(ink.copy(alpha = 0.5f), Offset(0f, a.y(it)), Offset(a.right, a.y(it)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) }
        below(values.indices.mapNotNull { i -> labels(i)?.let { slot * i + slot / 2 to it } }, a, m, style)
    }
}

/**
 * Bars in two parts, [high] on top of [low]. [usual] marks the usual height of each bar with a short line, so that what is
 * still to come can be seen as well. Touching a bar shows its values in the line above.
 */
@Composable
internal fun StackChart(
    low: List<Double>, high: List<Double>, lowColor: Color, highColor: Color, title: String, read: (Int) -> String, labels: (Int) -> String?, usual: List<Double>? = null, height: Dp = 150.dp,
) {
    var picked by remember(low, high) { mutableStateOf<Int?>(null) }
    val m = rememberTextMeasurer()
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    var plot by remember { mutableStateOf(1f) }
    Text(picked?.let(read) ?: title, fontSize = 13.sp, color = if (picked != null) ink else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (picked != null) FontWeight.SemiBold else null)
    Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Chart. $title" }.touch { f -> picked = (f / plot * low.size).toInt().coerceIn(0, low.lastIndex) }) {
        val top = low.indices.maxOf { maxOf(low[it] + high[it], usual?.get(it) ?: 0.0) }
        val a = axis(ticks(0.0, top.coerceAtLeast(1e-6)), { "%,.0f".format(it) }, m, style, grid)
        plot = a.right / size.width
        val slot = a.right / low.size
        val w = (slot * 0.7f).coerceAtMost(24.dp.toPx())
        fun part(left: Float, from: Float, to: Float, c: Color, round: Boolean) {
            val r = if (round) minOf(4.dp.toPx(), w / 2, to - from) else 0f
            drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(left, from, left + w, to, CornerRadius(r), CornerRadius(r), CornerRadius.Zero, CornerRadius.Zero)) }, c)
        }
        low.indices.forEach { i ->
            val left = slot * i + (slot - w) / 2
            val fade = if (picked == null || picked == i) 1f else 0.4f
            val middle = a.y(low[i])
            val end = a.y(low[i] + high[i])
            val both = low[i] > 0 && middle - end >= 2.dp.toPx()
            if (low[i] > 0) part(left, minOf(middle, a.bottom - 1), a.bottom, lowColor.copy(alpha = lowColor.alpha * fade), !both)
            // A thin gap keeps the two parts apart without relying on their colours.
            if (both) part(left, end, middle - 1.dp.toPx(), highColor.copy(alpha = highColor.alpha * fade), true)
            else if (low[i] <= 0 && high[i] > 0) part(left, minOf(end, a.bottom - 1), a.bottom, highColor.copy(alpha = highColor.alpha * fade), true)
            usual?.get(i)?.takeIf { it > 0 }?.let { drawLine(ink.copy(alpha = 0.6f), Offset(slot * i + slot * 0.08f, a.y(it)), Offset(slot * (i + 1) - slot * 0.08f, a.y(it)), 1.5.dp.toPx()) }
        }
        below(low.indices.mapNotNull { i -> labels(i)?.let { slot * i + slot / 2 to it } }, a, m, style)
    }
}

/** Hours for the axis of a chart over one day. */
@Composable
internal fun dayAxis(midnight: Long): List<Pair<Long, String>> {
    val times = rememberTimes()
    return remember(midnight, times) { listOf(0, 6, 12, 18).map { h -> (midnight + h * 3_600_000L) to times.clock(midnight + h * 3_600_000L).replace(":00", "") } }
}

/**
 * Two weeks of sleep under each other, each row from 18:00 to 18:00. How regular somebody sleeps is seen at once: the bars
 * stand in line or they don't. Where the watch was off the row is empty. [usual] are the usual start and end of the night.
 */
@Composable
internal fun NightsPicture(rows: List<SleepRow>, usual: Pair<Int, Int>?) {
    val m = rememberTextMeasurer()
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val times = rememberTimes()
    val hours = remember(rows, times) { listOf(18, 0, 6, 12).map { h -> times.clock(rows.last().day.atTime(h, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()).replace(":00", "") } }
    val row = 17.dp
    Canvas(Modifier.fillMaxWidth().height(row * rows.size + 20.dp).semantics { contentDescription = "Your sleep in the last ${rows.size} days, one row for each day" }) {
        val names = rows.map { m.measure("${it.day.letter()} ${it.day.dayOfMonth}", style) }
        val left = names.maxOf { it.size.width } + 8.dp.toPx()
        val wide = size.width - left
        fun x(minute: Int) = left + wide * minute / 1440f
        val h = row.toPx()
        listOf(0, 360, 720, 1080).forEach { drawLine(track, Offset(x(it), 0f), Offset(x(it), h * rows.size), 1.dp.toPx()) }
        rows.forEachIndexed { i, r ->
            val top = i * h + h * 0.18f
            val tall = h * 0.64f
            drawText(names[i], topLeft = Offset(0f, i * h + (h - names[i].size.height) / 2))
            fun bar(s: IntRange, c: Color) = drawRoundRect(c, Offset(x(s.first), top), Size((x(s.last) - x(s.first)).coerceAtLeast(1f), tall), CornerRadius(2.dp.toPx()))
            r.worn.forEach { bar(it, track) }
            r.asleep.forEach { bar(it, SleepPurple) }
        }
        usual?.toList()?.forEach { t -> if (t in 0..1440) drawLine(ink.copy(alpha = 0.55f), Offset(x(t), 0f), Offset(x(t), h * rows.size), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) }
        hours.forEachIndexed { i, s -> val t = m.measure(s, style); drawText(t, topLeft = Offset((x(i * 360) - if (i == 0) 0f else t.size.width / 2f), size.height - t.size.height)) }
    }
}

// ---------------------------------------------------------------- month

/** A month, Monday first. [cell] draws a day; days in the future can't be tapped. */
@Composable
internal fun Month(month: YearMonth, onMonth: (YearMonth) -> Unit, today: LocalDate, onDay: (LocalDate) -> Unit, cell: @Composable (LocalDate) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }) { Icon(Icons.Filled.ChevronLeft, "Month before") }
        Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.from(today)) { Icon(Icons.Filled.ChevronRight, "Next month") }
    }
    Row { DayOfWeek.entries.forEach { d -> Text(d.getDisplayName(DayStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    val lead = month.atDay(1).dayOfWeek.value - 1
    val weeks = (lead + month.lengthOfMonth() + 6) / 7
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(weeks) { w ->
            Row {
                repeat(7) { d ->
                    val n = w * 7 + d - lead + 1
                    val date = if (n in 1..month.lengthOfMonth()) month.atDay(n) else null
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(CircleShape).then(if (date != null && date <= today) Modifier.clickable { onDay(date) } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) { date?.let { cell(it) } }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- dialogs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(title: String, minute: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val time = rememberTimePickerState(minute / 60, minute % 60, is24Hour = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { TimePicker(time) },
        confirmButton = { TextButton(onClick = { onSave(time.hour * 60 + time.minute) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Reads a number as people type it, also with a comma. */
internal fun String.number(): Double? = trim().replace(',', '.').toDoubleOrNull()

@Composable
internal fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, whole: Boolean = false) = OutlinedTextField(
    value, { s -> onChange(s.filter { it.isDigit() || (!whole && (it == '.' || it == ',')) }.take(6)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal),
)

/** Asks for one number within [range]. */
@Composable
internal fun NumberDialog(title: String, label: String, start: String, range: ClosedFloatingPointRange<Double>, whole: Boolean = false, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf(start) }
    val v = text.number()?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { NumberField(text, { text = it }, label, whole = whole) },
        confirmButton = { TextButton(onClick = { v?.let(onSave) }, enabled = v != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
