package com.ascend.app.healthconnect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ascend.app.ui.components.SystemButton
import com.ascend.app.ui.theme.AscendTheme
import com.ascend.app.ui.theme.EnergyCyan

/** Both the standalone provider and Android's permissions screen open this read-only notice. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AscendTheme {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Text("ASCEND", style = MaterialTheme.typography.labelLarge, color = EnergyCyan)
                    Text("Health data privacy", style = MaterialTheme.typography.headlineLarge)
                    Text("You choose which records to share. ASCEND reads up to 30 calendar days to show goals, daily summaries and trends. It never writes to Health Connect.")
                    Text("Steps, distance, floors, active calories and exercise duration show daily movement. Sleep duration, heart rate, resting heart rate and weight have separate optional summaries.")
                    Text("Readings stay in memory while the dashboard is active. They are discarded when ASCEND leaves the foreground. They are never sent to Google backup, SYSTEM chat, advertisers or other services. Your step goal and the categories you requested are stored on this device.")
                    Text("To stop access, select ASCEND under Your health apps or App permissions in Health Connect. Removing permissions leaves the original data with its source. Manual ASCEND logs and optional Google progress backup are separate.")
                    SystemButton("Close", { finish() }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
