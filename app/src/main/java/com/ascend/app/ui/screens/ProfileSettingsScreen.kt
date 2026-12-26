package com.ascend.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ascend.app.DashboardState
import com.ascend.app.healthconnect.*
import com.ascend.app.BuildConfig
import com.ascend.app.core.database.UnlockedAchievementEntity
import com.ascend.app.core.database.WorkoutTemplateEntity
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.domain.MealType
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.DayOfWeek

@Composable
fun ProfileSettingsScreen(
    state: DashboardState,
    templates: List<WorkoutTemplateEntity>,
    preferences: AppPreferences,
    unlocked: List<UnlockedAchievementEntity>,
    onBack: () -> Unit,
    onNotification: (String, Boolean) -> Unit,
    onMealSections: (Set<String>) -> Unit,
    onOpenProgress: () -> Unit,
    onOpenQuests: () -> Unit,
    onProfileImage: (String?) -> Unit,
    onOpenTraining: () -> Unit = {},
    health: HealthState = HealthState(),
    onHealth: () -> Unit = {},
    googleBusy: Boolean = false,
    onGoogleLink: () -> Unit = {},
    onFocus: () -> Unit = {},
    onAvatar: (Int) -> Unit = {},
    onEveningHour: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val cloud = (context.applicationContext as com.ascend.app.AscendApplication).cloudProgress
    val signInStage by cloud.stage.collectAsState()
    val backupStatus by cloud.backupStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var imageError by remember { mutableStateOf<String?>(null) }
    var avatarPicker by remember { mutableStateOf(false) }
    if (avatarPicker) AlertDialog(
        onDismissRequest = { avatarPicker = false },
        text = { AvatarSelector(preferences.avatar, onAvatar) },
        confirmButton = { TextButton(onClick = { avatarPicker = false }) { Text("Done") } },
    )
    var expanded by remember { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { persistProfileImage(context, uri) } }
                .onSuccess { path ->
                    preferences.profileImagePath?.takeIf { it != path }?.let { runCatching { File(it).delete() } }
                    onProfileImage(path)
                    imageError = null
                }
                .onFailure { imageError = it.message ?: "Unable to save that image" }
        }
    }
    val profile = state.profile
    val recoveryTemplateIds = remember(templates) { templates.filter { it.isRecovery }.mapTo(mutableSetOf()) { it.id } }
    val workoutCount = state.workoutHistory.count { it.completedAt != null && it.templateId !in recoveryTemplateIds }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item {
            ScreenHeader(
                title = "Profile",
                subtitle = "Best streak · ${state.streak.longest} days",
                leading = {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
            )
        }

        item {
            QuestFrame(Modifier.fillMaxWidth().reveal(1), avatar = preferences.avatar) {
                Column(Modifier.fillMaxWidth(.61f)) {
                    Box(Modifier.width(82.dp)) {
                        if (preferences.profileImagePath == null) AscendEmblem(52.dp)
                        else PlayerAvatar(preferences.profileImagePath, size = 64.dp)
                        IconButton(
                            onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.align(Alignment.BottomEnd).size(48.dp),
                        ) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(EnergyViolet).border(2.dp, DeepSurface, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Edit, "Change profile image", Modifier.size(16.dp), tint = Void)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column {
                        Text(profile?.displayName ?: "Player", style = MaterialTheme.typography.displayMedium)
                        Text("LV ${state.level.level}  /  ${state.level.rank.title}", style = MaterialTheme.typography.labelLarge, color = EnergyCyan)
                        Spacer(Modifier.height(8.dp))
                        StatusPill(
                            if (profile?.googleAccountEmail != null) "Cloud linked" else "Local profile",
                            if (profile?.googleAccountEmail != null) EnergyEmerald else EnergyCyan,
                        )
                    }
                }
                imageError?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = EnergyCrimson, style = MaterialTheme.typography.bodySmall)
                }
                if (preferences.profileImagePath != null) {
                    TextButton(
                        onClick = {
                            preferences.profileImagePath.let { runCatching { File(it).delete() } }
                            onProfileImage(null)
                        },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("Remove photo", color = TextSecondary) }
                }
                TextButton(onClick = { avatarPicker = true }) { Text("Change avatar") }
                XpProgressBar(state.level)
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Total XP" to "%,d".format(state.lifetimeXp), "Streak" to "${state.streak.current}d",
                    "Workouts" to workoutCount.toString(), "Badges" to unlocked.size.toString()).forEach { (label, amount) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(amount, style = MaterialTheme.typography.headlineMedium)
                        Text(label, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            SectionHeader("Explore")
            Spacer(Modifier.height(12.dp))
            SystemButton("Focus timer & app blocking", onFocus, Modifier.fillMaxWidth(), secondary = true)
            Spacer(Modifier.height(10.dp))
            HealthShortcut(health, preferences.stepGoal, onHealth)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProfileShortcut("Progress", "Charts & trends", Icons.Outlined.QueryStats, EnergyCyan, onOpenProgress, Modifier.weight(1f))
                ProfileShortcut("Quest ledger", "Goals & badges", Icons.Outlined.MilitaryTech, EnergyViolet, onOpenQuests, Modifier.weight(1f))
            }
        }

        item {
            SectionHeader("Preferences")
            Spacer(Modifier.height(12.dp))
            SettingsGroup {
                SettingsExpandableRow(
                    key = "notifications",
                    expanded = expanded == "notifications",
                    onToggle = { expanded = if (expanded == "notifications") null else "notifications" },
                    icon = Icons.Outlined.NotificationsNone,
                    title = "Notifications",
                    subtitle = "Choose which reminders can reach you",
                ) {
                    NotificationSettings(preferences, onNotification, onEveningHour)
                }
                SettingsDivider()
                SettingsExpandableRow(
                    key = "meals",
                    expanded = expanded == "meals",
                    onToggle = { expanded = if (expanded == "meals") null else "meals" },
                    icon = Icons.Outlined.RestaurantMenu,
                    title = "Meal sections",
                    subtitle = "Personalize your nutrition log",
                ) {
                    MealSectionSettings(preferences.mealSections, onMealSections)
                }
                SettingsDivider()
                SettingsInfoRow(Icons.Outlined.Straighten, "Units", profile?.unitSystem?.lowercase()?.replaceFirstChar(Char::uppercase) ?: "Metric")
                SettingsDivider()
                SettingsInfoRow(Icons.Outlined.Animation, "Motion", if (LocalMotionEnabled.current) "Follows Android settings" else "Reduced motion")
            }
        }

        item {
            SectionHeader("Training plan")
            Spacer(Modifier.height(12.dp))
            SystemButton("Customize training plan", onOpenTraining, Modifier.fillMaxWidth(), secondary = true)
            Spacer(Modifier.height(12.dp))
            AscendCard(Modifier.fillMaxWidth()) {
                PlanLine(Icons.Outlined.Flag, "Goal", profile?.objective?.humanize() ?: "Not set")
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline.copy(.65f))
                PlanLine(Icons.Outlined.FitnessCenter, "Training", "${profile?.workoutFrequency ?: 0} days · ${formatWorkoutDays(profile?.workoutDays)}")
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline.copy(.65f))
                PlanLine(Icons.Outlined.AccountTree, "Split", profile?.trainingSplit?.humanize() ?: "Auto")
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline.copy(.65f))
                PlanLine(Icons.Outlined.Timer, "Time limit", "${profile?.sessionMinutes ?: 45} min")
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline)
                PlanLine(Icons.Outlined.CenterFocusStrong, "Focus", profile?.focusAreas?.humanizeList() ?: "Balanced")
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline.copy(.65f))
                PlanLine(Icons.Outlined.HealthAndSafety, "Considerations", profile?.injuries?.humanizeList()?.ifBlank { "None reported" } ?: "None reported")
            }
        }

        item {
            SectionHeader("Account & privacy")
            Spacer(Modifier.height(12.dp))
            SystemButton(if (googleBusy) signInStage?.label ?: "Finishing connection…" else if (profile?.googleAccountEmail != null) "Sync Google progress" else "Link Google & save progress",
                onGoogleLink, Modifier.fillMaxWidth(), enabled = !googleBusy && cloud.isConfigured)
            Spacer(Modifier.height(8.dp))
            Text("Optional cloud snapshot of player metrics and recent progress. Workout detail, chat, photos and weekly swaps remain on this device.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            if (profile?.googleAccountEmail != null) {
                Spacer(Modifier.height(8.dp))
                val matchingBackup = backupStatus.email.equals(profile.googleAccountEmail, ignoreCase = true)
                Text(if (matchingBackup) backupStatus.message else "Google linked. No cloud backup confirmed yet; tap Sync Google progress.",
                    style = MaterialTheme.typography.bodySmall, color = if (matchingBackup && backupStatus.saved) EnergyEmerald else EnergyAmber)
            }
            Spacer(Modifier.height(12.dp))
            SettingsGroup {
                SettingsInfoRow(
                    if (profile?.googleAccountEmail != null) Icons.Outlined.AccountCircle else Icons.Outlined.CloudOff,
                    "Google account",
                    profile?.googleAccountEmail ?: "Stored only on this device",
                    if (profile?.googleAccountEmail != null) EnergyEmerald else EnergyCyan,
                )
                SettingsDivider()
                TextButton(onClick = onHealth) {
                    Icon(Icons.Outlined.HealthAndSafety, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Health Connect permissions")
                }
                SettingsDivider()
                SettingsExpandableRow(
                    key = "privacy",
                    expanded = expanded == "privacy",
                    onToggle = { expanded = if (expanded == "privacy") null else "privacy" },
                    icon = Icons.Outlined.Shield,
                    title = "Data & privacy",
                    subtitle = "Local-first by default",
                ) {
                    Text(
                        "Your profile, workouts, food log and chat history remain on this device. A compact progress snapshot is uploaded only after you explicitly link Google. SYSTEM processes chat on your device. Chat messages stay out of your progress snapshot. Google ML Kit collects API usage and performance metrics.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                SettingsDivider()
                SettingsExpandableRow(
                    key = "about",
                    expanded = expanded == "about",
                    onToggle = { expanded = if (expanded == "about") null else "about" },
                    icon = Icons.Outlined.Info,
                    title = "About ASCEND",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} · native Android",
                ) {
                    Text(
                        "Turn your life into a quest. SYSTEM and nutrition estimates provide planning guidance and do not replace qualified medical care.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                SettingsDivider()
                SettingsExpandableRow(
                    key = "licenses",
                    expanded = expanded == "licenses",
                    onToggle = { expanded = if (expanded == "licenses") null else "licenses" },
                    icon = Icons.Outlined.Code,
                    title = "Open-source notices",
                    subtitle = "Libraries, fonts and licenses",
                ) {
                    Text(
                        "AndroidX, Jetpack Compose, Kotlin, Coil, and the Firebase Android SDK use Apache License 2.0 components. Barlow Condensed, Manrope and JetBrains Mono use the SIL Open Font License 1.1. On-device generation uses Google ML Kit under Google’s terms. Complete attribution is in THIRD_PARTY_NOTICES.md.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileShortcut(title: String, subtitle: String, icon: ImageVector, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 132.dp),
        shape = MaterialTheme.shapes.large,
        color = RaisedSurface.copy(.82f),
        border = androidx.compose.foundation.BorderStroke(.75.dp, Hairline),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row {
                Box(Modifier.size(36.dp).clip(CircleShape).background(color.copy(.12f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(20.dp), tint = color)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.ArrowOutward, null, Modifier.size(18.dp), tint = TextTertiary)
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun PlanLine(icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(EnergyViolet.copy(.1f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = EnergyViolet)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(RaisedSurface.copy(.7f)).border(.75.dp, Hairline, MaterialTheme.shapes.large),
        content = content,
    )
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Hairline.copy(.7f))

@Composable
private fun SettingsInfoRow(icon: ImageVector, title: String, value: String, accent: Color = TextSecondary) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = accent)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(3.dp))
            Text(value, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

@Composable
private fun SettingsExpandableRow(
    key: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 90f else 0f, spring(stiffness = 600f), label = "$key chevron")
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(21.dp), tint = EnergyCyan)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.rotate(rotation), tint = TextTertiary)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 50.dp, end = 16.dp, bottom = 16.dp)) { content() }
        }
    }
}

@Composable
private fun NotificationSettings(preferences: AppPreferences, onChange: (String, Boolean) -> Unit, setHour: (Int) -> Unit) {
    Column {
        NotificationAccess()
        NotificationToggle("Morning quest · 05–12", "morning", preferences.morningNotifications, onChange)
        NotificationToggle("Training & completion", "workout", preferences.workoutNotifications, onChange)
        NotificationToggle("Nutrition check · 14:00", "nutrition", preferences.nutritionNotifications, onChange)
        NotificationToggle("Water · every 3h from 10", "water", preferences.waterNotifications, onChange)
        NotificationToggle("Short walk · 11 & 17", "walk", preferences.walkNotifications, onChange)
        NotificationToggle("Bedtime summary", "evening", preferences.eveningNotifications, onChange)
        if (preferences.eveningNotifications) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val hour = preferences.eveningHour
                IconButton(onClick = { setHour(hour - 1) }, enabled = hour > 18) { Icon(Icons.Outlined.Remove, "Earlier") }
                Text("$hour:00", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { setHour(hour + 1) }, enabled = hour < 23) { Icon(Icons.Outlined.Add, "Later") }
            }
        }
        Text("Morning alerts use the first unlock ASCEND detects. Android may delay alerts while saving power.",
            style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
private fun NotificationToggle(label: String, key: String, checked: Boolean, onChange: (String, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = androidx.compose.ui.semantics.Role.Switch) { onChange(key, it) },
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked, null)
    }
}

@Composable
private fun MealSectionSettings(enabled: Set<String>, onChange: (Set<String>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MealType.entries.forEach { meal ->
            val checked = meal.name in enabled
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(meal.name.lowercase().replaceFirstChar(Char::uppercase), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Checkbox(checked, { selected -> onChange(if (selected) enabled + meal.name else enabled - meal.name) })
            }
        }
    }
}

private fun persistProfileImage(context: Context, uri: Uri): String {
    val destination = File(context.filesDir, "player_profile_${System.currentTimeMillis()}.image")
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    total += count
                    require(total <= 12L * 1024 * 1024) { "Choose an image smaller than 12 MB" }
                    output.write(buffer, 0, count)
                }
                require(total > 0) { "The selected image is empty" }
            }
        } ?: error("The selected image could not be read")
        return destination.absolutePath
    } catch (failure: Throwable) {
        destination.delete()
        throw failure
    }
}

private fun String.humanize(): String = lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

private fun String.humanizeList(): String = split(',').filter(String::isNotBlank).joinToString(" · ") { it.humanize() }

private fun formatWorkoutDays(raw: String?): String {
    val names = raw?.split(',')?.mapNotNull(String::toIntOrNull)?.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }
        ?.map { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }.orEmpty()
    return names.ifEmpty { listOf("Schedule pending") }.joinToString(" · ")
}
