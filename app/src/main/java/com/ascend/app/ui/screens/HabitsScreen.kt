package com.ascend.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ascend.app.DashboardState
import com.ascend.app.core.database.HabitEntity
import com.ascend.app.domain.AscendConfig
import com.ascend.app.domain.HabitDifficulty
import com.ascend.app.domain.displayAmount
import com.ascend.app.domain.HabitFrequency
import com.ascend.app.domain.HabitType
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*

data class NewHabitInput(
    val name: String,
    val type: HabitType,
    val target: Double,
    val unit: String,
    val difficulty: HabitDifficulty,
    val frequency: HabitFrequency,
)

@Composable
fun HabitsScreen(
    state: DashboardState,
    allHabits: List<HabitEntity>,
    onToggle: (HabitEntity, Boolean) -> Unit,
    onCreate: (NewHabitInput) -> Unit,
    onRemove: (HabitEntity) -> Unit = {},
) {
    var showCreate by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<HabitEntity?>(null) }
    val scheduledIds = state.habits.mapTo(mutableSetOf()) { it.id }
    val completed = state.habitCompletions.size
    val planned = state.habits.size
    val ideas = com.ascend.app.domain.HabitSuggestions.forPlayer(state, allHabits.map { it.name }, java.time.LocalDate.now())
    var suggestion by remember { mutableIntStateOf(0) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            ScreenHeader(
                title = "Habits",
                subtitle = "Daily checklist",
                trailing = {
                    FilledIconButton(onClick = { showCreate = true }) { Icon(Icons.Outlined.Add, "Create habit") }
                },
            )
        }
        item {
            AscendCard(Modifier.fillMaxWidth().reveal(1), accent = EnergyEmerald, highlighted = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StreakIndicator(state.streak.current, state.streak.longest, Modifier.weight(1f))
                    if (planned > 0 && completed == planned) StatusPill("All done", EnergyEmerald)
                }
                Spacer(Modifier.height(16.dp))
                if (planned > 0) MacroProgressBar("Completed today", completed, planned, "", EnergyEmerald)
                else Text("No habits scheduled today", color = TextSecondary)
                Spacer(Modifier.height(9.dp))
                Text("Earn up to ${AscendConfig.MAX_HABIT_XP_PER_DAY} XP a day from habits.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        if (ideas.isNotEmpty()) item {
            val idea = ideas[suggestion.mod(ideas.size)]
            AscendCard(Modifier.fillMaxWidth()) {
                Text("SUGGESTED FOR YOU", color = EnergyCyan, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Text(idea.action, style = MaterialTheme.typography.titleLarge)
                Text(idea.reason, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                val schedule = when (idea.frequency) {
                    HabitFrequency.THREE_TIMES_WEEKLY -> "Mon · Wed · Fri"
                    HabitFrequency.WEEKDAYS -> "Weekdays"
                    else -> "Daily"
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SystemButton("Add · $schedule", {
                        onCreate(NewHabitInput(idea.action, HabitType.CHECKBOX, 1.0, "done", HabitDifficulty.NORMAL, idea.frequency))
                    }, Modifier.weight(1f), secondary = true)
                    if (ideas.size > 1) TextButton(onClick = { suggestion++ }) { Text("Another") }
                }
            }
        }
        item { SectionHeader("Your habits") }
        if (allHabits.isEmpty()) {
            item { EmptyState("Build your first habit", "Choose one action small enough to keep on a hard day.", "Create a habit", { showCreate = true }) }
        } else {
            items(allHabits, key = { it.id }) { habit ->
                val scheduled = habit.id in scheduledIds
                val complete = habit.id in state.habitCompletions
                Box(if (LocalMotionEnabled.current) Modifier.animateItem() else Modifier) { HabitPanel(habit, scheduled, complete, { removing = habit }) { if (scheduled) onToggle(habit, it) } }
            }
        }
    }
    if (showCreate) NewHabitDialog({ showCreate = false }) {
        onCreate(it)
        showCreate = false
    }
    removing?.let { habit ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove habit?") },
            text = { Text("${habit.name} will leave your active habits and future reminders. Past completions and earned XP will be kept.") },
            confirmButton = { TextButton(onClick = { onRemove(habit); removing = null }) { Text("Remove habit", color = EnergyCrimson) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep habit") } })
    }
}

@Composable
private fun HabitPanel(habit: HabitEntity, scheduled: Boolean, complete: Boolean, onRemove: () -> Unit, onToggle: (Boolean) -> Unit) {
    val fill by androidx.compose.animation.animateColorAsState(
        if (complete) androidx.compose.ui.graphics.Color(0xFF12312F) else DeepSurface,
        androidx.compose.animation.core.tween(if (LocalMotionEnabled.current) 260 else 0), label = "habit state")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = fill,
        border = androidx.compose.foundation.BorderStroke(.75.dp, if (complete) EnergyEmerald.copy(.35f) else Hairline),
    ) {
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toggleable(complete, enabled = scheduled, role = Role.Checkbox, onValueChange = onToggle)
                    .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = complete,
                    onCheckedChange = null,
                    enabled = scheduled,
                    colors = CheckboxDefaults.colors(checkedColor = EnergyEmerald, checkmarkColor = Void),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(habit.name, style = MaterialTheme.typography.titleMedium, color = if (scheduled) TextPrimary else TextSecondary)
                    Text(habit.detail(), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
            if (!scheduled) StatusPill("Rest", TextTertiary)
            IconButton(onClick = onRemove) { Icon(Icons.Outlined.DeleteOutline, "Remove ${habit.name}", tint = TextTertiary) }
        }
    }
}

@Composable
private fun NewHabitDialog(onDismiss: () -> Unit, onCreate: (NewHabitInput) -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(HabitType.CHECKBOX) }
    var difficulty by remember { mutableStateOf(HabitDifficulty.NORMAL) }
    var frequency by remember { mutableStateOf(HabitFrequency.EVERY_DAY) }
    var target by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("done") }
    val measurable = type == HabitType.NUMBER || type == HabitType.DURATION
    val valid = name.trim().length >= 3 && (!measurable || (target.toDoubleOrNull() ?: 0.0) > 0) && unit.isNotBlank()

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = DeepSurface, border = androidx.compose.foundation.BorderStroke(.75.dp, Hairline)) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text("Create a habit", style = MaterialTheme.typography.headlineMedium)
                Text("Make the action concrete enough to know when it is done.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                AscendTextField(name, { name = it }, "Habit name")
                Text("Tracking", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                EnumDropdown(HabitType.entries, type) {
                    type = it
                    unit = when (it) { HabitType.DURATION -> "min"; HabitType.NUMBER -> "count"; else -> "done" }
                }
                AnimatedVisibility(measurable) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AscendTextField(target, { target = it }, "Target", true, Modifier.weight(1f))
                        AscendTextField(unit, { unit = it }, "Unit", false, Modifier.weight(1f))
                    }
                }
                Text("Frequency", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                EnumDropdown(HabitFrequency.entries.filterNot { it == HabitFrequency.CUSTOM }, frequency) { frequency = it }
                Text("Difficulty", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                EnumDropdown(HabitDifficulty.entries, difficulty) { difficulty = it }
                StatusPill("${difficulty.xp} XP per completion", EnergyCyan)
                SystemButton(
                    "Create habit",
                    {
                        onCreate(
                            NewHabitInput(
                                name.trim(),
                                type,
                                if (measurable) target.toDouble() else 1.0,
                                unit.trim(),
                                difficulty,
                                frequency,
                            ),
                        )
                    },
                    Modifier.fillMaxWidth(),
                    enabled = valid,
                )
                TextButton(onClick = onDismiss, Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Enum<T>> EnumDropdown(values: List<T>, selected: T, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            selected.name.readable(),
            {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = MaterialTheme.shapes.medium,
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            values.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.name.readable()) },
                    onClick = { onSelect(item); expanded = false },
                )
            }
        }
    }
}

internal fun HabitEntity.detail(): String {
    val amount = target.displayAmount()
    val cadence = when (frequency) {
        "DAILY", "EVERY_DAY" -> "Daily"
        "THREE_TIMES_WEEKLY" -> "3 days a week"
        else -> frequency.readable()
    }
    val alreadyInTitle = name.contains("$amount $unit", ignoreCase = true)
    return listOfNotNull(
        "$amount $unit".takeUnless { unit == "done" || alreadyInTitle },
        cadence,
        "+${HabitDifficulty.valueOf(difficulty).xp} XP",
    ).joinToString(" · ")
}
