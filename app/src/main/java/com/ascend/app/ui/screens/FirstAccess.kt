package com.ascend.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ascend.app.AscendApplication
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.focus.FocusScreen
import com.ascend.app.healthconnect.*
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import kotlinx.coroutines.launch

@Composable
internal fun FirstAccess(back: () -> Unit, next: () -> Unit) {
    val app = LocalContext.current.applicationContext as AscendApplication
    val prefs by app.preferences.values.collectAsState(initial = AppPreferences())
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf("") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    BackHandler { if (page.isEmpty()) back() else page = "" }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (page) {
            "health" -> {
                val session = remember { HealthSession(AndroidHealthGateway(app)) }
                val state by session.state.collectAsState()
                LaunchedEffect(lifecycle) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { session.follow() }
                }
                HealthRoute(state, prefs, { page = "" }, session::refresh,
                    { scope.launch { app.preferences.noteHealthRequest(it) } },
                    { scope.launch { app.preferences.setStepGoal(it) } })
            }
            "focus" -> FocusScreen { page = "" }
            else -> {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        Text("PLAYER SETUP    /    ACCESS", style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
                        Text("Choose your permissions", style = MaterialTheme.typography.displaySmall)
                        Text("All optional. Change these anytime in Profile.", color = TextSecondary)
                    }
                    item {
                        AscendCard(Modifier.fillMaxWidth()) {
                            SectionHeader("Quest alerts")
                            Text("Your morning quest, workout reminders, fuel check and bedtime recap.", color = TextSecondary)
                            Spacer(Modifier.height(8.dp))
                            NotificationAccess()
                        }
                    }
                    item {
                        AscendCard(Modifier.fillMaxWidth(), onClick = { page = "health" }) {
                            SectionHeader("Health Connect")
                            Text("Choose which metrics to read, including steps and sleep. Readings stay on this phone.", color = TextSecondary)
                            TextButton(onClick = { page = "health" }) { Text("Choose health permissions") }
                        }
                    }
                    item {
                        AscendCard(Modifier.fillMaxWidth(), onClick = { page = "focus" }) {
                            SectionHeader("Focus timer")
                            Text("Limit selected apps. Requires separate Accessibility access.", color = TextSecondary)
                            TextButton(onClick = { page = "focus" }) { Text("Set up app blocking") }
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SystemButton("Back", back, Modifier.weight(.32f), secondary = true)
                    SystemButton("Continue", next, Modifier.weight(.68f))
                }
            }
        }
    }
}

@Composable
internal fun NotificationAccess() {
    val context = LocalContext.current
    val manager = remember { NotificationManagerCompat.from(context) }
    fun enabled() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(com.ascend.app.core.notifications.ReminderWorker.CHANNEL_ID)?.importance != android.app.NotificationManager.IMPORTANCE_NONE
    var allowed by remember { mutableStateOf(enabled()) }
    var prompted by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        prompted = true
        allowed = enabled()
    }
    LifecycleResumeEffect(Unit) {
        allowed = enabled()
        onPauseOrDispose { }
    }
    if (allowed) Text("Notifications enabled", color = EnergyEmerald)
    else Text("Android notifications are off.", color = EnergyAmber, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        if (Build.VERSION.SDK_INT >= 33 && !allowed && !prompted &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }) { Text(if (allowed || prompted || Build.VERSION.SDK_INT < 33) "Notification settings" else "Allow notifications") }
}

@Composable
internal fun Arrival(avatar: Int, email: String?, signedIn: (String?) -> Unit, busy: Boolean, working: (Boolean) -> Unit) {
    val app = LocalContext.current.applicationContext as AscendApplication
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val stage by app.cloudProgress.stage.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        QuestFrame(Modifier.fillMaxWidth()) {
            Text("CHAPTER  01", style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
            Spacer(Modifier.height(24.dp))
            Text("THE\nAWAKENING", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(32.dp))
            Text("Build a training plan. Clear daily quests. Earn your rank.", style = MaterialTheme.typography.bodyMedium)
        }
        AvatarSelector(avatar) { scope.launch { app.preferences.setAvatar(it) } }
        if (email != null) {
            Text("Signed in as $email", color = EnergyEmerald)
            TextButton(onClick = { signedIn(null) }) { Text("Use offline mode") }
        } else {
            SystemButton(if (busy) stage?.label ?: "Signing in…" else "Sign in with Google", {
                activity ?: return@SystemButton
                working(true)
                message = null
                scope.launch {
                    try {
                        signedIn(app.cloudProgress.authenticate(activity).email ?: error("No email returned."))
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        message = failure.message ?: "Couldn’t sign in. Try again or continue offline."
                    } finally { working(false) }
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && app.cloudProgress.isConfigured, secondary = true)
            if (!app.cloudProgress.isConfigured) Text("Google sign-in unavailable in this build.", color = EnergyAmber)
        }
        message?.let { Text(it, color = EnergyAmber) }
        Text("Optional. You choose whether to back up your progress at the end of setup.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
}
