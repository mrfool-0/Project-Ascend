package com.ascend.app.healthconnect

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import java.time.format.DateTimeFormatter

@Composable
fun HealthRoute(
    health: HealthState, preferences: AppPreferences, back: () -> Unit, refresh: () -> Unit,
    noteRequest: (Set<HealthMetric>) -> Unit, saveGoal: (Int) -> Unit,
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(
        remember { PermissionController.createRequestPermissionResultContract() }
    ) { refresh() } // Read the full current grant set, including partial approvals and revocations.
    fun open(vararg intents: Intent) {
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return
            } catch (_: android.content.ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) { continue }
        }
        error = "Couldn't open Health Connect. Look for Health Connect in Android settings or update the provider."
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        HealthScreen(
            health, preferences.healthRequested, preferences.stepGoal, back, refresh,
            request = { selected ->
                try {
                    launcher.launch(selected.mapTo(mutableSetOf()) { it.readPermission })
                    noteRequest(selected)
                } catch (_: RuntimeException) {
                    error = "Couldn't open the permission request. Manage access in Health Connect, then refresh."
                }
            },
            manage = {
                open(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS), Intent(Settings.ACTION_PRIVACY_SETTINGS))
            },
            install = {
                val id = "com.google.android.apps.healthdata"
                open(Intent(Intent.ACTION_VIEW, "market://details?id=$id".toUri()).setPackage("com.android.vending"),
                    Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$id".toUri()))
            },
            privacy = { open(Intent(context, HealthPrivacyActivity::class.java)) },
            saveGoal = saveGoal,
        )
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Health Connect") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Close") } })
    }
}

private val syncFormat = DateTimeFormatter.ofPattern("d MMM · HH:mm")

@Composable
fun HealthShortcut(health: HealthState, goal: Int, open: () -> Unit) {
    val steps = health.today(HealthMetric.STEPS)
    val summary = when (health.status) {
        HealthStatus.CHECKING -> "Checking access…"
        HealthStatus.UNSUPPORTED -> "Unavailable on this device"
        HealthStatus.INSTALL -> "Install or update to connect"
        HealthStatus.NOT_GRANTED -> "Connect steps and activity"
        HealthStatus.ERROR -> "Sync failed · Retry"
        HealthStatus.CONNECTED -> when {
            steps != null -> "${number(steps)} / ${number(goal.toDouble())} steps"
            HealthMetric.STEPS in health.failed -> "Steps unavailable"
            HealthMetric.STEPS in health.granted -> "No steps recorded today"
            else -> "View shared metrics"
        }
    }
    AscendCard(Modifier.fillMaxWidth(), onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiniDial(steps?.div(goal)?.toFloat())
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Health Connect", style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = EnergyCyan)
        }
    }
}

