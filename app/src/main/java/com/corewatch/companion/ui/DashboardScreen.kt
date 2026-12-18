package com.corewatch.companion.ui

import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.health.HealthConnectManager

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onConnect: () -> Unit,
    onRequestHealthAccess: () -> Unit,
) {
    val state by vm.ble.state.collectAsStateWithLifecycle()
    val name by vm.ble.connectedName.collectAsStateWithLifecycle()
    val info by vm.ble.deviceInfo.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()
    val liveHr by vm.liveHeartRate.collectAsStateWithLifecycle()
    val readings by vm.repo.readings.collectAsStateWithLifecycle()
    val health by vm.healthState.collectAsStateWithLifecycle()
    val summary by vm.todaySummary.collectAsStateWithLifecycle()
    val sportState by vm.sportState.collectAsStateWithLifecycle()
    val sport by vm.activeSport.collectAsStateWithLifecycle()

    val todayStart = vm.todayStart()
    val today = readings.filter { it.time >= todayStart }
    fun latest(t: ReadingType): Reading? = readings.lastOrNull { it.type == t }
    fun todaySum(t: ReadingType): Double? = today.filter { it.type == t }.takeIf { it.isNotEmpty() }?.sumOf { it.value }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your health", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)

        // ---- Watch status ----
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name ?: "CORE C1", style = MaterialTheme.typography.titleMedium)
                        if (state == ConnState.CONNECTED) {
                            Spacer(Modifier.width(6.dp))
                            PulsingDot(Teal, size = 7.dp)
                        }
                    }
                    Text(
                        buildString {
                            append(state.label)
                            battery?.let { append(" · Battery $it%") }
                            info["Firmware"]?.let { append(" · FW $it") }
                        },
                        color = if (state == ConnState.CONNECTED) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                when (state) {
                    ConnState.SCANNING, ConnState.CONNECTING -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    ConnState.CONNECTED -> OutlinedButton(onClick = vm::refreshFromWatch) { Text("Refresh") }
                    else -> Button(onClick = onConnect) { Text("Connect") }
                }
            }
        }

        // ---- Sleep: the centerpiece of the app ----
        SleepCard(
            allReadings = readings,
            restingHr = latest(ReadingType.RESTING_HEART_RATE),
        )

        // ---- Heart rate ----
        val hrToday = today.filter { it.type == ReadingType.HEART_RATE }
        SectionCard(flashKey = liveHr ?: latest(ReadingType.HEART_RATE)?.time) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Favorite, null, tint = HeartRed)
                Spacer(Modifier.width(8.dp))
                Text("Heart rate", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (liveHr != null && state == ConnState.CONNECTED) {
                    PulsingDot(HeartRed, size = 7.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("LIVE", color = HeartRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                val bpm = liveHr ?: latest(ReadingType.HEART_RATE)?.value?.toInt()
                val animated by animateIntAsState(bpm ?: 0, label = "bpm")
                Text(bpm?.let { animated.toString() } ?: "--", fontSize = 48.sp, fontWeight = FontWeight.Bold)
                Text(" bpm", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                Spacer(Modifier.weight(1f))
                if (hrToday.isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("min ${hrToday.minOf { it.value }.toInt()}  max ${hrToday.maxOf { it.value }.toInt()}", style = MaterialTheme.typography.bodySmall)
                        Text("avg ${hrToday.map { it.value }.average().toInt()}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (hrToday.size >= 2) LineChart(hrToday.map { it.time to it.value }, HeartRed, Modifier.fillMaxWidth().height(90.dp))
            else Text("Today's chart appears once a few readings arrive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        WatchControlCard(
            connected = state == ConnState.CONNECTED,
            state = sportState,
            sport = sport,
            onPick = { vm.activeSport.value = it },
            onStart = { vm.startWorkout(sport) },
            onPause = vm::pauseWorkout,
            onResume = vm::resumeWorkout,
            onStop = vm::stopWorkout,
            onRefresh = vm::refreshWorkoutState,
            onFind = vm::findWatch,
        )
        WorkoutsCard(readings.filter { it.type == ReadingType.EXERCISE })

        // ---- Metric tiles ----
        val bp = latest(ReadingType.BLOOD_PRESSURE)
        val sleep = readings.lastOrNull { it.type == ReadingType.SLEEP && !it.isNap }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val steps = summary?.steps ?: todaySum(ReadingType.STEPS)?.toInt()
            MetricTile(Icons.Filled.DirectionsWalk, StepGreen, "Steps today", steps?.let { "%,d".format(it) }, Modifier.weight(1f), flashKey = steps)
            val spo2 = summary?.spo2 ?: latest(ReadingType.SPO2)?.value?.toInt()
            MetricTile(Icons.Filled.WaterDrop, OxygenBlue, "Blood oxygen", spo2?.let { "$it%" }, Modifier.weight(1f), flashKey = spo2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val bpText = summary?.systolic?.let { s -> "$s/${summary?.diastolic ?: "--"}" }
                ?: bp?.let { "${it.value.toInt()}/${it.value2?.toInt() ?: "--"}" }
            MetricTile(Icons.Filled.Bloodtype, HeartRed, "Blood pressure", bpText, Modifier.weight(1f), flashKey = bpText)
            MetricTile(
                Icons.Filled.Bedtime, SleepPurple, "Last sleep",
                sleep?.let { "%.1f h".format(it.value) }, Modifier.weight(1f), flashKey = sleep?.id,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val kcal = summary?.calories?.toDouble() ?: todaySum(ReadingType.CALORIES)
            MetricTile(Icons.Filled.LocalFireDepartment, CalorieOrange, "Calories today", kcal?.let { "${it.toInt()} kcal" }, Modifier.weight(1f), flashKey = kcal)
            val meters = summary?.distanceM?.toDouble() ?: todaySum(ReadingType.DISTANCE)
            MetricTile(Icons.Filled.Straighten, Teal, "Distance today", meters?.let { "%.2f km".format(it / 1000) }, Modifier.weight(1f), flashKey = meters)
        }
        summary?.let { s ->
            Text(
                "From the watch " + DateUtils.getRelativeTimeSpanString(s.time) +
                    (if (s.maxHeartRate != null) " · HR today ${s.minHeartRate ?: "--"}–${s.maxHeartRate} bpm" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- Health Connect ----
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.MonitorHeart, null, tint = Teal)
                Spacer(Modifier.width(8.dp))
                Text("Health Connect", style = MaterialTheme.typography.titleMedium)
            }
            val pending = readings.count { !it.synced }
            when (health.availability) {
                HealthConnectManager.Availability.NOT_SUPPORTED -> Text("Health Connect isn't available on this phone.")
                HealthConnectManager.Availability.NEEDS_INSTALL_OR_UPDATE -> {
                    Text("Install or update Health Connect from the Play Store to send data to Google's health apps.")
                    Button(onClick = onRequestHealthAccess) { Text("Get Health Connect") }
                }
                HealthConnectManager.Availability.AVAILABLE -> {
                    Text(
                        when {
                            health.grantedCount == 0 -> "Allow access so your watch data can be written to Health Connect."
                            !health.allGranted -> "Access granted for ${health.grantedCount} of ${health.totalCount} data types."
                            else -> "Connected. Google's health apps read your data from here."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "$pending readings waiting · last sync " +
                            if (health.lastSync == 0L) "never" else DateUtils.getRelativeTimeSpanString(health.lastSync).toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!health.allGranted) {
                            Button(onClick = onRequestHealthAccess) { Text(if (health.grantedCount == 0) "Allow access" else "Review access") }
                        }
                        if (health.grantedCount > 0) {
                            Button(onClick = { vm.syncHealth() }, enabled = !health.syncing) {
                                Text(if (health.syncing) "Syncing…" else "Sync now")
                            }
                        }
                    }
                    if (health.grantedCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sync automatically", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = health.autoSync, onCheckedChange = vm::setAutoSync)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * 0 normally, jumps to 1 and decays back to 0 whenever [key] changes (not on first composition) — the "a fresh
 * reading just came in" pulse used across the dashboard to make new watch data feel live as it arrives.
 */
@Composable
internal fun rememberFlashFraction(key: Any?): Float {
    val flash = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    var last by remember { mutableStateOf(key) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (first) {
            first = false; last = key
        } else if (key != last) {
            last = key
            flash.snapTo(1f)
            flash.animateTo(0f, tween(900))
        }
    }
    return flash.value
}

/** A small dot that pulses forever — "this is live/connected right now", not a one-off event. */
@Composable
fun PulsingDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    val infinite = rememberInfiniteTransition(label = "pulse")
    val scale by infinite.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulseScale")
    val alpha by infinite.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulseAlpha")
    Box(modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }.background(color, CircleShape))
}

@Composable
fun SectionCard(
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    /** When this changes, the card flashes briefly — a visual cue that new data just arrived from the watch. */
    flashKey: Any? = null,
    content: @Composable () -> Unit,
) {
    val f = rememberFlashFraction(flashKey)
    val bg = if (f <= 0f) container else lerp(container, Teal.copy(alpha = 0.45f), f)
    Card(colors = CardDefaults.cardColors(containerColor = bg), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun MetricTile(icon: ImageVector, tint: Color, label: String, value: String?, modifier: Modifier, flashKey: Any? = null) {
    val f = rememberFlashFraction(flashKey)
    val bg = if (f <= 0f) MaterialTheme.colorScheme.surfaceContainerHigh else lerp(MaterialTheme.colorScheme.surfaceContainerHigh, tint.copy(alpha = 0.35f), f)
    Card(colors = CardDefaults.cardColors(containerColor = bg), modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Text(value ?: "--", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun LineChart(points: List<Pair<Long, Double>>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val minT = points.first().first.toFloat()
        val maxT = points.last().first.toFloat().coerceAtLeast(minT + 1)
        val minV = points.minOf { it.second }.toFloat() - 5
        val maxV = points.maxOf { it.second }.toFloat() + 5
        fun pt(p: Pair<Long, Double>) = Offset(
            (p.first - minT) / (maxT - minT) * size.width,
            size.height - (p.second.toFloat() - minV) / (maxV - minV) * size.height,
        )
        val path = Path()
        points.forEachIndexed { i, p -> val o = pt(p); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
