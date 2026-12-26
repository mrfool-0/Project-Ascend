package com.ascend.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.ascend.app.DashboardState
import com.ascend.app.healthconnect.*
import com.ascend.app.core.database.HabitEntity
import com.ascend.app.core.database.WorkoutTemplateEntity
import com.ascend.app.domain.MotivationLibrary
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@Composable
fun HomeScreen(
    state: DashboardState,
    todayTemplate: WorkoutTemplateEntity?,
    currentDate: LocalDate,
    profileImagePath: String?,
    onOpenProfile: () -> Unit,
    onStartWorkout: () -> Unit,
    onOpenNutrition: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenHabits: () -> Unit,
    onAddWater: (Int) -> Unit,
    onToggleHabit: (HabitEntity, Boolean) -> Unit,
    week: List<com.ascend.app.TrainingDay> = emptyList(),
    onOpenTraining: () -> Unit = {},
    health: HealthState = HealthState(),
    onHealth: () -> Unit = {},
    stepGoal: Int = StepGoal.DEFAULT,
    details: List<Pair<String, String>> = emptyList(),
    onLedger: () -> Unit = {},
) {
    val workoutDone = state.workoutHistory.any { it.localDate == currentDate.toString() && it.completedAt != null }
    val workoutStarted = state.workoutHistory.any { it.localDate == currentDate.toString() && it.completedAt == null }
    val habitsDone = state.habitCompletions.size
    val habitTotal = state.habits.size

    androidx.compose.foundation.lazy.LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item {
            Row(Modifier.reveal(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(currentDate.format(DateTimeFormatter.ofPattern("EEEE, d MMM")), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Text(state.profile?.displayName ?: "Player", style = MaterialTheme.typography.headlineLarge)
                    Text("LV ${state.level.level}  /  ${state.level.rank.title}   ·   ${state.lifetimeXp} XP", color = EnergyCyan, style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = onOpenProfile, modifier = Modifier.size(60.dp)) {
                    PlayerAvatar(profileImagePath, size = 52.dp)
                }
            }
        }

        item {
            val effectiveDays = if (week.isEmpty()) state.profile?.workoutDays.orEmpty()
                else week.filter { it.template?.isRecovery == false }.joinToString(",") { it.date.dayOfWeek.value.toString() }
            TodayQuestCard(todayTemplate, workoutDone, workoutStarted, effectiveDays, currentDate, week.filter { it.completed }.map { it.date.dayOfWeek }.toSet(), onStartWorkout, details)
            if (week.any { it.adjusted }) Text("Week adjusted", color = EnergyAmber, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onOpenTraining) { Text("View & edit training plan", color = EnergyCyan) }
                TextButton(onClick = onLedger) { Text("All quests", color = TextSecondary) }
            }
        }

        item {
            HealthShortcut(health, stepGoal, onHealth)
            Spacer(Modifier.height(22.dp))
            SectionHeader("Today")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SnapshotTile(
                    "Energy", state.nutrition.calories.toFloat() / (state.target?.calories ?: 1).coerceAtLeast(1), EnergyViolet,
                    state.nutrition.calories.toString(),
                    "of ${state.target?.calories ?: 0} kcal",
                    onOpenNutrition,
                    Modifier.weight(1f),
                )
                SnapshotTile(
                    "Hydration", state.waterMl.toFloat() / (state.target?.waterMl ?: 1).coerceAtLeast(1), EnergyCyan,
                    "${state.waterMl / 1000f}".trimEnd('0').trimEnd('.') + " L",
                    "of ${((state.target?.waterMl ?: 0) / 1000f)} L",
                    onOpenNutrition,
                    Modifier.weight(1f),
                )
                SnapshotTile(
                    "Habits", habitsDone.toFloat() / habitTotal.coerceAtLeast(1), EnergyEmerald,
                    "$habitsDone/$habitTotal",
                    if (habitTotal == 0) "Create one" else "completed",
                    onOpenHabits,
                    Modifier.weight(1f),
                )
            }
        }

        item {
            AscendCard(Modifier.fillMaxWidth().reveal(3), accent = EnergyViolet, onClick = onOpenProgress) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Level ${state.level.level}", style = MaterialTheme.typography.labelMedium, color = EnergyViolet)
                        Text(state.level.rank.title, style = MaterialTheme.typography.titleLarge)
                    }
                    StreakIndicator(state.streak.current, state.streak.longest)
                }
                Spacer(Modifier.height(16.dp))
                XpProgressBar(state.level)
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            SectionHeader("Quick actions")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickAction("Log food", Icons.Outlined.Restaurant, EnergyViolet, onOpenNutrition, Modifier.weight(1f))
                QuickAction("Add water", Icons.Outlined.LocalDrink, EnergyCyan, { onAddWater(250) }, Modifier.weight(1f))
                QuickAction("Train", Icons.Outlined.FitnessCenter, EnergyEmerald, onStartWorkout, Modifier.weight(1f), enabled = !workoutDone && todayTemplate?.name != "TRAINING PAUSED")
            }
        }

        item {
            AscendCard(Modifier.fillMaxWidth(), accent = EnergyCyan) {
                Text("Daily reminder", style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
                Spacer(Modifier.height(8.dp))
                Text("“${MotivationLibrary.quoteFor(currentDate)}”", style = MaterialTheme.typography.titleLarge)
            }
        }

        item {
            SectionHeader("Habits", "$habitsDone/$habitTotal")
            Spacer(Modifier.height(12.dp))
            if (state.habits.isEmpty()) {
                EmptyState("No habits yet", "Choose a suggestion based on your goals and recent logs.", "See suggested habits", onOpenHabits)
            } else {
                AscendCard(Modifier.fillMaxWidth()) {
                    state.habits.take(4).forEachIndexed { index, habit ->
                        HabitRow(habit, habit.id in state.habitCompletions) { onToggleHabit(habit, it) }
                        if (index != state.habits.take(4).lastIndex) HorizontalDivider(color = Hairline.copy(.7f))
                    }
                    if (state.habits.size > 4) {
                        TextButton(onClick = onOpenHabits, Modifier.align(Alignment.End)) { Text("View all") }
                    }
                }
            }
        }

        item {
            SectionHeader("Body trend")
            Spacer(Modifier.height(12.dp))
            if (state.weights.isEmpty()) {
                EmptyState("No weight trend", "Add a reading when you are ready. Trends matter more than single days.", "Record weight", onOpenProgress)
            } else {
                AscendCard(Modifier.fillMaxWidth(), onClick = onOpenProgress) {
                    val latest = state.weights.last().weightKg
                    val start = state.weights.first().weightKg
                    val target = state.profile?.targetWeightKg
                    val movingTowardTarget = target == null || abs(latest - target) <= abs(start - target)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("%.1f".format(latest), style = MaterialTheme.typography.displayMedium)
                        Text(" kg", style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(bottom = 8.dp))
                        Spacer(Modifier.weight(1f))
                        StatusPill("%+.1f kg".format(latest - start), if (movingTowardTarget) EnergyEmerald else EnergyAmber)
                    }
                    Spacer(Modifier.height(14.dp))
                    WeightSparkline(state.weights.takeLast(12).map { it.weightKg }, Modifier.fillMaxWidth().height(72.dp))
                }
            }
        }
    }
}