@Composable
internal fun HealthScreen(
    health: HealthState, requested: Set<HealthMetric>, goal: Int,
    back: () -> Unit, refresh: () -> Unit, request: (Set<HealthMetric>) -> Unit,
    manage: () -> Unit, install: () -> Unit, privacy: () -> Unit, saveGoal: (Int) -> Unit,
) {
    val dashboardScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var choose by rememberSaveable { mutableStateOf(false) }
    var editGoal by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<HealthMetric?>(null) }
    val connected = health.status == HealthStatus.CONNECTED
    val detail = selected?.takeIf { it in health.records }
    val denied = requested - health.granted
    val canRequest = connected || health.status == HealthStatus.NOT_GRANTED
    val sync = health.lastSync?.format(syncFormat)
    val status = when {
        health.refreshing -> "Refreshing…"
        sync != null -> "Last sync · $sync"
        health.status == HealthStatus.CHECKING -> "Checking access…"
        else -> "No sync yet"
    }
    BackHandler(enabled = detail != null) { selected = null }
    Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
        ScreenHeader(
            detail?.title ?: "Health Connect", status, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            leading = {
                FilledTonalIconButton(onClick = { if (detail == null) back() else selected = null }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                }
            },
            trailing = {
                IconButton(onClick = refresh, enabled = !health.refreshing) {
                    Icon(Icons.Outlined.Refresh, "Refresh health data", tint = EnergyCyan)
                }
            }
        )
        if (health.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = EnergyCyan, trackColor = Hairline)
        if (detail != null && health.lastSync != null) {
            HealthDetails(detail, health.records.getValue(detail), health.lastSync.toLocalDate(), goal) { editGoal = true }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(), state = dashboardScroll, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (health.status) {
                    HealthStatus.CHECKING -> item { Text("Checking Health Connect on this device…", color = TextSecondary) }
                    HealthStatus.UNSUPPORTED -> item {
                        Notice("Health Connect unavailable", "Health Connect needs Android 9 or later and a supported personal profile. Your ASCEND logs still work offline.", "Check again", refresh)
                    }
                    HealthStatus.INSTALL -> item {
                        Notice("Health Connect needs an update", "Install or update Google’s Health Connect app, then return here to choose what to share.", "Open Google Play", install)
                    }
                    HealthStatus.ERROR -> item {
                        Notice("Couldn’t refresh", "No readings are shown. Check your permissions and the provider, then try again.", "Try again", refresh)
                    }
                    HealthStatus.NOT_GRANTED -> item {
                        SummitPanel(Modifier.fillMaxWidth().reveal(), muted = true) {
                            Text("DAILY QUEST", style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
                            Spacer(Modifier.height(16.dp))
                            Text(if (denied.isEmpty()) "Track your steps" else "Access not granted",
                                style = MaterialTheme.typography.headlineLarge, modifier = Modifier.fillMaxWidth(.8f))
                            Spacer(Modifier.height(12.dp))
                            Text(if (denied.isEmpty()) "Choose a daily goal and see how your last 30 days compare."
                                else "You declined access or Android removed it. No health readings are visible.", color = TextSecondary)
                            Spacer(Modifier.height(22.dp))
                            SystemButton(if (denied.isEmpty()) "Choose metrics" else "Review access", { choose = true }, Modifier.fillMaxWidth())
                            TextButton(onClick = { editGoal = true }) { Text("Step goal · ${number(goal.toDouble())}") }
                        }
                    }
                    HealthStatus.CONNECTED -> {
                        if (denied.isNotEmpty()) item {
                            Text("Access not granted · " + denied.joinToString { it.title }, color = EnergyAmber, style = MaterialTheme.typography.bodySmall)
                        }
                        if (HealthMetric.STEPS in health.records) {
                            item {
                                StepQuest(health.today(HealthMetric.STEPS), goal, { editGoal = true }) { selected = HealthMetric.STEPS }
                            }
                        }
                        if (health.records.values.all { it.isEmpty() }) {
                            item { Notice("No data yet", "Health Connect returned no readings for these 30 days. Check your data sources, sync your tracker and refresh.", "Refresh", refresh) }
                        }
                        val others = health.records.keys.filter { it != HealthMetric.STEPS }
                        if (others.isNotEmpty()) {
                            item {
                                SectionHeader("Today", "Health Connect")
                                Spacer(Modifier.height(12.dp))
                                MetricGrid(others, health) { selected = it }
                            }
                        }
                        if (health.failed.isNotEmpty()) item {
                            Text("Unavailable · " + health.failed.joinToString { it.title }, color = EnergyAmber)
                        }
                        if (health.granted.size < HealthMetric.entries.size) item {
                            SystemButton("Choose more metrics", { choose = true }, Modifier.fillMaxWidth(), secondary = true)
                        }
                    }
                }
                if (canRequest || health.status == HealthStatus.ERROR) item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Sources & access", style = MaterialTheme.typography.titleLarge)
                        Text(if (supportsPhoneSteps()) "This Android version supports phone steps with step access and a compatible sensor. You can also connect a watch or fitness app."
                            else "A fitness app or watch must share steps with Health Connect on this device.",
                            style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text("Read-only · Up to 30 days. Refreshes on return and every five minutes while open. Readings stay on this device.",
                            style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("To change or revoke access, choose ASCEND under Your health apps or App permissions.",
                            style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        SystemButton("Manage permissions", manage, Modifier.fillMaxWidth(), secondary = true)
                    }
                }
                item { TextButton(onClick = privacy) { Text("Health data privacy") } }
            }
        }
    }
    if (choose && canRequest) AccessDialog(health.granted, { choose = false }) { choose = false; request(it) }
    if (editGoal) GoalDialog(goal, { editGoal = false }) { editGoal = false; saveGoal(it) }
}

@Composable
private fun Notice(title: String, description: String, label: String, onClick: () -> Unit) {
    AscendCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(description, color = TextSecondary)
        Spacer(Modifier.height(12.dp))
        SystemButton(label, onClick, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AccessDialog(granted: Set<HealthMetric>, dismiss: () -> Unit, request: (Set<HealthMetric>) -> Unit) {
    val options = HealthMetric.entries - granted
    var picks by remember(granted) { mutableStateOf(setOf(HealthMetric.STEPS) - granted) }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Choose metrics") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Only selected readings will be requested. View daily totals and trends locally. No uploads or changes to the originals.")
                Spacer(Modifier.height(10.dp))
                options.forEach { metric ->
                    val checked = metric in picks
                    Row(
                        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { picks = if (it) picks + metric else picks - metric }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Spacer(Modifier.width(14.dp))
                        Text(metric.title)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { request(picks) }, enabled = picks.isNotEmpty()) { Text("Continue") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}

@Composable
private fun GoalDialog(goal: Int, dismiss: () -> Unit, save: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf(goal.toString()) }
    val value = input.toIntOrNull()?.takeIf { it in StepGoal.RANGE }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Daily step goal") },
        text = {
            OutlinedTextField(
                input, { if (it.length <= 6 && it.all(Char::isDigit)) input = it },
                singleLine = true, label = { Text("Steps") }, isError = value == null,
                supportingText = { Text("100 to 100,000 steps") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        },
        confirmButton = { TextButton(onClick = { value?.let(save) }, enabled = value != null) { Text("Save goal") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}
