package com.ascend.app.focus

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ascend.app.core.notifications.ReminderScheduler
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun FocusScreen(back: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { FocusControl.prefs(context) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var options by remember { mutableStateOf(FocusControl.state(context)) }
    var connected by remember { mutableStateOf(FocusService.connected) }
    var minutes by rememberSaveable { mutableStateOf("15") }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<FocusApp>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    fun update() {
        options = FocusControl.state(context)
        connected = FocusService.connected
        now = System.currentTimeMillis()
    }
    LaunchedEffect(refresh) {
        update()
        apps = withContext(Dispatchers.IO) { FocusControl.apps(context) }
        while (true) {
            delay(1000)
            update()
        }
    }
    val active = options.until > now
    val duration = minutes.toIntOrNull()?.takeIf { it in 1..525600 }
    val ready = connected && options.consent && apps.orEmpty().any { it.id in options.selected }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            ScreenHeader("Focus", if (connected) "App blocker connected" else "App blocker off", leading = {
                IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            })
        }
        item {
            AscendCard(Modifier.fillMaxWidth(), highlighted = true, accent = EnergyCyan) {
                SectionHeader(if (active) "${(options.until - now + 59999) / 60000} min left" else "Focus timer", if (options.selected.size == 1) "1 app" else "${options.selected.size} apps")
                Spacer(Modifier.height(10.dp))
                Text(if (options.penaltyEnd > now) "Yesterday’s missed goals triggered this timer. You can end it now."
                    else "Opening a selected app sends you to the Home screen while the timer runs. You can stop early.",
                    color = TextSecondary)
                Spacer(Modifier.height(14.dp))
                if (active) SystemButton("End timer", { FocusControl.stop(context); update() }, Modifier.fillMaxWidth())
                else {
                    OutlinedTextField(minutes, { if (it.length <= 6 && it.all(Char::isDigit)) minutes = it },
                        label = { Text("Minutes") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.fillMaxWidth(), isError = duration == null,
                        supportingText = { Text("1 minute to 365 days") })
                }
                if (!connected || !options.consent) {
                    SystemButton("Enable app blocking", { disclosure = true }, Modifier.fillMaxWidth())
                    if (error) Text("Open Android Settings → Accessibility → ASCEND Focus.", color = EnergyAmber)
                } else if (!active) {
                    SystemButton(if (!ready) "Choose apps below" else "Start timer", {
                        prefs.edit { putLong("manual", System.currentTimeMillis() + requireNotNull(duration) * 60_000L) }
                        update()
                    }, Modifier.fillMaxWidth(), enabled = ready && duration != null)
                }
                if (options.consent) TextButton(onClick = { prefs.edit { clear() }; update() }) { Text("Disconnect and clear choices") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().toggleable(options.automatic, enabled = ready || options.automatic, role = Role.Switch) {
                FocusControl.automatic(context, it)
                update()
                if (it) ReminderScheduler.check(context)
            }, verticalAlignment = Alignment.CenterVertically) {
                Text("Missed quest penalty", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Switch(options.automatic, null, enabled = ready || options.automatic)
            }
            Text("Optional. On the next active day, block these apps for 15 min per missed workout, custom quest or habit, plus 15 min per prior missed day. Maximum 60 min. Rest and paused days are exempt.",
                color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        item {
            SectionHeader("Choose apps")
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search apps") }, singleLine = true)
        }
        val results = apps.orEmpty().filter { it.label.contains(query, true) }
        if (results.isEmpty()) item { Text(if (apps == null) "Loading apps…" else "No matching apps", color = TextSecondary) }
        items(results, key = { it.id }) { app ->
            val selected = app.id in options.selected
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(selected, role = Role.Checkbox) {
                val next = if (it) options.selected + app.id else options.selected - app.id
                prefs.edit { putStringSet("apps", next) }
                if (next.isEmpty()) {
                    FocusControl.stop(context)
                    FocusControl.automatic(context, false)
                }
                update()
            }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                    Text(app.id, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Checkbox(selected, null)
            }
        }
    }
    if (disclosure) AlertDialog(onDismissRequest = { disclosure = false },
        title = { Text("Allow ASCEND Focus?") },
        text = { Text("ASCEND uses Android Accessibility to check which selected app opens during a timer and return you to Home. It uses app IDs locally, never reads screen contents, and never stores or shares an activity log. Your selection stays on this phone. You can disconnect here or in Accessibility settings at any time.") },
        confirmButton = {
            TextButton(onClick = {
                disclosure = false
                prefs.edit { putBoolean("consent", true) }
                update()
                error = runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.isFailure
            }) { Text("Agree and open settings") }
        }, dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } })
}
