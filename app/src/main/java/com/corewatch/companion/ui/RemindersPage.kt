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

    SectionCard {
        SwitchRow("Morning summary", "How long and how well you slept, about half an hour after you get up.", s.morning) {
            vm.setReminders(s.copy(morning = it))
        }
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
private fun SwitchRow(title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, fontSize = 17.sp)
            Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}
