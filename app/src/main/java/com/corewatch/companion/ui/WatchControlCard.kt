package com.corewatch.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.corewatch.companion.data.Sports

/** Sports offered in the picker (codes are the watch's own; names come from [Sports]). */
private val PICKER = listOf(11, 12, 8, 9, 13, 14, 15, 22)

/**
 * Starts, pauses, resumes and stops a workout on the watch and lets you ring it.
 * [state] is the watch's own answer (0 idle, 1 running, 2 paused), null while unknown.
 */
@Composable
fun WatchControlCard(
    connected: Boolean,
    state: Int?,
    sport: Int,
    onPick: (Int) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRefresh: () -> Unit,
    onFind: () -> Unit,
) {
    // Ask the watch for its workout state whenever the link comes up (it may be running one already).
    LaunchedEffect(connected) { if (connected) { kotlinx.coroutines.delay(2_500); onRefresh() } }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DirectionsRun, null, tint = ActivityOrange)
            Spacer(Modifier.width(8.dp))
            Text("Control watch", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                when {
                    !connected -> "Not connected"
                    state == 1 -> "${Sports.name(sport)} running"
                    state == 2 -> "${Sports.name(sport)} paused"
                    state == 0 -> "No workout"
                    else -> ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val idle = state == null || state == 0
        if (idle) {
            Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (PICKER + sport).distinct().forEach { code ->
                    FilterChip(selected = code == sport, onClick = { onPick(code) }, label = { Text(Sports.name(code)) })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state) {
                1 -> {
                    androidx.compose.material3.FilledTonalButton(onClick = onPause, enabled = connected) { Text("Pause") }
                    Button(
                        onClick = onStop, enabled = connected,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Stop") }
                }
                2 -> {
                    androidx.compose.material3.FilledTonalButton(onClick = onResume, enabled = connected) { Text("Resume") }
                    Button(
                        onClick = onStop, enabled = connected,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Stop") }
                }
                else -> Button(onClick = onStart, enabled = connected) { Text("Start workout") }
            }
            OutlinedButton(onClick = onRefresh, enabled = connected, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Refresh", maxLines = 1) }
            OutlinedButton(onClick = onFind, enabled = connected, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Find", maxLines = 1) }
        }
        Text(
            "The watch measures heart rate itself during a workout; the result appears under Workouts after the next sync. " +
                "This watch has no command to take a spot heart-rate, SpO2 or blood-pressure reading from the phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
