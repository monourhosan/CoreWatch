package com.corewatch.companion.reminders

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.CoreWatchApp
import com.corewatch.companion.ui.CoreWatchTheme
import com.corewatch.companion.ui.KeepAwake
import kotlinx.coroutines.delay
import java.util.Date

/** The ringing alarm, also over the lock screen. It shows the time and two buttons, and nothing private. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        val nudges = (application as CoreWatchApp).hub.nudges
        setContent {
            val text by nudges.ringingText.collectAsStateWithLifecycle()
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
            // Stopped here, in the notification or by itself after three minutes.
            LaunchedEffect(text) { if (text == null) finish() }
            KeepAwake()
            CoreWatchTheme(dark = true) {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val white = MaterialTheme.colorScheme.onSurface
                    Text("Good morning", color = white, fontSize = 24.sp)
                    Text(android.text.format.DateFormat.getTimeFormat(this@AlarmActivity).format(Date(now)), color = white, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                    Text(text.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(56.dp))
                    Button(onClick = { nudges.stopRinging() }, Modifier.fillMaxWidth().height(72.dp)) { Text("Stop", fontSize = 22.sp) }
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = { nudges.snooze() }, Modifier.fillMaxWidth().height(72.dp)) { Text("Snooze 9 min", fontSize = 20.sp) }
                }
            }
        }
    }
}