@Composable
private fun TodayQuestCard(template: WorkoutTemplateEntity?, complete: Boolean, started: Boolean, days: String, date: LocalDate, completed: Set<DayOfWeek>, onStart: () -> Unit, details: List<Pair<String, String>>) {
    val motion = LocalMotionEnabled.current
    val accent by animateColorAsState(if (complete) EnergyEmerald else EnergyCyan, tween(if (motion) 350 else 0), label = "quest accent")
    QuestFrame(Modifier.fillMaxWidth().reveal(1), avatar = if (template?.isRecovery == true) null else LocalAvatar.current, accent = accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                complete -> "QUEST CLEAR"
                started -> "IN PROGRESS"
                template?.isRecovery == true -> "SPECIAL QUEST"
                else -> "DAILY QUEST"
            }, color = accent, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(24.dp))
        AnimatedContent(
            targetState = template?.name?.split(' ')?.joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) } ?: "Loading…",
            transitionSpec = { fadeIn(tween(if (motion) 250 else 0)) togetherWith fadeOut(tween(if (motion) 150 else 0)) },
            label = "quest title",
        ) { title -> Text(title.uppercase(), Modifier.fillMaxWidth(.59f), style = MaterialTheme.typography.displayMedium) }
        Spacer(Modifier.height(8.dp))
        Text(
            if (template == null) "Preparing your week" else if (template.name == "TRAINING PAUSED") "Review your limits in Training" else if (template.isRecovery) "Recovery · ${template.estimatedMinutes} min" else "Strength · ${template.estimatedMinutes} min",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        if (template != null && template.name != "TRAINING PAUSED") {
            Text("+${template.rewardXp} XP", style = MaterialTheme.typography.headlineMedium, color = accent)
        }
        Spacer(Modifier.height(24.dp))
        if (!complete && details.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(Void.copy(.8f), AngularShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                details.take(3).forEach { (exercise, target) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(exercise, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(target, color = accent, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (details.size > 3) Text("+${details.size - 3} more", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Spacer(Modifier.height(12.dp))
        }
        WeekSchedule(days, date, completed = completed)
        Spacer(Modifier.height(20.dp))
        SystemButton(if (complete) "Quest completed" else if (started) "Resume quest" else "Enter quest", onStart, Modifier.fillMaxWidth(), enabled = !complete && template != null && template.name != "TRAINING PAUSED")
    }
}

@Composable
fun WeekSchedule(days: String, date: LocalDate, modifier: Modifier = Modifier, completed: Set<DayOfWeek> = emptySet()) {
    val trainingDays = days.split(',').mapNotNull(String::toIntOrNull).toSet()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DayOfWeek.entries.forEach { day ->
            val today = day == date.dayOfWeek
            val training = day.value in trainingDays
            val done = day in completed
            Column(
                Modifier.weight(1f).clip(CompactShape).background(if (today) Void else androidx.compose.ui.graphics.Color.Transparent)
                    .clearAndSetSemantics { contentDescription = "${day.name.lowercase()}, ${if (training) "training" else "recovery"}${if (today) ", today" else ""}${if (done) ", complete" else ""}" }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(day.name.take(2).readable(), style = MaterialTheme.typography.labelMedium, color = if (today) EnergyCyan else TextSecondary)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(.74f).height(4.dp).clip(CompactShape).background(when {
                    done -> EnergyEmerald
                    training -> EnergyCyan
                    else -> Hairline
                }))
            }
        }
    }
}

@Composable
private fun SnapshotTile(label: String, ratio: Float, color: Color, value: String, supporting: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 84.dp), color = Void) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(supporting, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            val amount by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(if (LocalMotionEnabled.current) 380 else 0), label = "daily total")
            LinearProgressIndicator({ amount }, Modifier.fillMaxWidth().height(4.dp), color = color, trackColor = Hairline, drawStopIndicator = {})
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(82.dp),
        shape = MaterialTheme.shapes.medium,
        color = RaisedSurface.copy(alpha = if (enabled) .7f else .35f),
        border = androidx.compose.foundation.BorderStroke(.75.dp, Hairline),
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (enabled) TextSecondary else TextTertiary)
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = if (enabled) TextPrimary else TextTertiary)
        }
    }
}

