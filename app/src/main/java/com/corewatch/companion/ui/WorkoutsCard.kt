package com.corewatch.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.corewatch.companion.data.Reading
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val whenFmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")

/** Workouts the watch recorded, newest first. [workouts] are EXERCISE readings. */
@Composable
fun WorkoutsCard(workouts: List<Reading>) {
    val sorted = workouts.filter { it.workout != null }.sortedByDescending { it.time }
    var showAll by remember { mutableStateOf(false) }
    val shown = if (showAll) sorted else sorted.take(3)

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DirectionsWalk, null, tint = StepGreen)
            Spacer(Modifier.width(8.dp))
            Text("Workouts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        if (sorted.isEmpty()) {
            Text(
                "No workouts yet. Start one on the watch; it appears here after the next sync.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            return@SectionCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            shown.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider()
                val w = r.workout!!
                val start = Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()).format(whenFmt)
                val min = r.value.toLong()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(w.name, fontWeight = FontWeight.Medium)
                        Text(start, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min")
                        Text(
                            buildString {
                                if (w.meters > 0) append(if (w.meters >= 1000) "%.2f km".format(w.meters / 1000.0) else "${w.meters} m")
                                if (w.avgHr > 0) append(if (isEmpty()) "" else " · ").append("avg ${w.avgHr} bpm")
                                if (w.kcal > 0) append(if (isEmpty()) "" else " · ").append("${w.kcal} kcal")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (sorted.size > 3) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show fewer" else "Show all ${sorted.size}") }
        }
    }
}
