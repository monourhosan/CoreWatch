package com.corewatch.companion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.island.IslandKind
import com.corewatch.companion.island.IslandMessage
import com.corewatch.companion.island.IslandService
import com.corewatch.companion.reminders.ReminderRules
import com.corewatch.companion.sleep.SleepAnalysis
import java.time.ZoneId

/** My Watch > Reminders: notifications that arrive without opening the app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersPage(vm: AppViewModel) {
    val s by vm.reminders.collectAsStateWithLifecycle()
    val goal by vm.sleepGoalMin.collectAsStateWithLifecycle()
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val usualWake = remember(data) { ReminderRules.usualWake(data.of(ReadingType.SLEEP), ZoneId.systemDefault()) }
    var picking by remember { mutableStateOf(false) }

    NotificationsOffCard()
    IslandCard(vm)
    AlarmCard(vm)

    SectionCard {
        SwitchRow("Morning summary", "How long and how well you slept, about half an hour after you get up.", s.morning) {
            vm.setReminders(s.copy(morning = it))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SignsSwitches(vm)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Watch battery low", "When the watch drops to ${ReminderRules.BATTERY_LOW}%, so it doesn't run empty at night.", s.battery) {
            vm.setReminders(s.copy(battery = it))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Bedtime", "Tells you when to wind down, so you reach your sleep goal.", s.bedtime) {
            vm.setReminders(s.copy(bedtime = it))
        }
    }

    if (s.bedtime) SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("I get up at", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SleepAnalysis.clockOfMinutes(s.wakeMinute), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { picking = true }) { Text("Change") }
        }
        if (usualWake != null && usualWake != s.wakeMinute) {
            TextButton(onClick = { vm.setReminders(s.copy(wakeMinute = usualWake)) }) {
                Text("Use my usual time, ${SleepAnalysis.clockOfMinutes(usualWake)}")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            "Reminder at ${SleepAnalysis.clockOfMinutes(ReminderRules.remindAt(s.wakeMinute, goal))}. Be asleep by " +
                "${SleepAnalysis.clockOfMinutes(ReminderRules.sleepBy(s.wakeMinute, goal))} for ${SleepAnalysis.hm(goal)} of sleep.",
        )
        Text(
            "Change your sleep goal under Health > Sleep. The reminder comes within about 10 minutes of that time, or later when the phone has been lying still for long.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    NudgeCards(vm)

    if (picking) {
        val time = rememberTimePickerState(s.wakeMinute / 60, s.wakeMinute % 60, is24Hour = false)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("I get up at") },
            text = { TimePicker(time) },
            confirmButton = {
                TextButton(onClick = { vm.setReminders(s.copy(wakeMinute = time.hour * 60 + time.minute)); picking = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

/** When body signs may show up in the morning notice. Also on the page of the signs themselves. */
@Composable
internal fun SignsSwitches(vm: AppViewModel) {
    val s by vm.reminders.collectAsStateWithLifecycle()
    SwitchRow("Major body signs", "In place of the morning summary, when your heart beat clearly faster than usual for several nights. At most once a day, never at night.", s.signs) { vm.setReminders(s.copy(signs = it)) }
    if (s.signs) SwitchRow("Minor signs too", "They come more often and mostly have a simple reason.", s.minorSigns) { vm.setReminders(s.copy(minorSigns = it)) }
}

/** A wake-up alarm that buzzes the watch, so nobody else wakes up. */
@Composable
private fun AlarmCard(vm: AppViewModel) {
    val n by vm.nudges.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    SectionCard {
        SwitchRow("Alarm on the watch", "Wakes you by buzzing on your wrist for up to 3 minutes. If the watch isn't connected then, the phone rings.", n.alarm) { vm.setNudges(n.copy(alarm = it)) }
        if (n.alarm) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(SleepAnalysis.clockOfMinutes(n.alarmMinute), Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { picking = true }) { Text("Change") }
            }
            DayPicker(n.alarmDays) { vm.setNudges(n.copy(alarmDays = it)) }
        }
    }
    if (picking) TimeDialog("Wake me at", n.alarmMinute, { picking = false }) { vm.setNudges(n.copy(alarmMinute = it)); picking = false }
}

/** Seven round buttons for the days of the week. [days]: bit 0 = Monday. */
@Composable
private fun DayPicker(days: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        java.time.DayOfWeek.entries.forEach { d ->
            val bit = 1 shl (d.value - 1)
            val on = days and bit != 0
            androidx.compose.material3.Surface(
                onClick = { onChange(days xor bit) }, shape = androidx.compose.foundation.shape.CircleShape,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            ) { androidx.compose.foundation.layout.Box(Modifier.padding(4.dp).width(32.dp).padding(vertical = 6.dp), contentAlignment = Alignment.Center) { Text(d.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault())) } }
        }
    }
    if (days == 0) Text("Pick at least one day.", color = MaterialTheme.colorScheme.error)
}