@Composable
fun HabitRow(habit: HabitEntity, complete: Boolean, onToggle: (Boolean) -> Unit) {
    val alpha by animateFloatAsState(if (complete) .62f else 1f, if (LocalMotionEnabled.current) spring(stiffness = 600f) else tween(0), label = "habit alpha")
    Row(
        Modifier.fillMaxWidth().toggleable(complete, role = Role.Checkbox, onValueChange = onToggle)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            complete,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(checkedColor = EnergyEmerald, checkmarkColor = Void, uncheckedColor = TextTertiary),
        )
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(habit.name, style = MaterialTheme.typography.bodyLarge, color = TextPrimary.copy(alpha))
            Text(
                habit.detail(),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary.copy(alpha),
            )
        }
        if (complete) StatusPill("Done", EnergyEmerald)
    }
}

@Composable
fun WeightSparkline(values: List<Double>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        repeat(3) { line ->
            val y = size.height * line / 2f
            drawLine(Hairline.copy(.55f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        if (values.isEmpty()) return@Canvas
        if (values.size == 1) {
            drawCircle(EnergyCyan.copy(.2f), 8.dp.toPx(), center)
            drawCircle(EnergyCyan, 4.dp.toPx(), center)
            return@Canvas
        }
        val low = values.min()
        val high = values.max()
        val range = (high - low).takeIf { it > 0 } ?: 1.0
        val points = values.mapIndexed { index, value ->
            Offset(
                index * size.width / (values.size - 1),
                size.height - ((value - low) / range * size.height * .7f).toFloat() - size.height * .15f,
            )
        }
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, EnergyCyan, style = Stroke(2.dp.toPx()))
        drawCircle(EnergyCyan, 4.dp.toPx(), points.last())
        drawCircle(EnergyCyan.copy(.2f), 8.dp.toPx(), points.last())
    }
}
