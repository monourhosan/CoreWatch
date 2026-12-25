package com.corewatch.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.corewatch.companion.ui.CoreWatchTheme

/** Explains to Health Connect (and the user) what the app does with health data. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CoreWatchTheme(dark = com.corewatch.companion.data.AppPrefs(this).themeMode.let { it == 2 || (it == 0 && androidx.compose.foundation.isSystemInDarkTheme()) }) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("How Core Health uses your health data", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Core Health reads measurements from your CORE C1 watch over Bluetooth (heart rate, steps, " +
                                "blood oxygen, blood pressure, sleep, calories and distance), and your weight from your bathroom scale " +
                                "or typed in by you. It writes them to Health Connect so your other health apps can show them.",
                        )
                        Text(
                            "Core Health only writes data. It does not read your existing Health Connect data, and it does not " +
                                "send anything to the internet. Readings are kept on this phone until they are written to Health Connect.",
                        )
                        Text("You can revoke access at any time in Health Connect settings.")
                        Button(onClick = { finish() }) { Text("Close") }
                    }
                }
            }
        }
    }
}