/** The black island around the camera hole, like the Dynamic Island of an iPhone. */
@Composable
private fun IslandCard(vm: AppViewModel) {
    val island = vm.hub.island
    val s by island.settings.collectAsStateWithLifecycle()
    val service by IslandService.running.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The island is meant for when the app is closed. While this page is open it shows here too, to try it.
    LifecycleResumeEffect(Unit) {
        island.preview(true)
        onPauseOrDispose { island.preview(false) }
    }
    fun ask() {
        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { vm.hub.say("Open your phone's accessibility settings and switch on Core Health island") }
    }
    fun tryIt(small: Boolean) = island.show(
        IslandMessage(0, IslandKind.WATER, "Time for a glass of water", "Only a test. Tap to open, swipe up to close.", listOf("Nice" to {})) {}, test = true, small = small,
    )
    SectionCard {
        SwitchRow("Island around the camera", "Opens for a reminder, a running workout or a watch face on its way. The rest of the time nothing is shown.", s.on) { island.set(s.copy(on = it)) }
        if (s.on && service == null) {
            Text("One step is left: switch on \"Core Health island\" in the phone's accessibility settings. On many phones it is under \"Downloaded apps\".", color = MaterialTheme.colorScheme.error)
            Text(
                "Android only lets an accessibility service draw around the camera and on the lock screen. This one only draws the island, and opens your notifications when you swipe down on it. It can't read your screen or what you type.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = ::ask) { Text("Open settings") }
        }
        if (s.on && service != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow("On the lock screen too", "As a small island; tap it to read more. Anyone who picks up your phone can do that.", s.lock) { island.set(s.copy(lock = it)) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow("Tap the camera", "Shows your latest heart rate. Tap once more for steps and watch battery.", s.tap) { island.set(s.copy(tap = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { tryIt(small = false) }) { Text("Try the big one") }
                OutlinedButton(onClick = { tryIt(small = true) }) { Text("Try the small one") }
            }
        }
    }
}

/** Reminders through the day. */
@Composable
private fun NudgeCards(vm: AppViewModel) {
    val n by vm.nudges.collectAsStateWithLifecycle()
    var weighAt by remember { mutableStateOf(false) }
    if (weighAt) TimeDialog("Step on the scale at", n.weighMinute, { weighAt = false }) { vm.setNudges(n.copy(weighMinute = it)); weighAt = false }
    SectionCard {
        SwitchRow("Time to move", "Shortly before the end of an hour with fewer than 250 steps, from 9 in the morning to 9 at night, while you wear the watch.", n.move) { vm.setNudges(n.copy(move = it)) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Drink water", "During the day, until you reach your water goal.", n.water) { vm.setNudges(n.copy(water = it)) }
        if (n.water) Choices(listOf(60, 90, 120, 180), n.waterEveryMin, { if (it % 60 == 0) "Every ${it / 60} h" else "Every $it min" }) { vm.setNudges(n.copy(waterEveryMin = it)) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("High heart rate", "When it goes above your limit while you sit still. The watch measures every 10 minutes, so this is no emergency alarm.", n.heart) { vm.setNudges(n.copy(heart = it)) }
        if (n.heart) Choices(listOf(100, 110, 120, 130, 140), n.heartHigh, { "$it bpm" }) { vm.setNudges(n.copy(heartHigh = it)) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Step on the scale", "Once or twice a week shows where your weight is going. Quiet on days when you did it already.", n.weigh) { vm.setNudges(n.copy(weigh = it)) }
        if (n.weigh) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("At ${SleepAnalysis.clockOfMinutes(n.weighMinute)}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { weighAt = true }) { Text("Change") }
            }
            DayPicker(n.weighDays) { vm.setNudges(n.copy(weighDays = it)) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Weekly report", "Monday morning at 9.", n.week) { vm.setNudges(n.copy(week = it)) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Goals and badges", "When you reach your step goal or earn a badge.", n.cheer) { vm.setNudges(n.copy(cheer = it)) }
    }
    SectionCard {
        SwitchRow("Buzz on the watch too", "For time to move, water and medicines. The watch can only buzz the way it does for Find My Watch.", n.buzz) { vm.setNudges(n.copy(buzz = it)) }
    }
}

/** Shown only when Android blocks the app's notifications, because then no reminder can appear. */
@Composable
private fun NotificationsOffCard() {
    val context = LocalContext.current
    fun allowed() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    var on by remember { mutableStateOf(allowed()) }
    LifecycleResumeEffect(Unit) { on = allowed(); onPauseOrDispose { } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        on = granted
        if (!granted) context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
    if (on) return
    SectionCard {
        Text("Notifications are off", fontWeight = FontWeight.SemiBold)
        Text("Reminders can only appear when this app may show notifications.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = {
            val missing = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (missing) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text("Turn on") }
    }
}

@Composable
internal fun SwitchRow(title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, fontSize = 17.sp)
            Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}
