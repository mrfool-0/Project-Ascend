package com.ascend.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ascend.app.domain.*
import com.ascend.app.ui.theme.*

internal fun String.readable(): String {
    val label = lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
    return if (label.length >= 3 && label[label.lastIndex - 1] == ' ' && label.last() in 'a'..'f')
        label.dropLast(1) + label.last().uppercaseChar() else label
}

@Composable
internal fun TrainingChoices(value: TrainingPreferences, onChange: (TrainingPreferences) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("What should your lifting sessions emphasize?", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiftPriority.entries.forEach { p ->
                FilterChip(value.priority == p, { onChange(value.copy(priority = p)) }, label = { Text(p.label) })
            }
        }
        Text(when (value.priority) {
            LiftPriority.AUTO -> "Your main goal guides the number of sets and exercises."
            LiftPriority.STRENGTH -> "Experienced lifters get lower rep ranges and longer rests on selected lifts."
            LiftPriority.GROWTH -> "Prioritize more working sets when time and experience allow."
            LiftPriority.PRACTICE -> "Fewer exercises and at most two sets per movement."
        }, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Coming back after a break?", style = MaterialTheme.typography.titleMedium)
                Text("Start with one or two sets and moderate reps.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Switch(value.returning, { onChange(value.copy(returning = it)) })
        }
        HorizontalDivider(color = Hairline)
        Text("Which movements should we leave out?", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Avoid.entries.forEach { option ->
                FilterChip(option in value.avoid, {
                    onChange(value.copy(avoid = if (option in value.avoid) value.avoid - option else value.avoid + option))
                }, label = { Text(option.label) })
            }
        }
        Text("Finish with an easy walk?", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0,5,10,15).forEach { min ->
                FilterChip(value.walkMinutes == min, { onChange(value.copy(walkMinutes = min)) },
                    label = { Text(if (min == 0) "Skip" else "$min min") })
            }
        }
        Text("Included in your time limit. Skipped when a health limitation is selected.",
            style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
internal fun PlanPreview(plan: CustomPlan) {
    val work = plan.workouts.filterNot { it.recovery }
    val sets = work.flatMap { it.exercises }.filter { it.durationSeconds == 0 }.sumOf { it.sets }
    Text("${work.size} sessions · $sets sets · ${work.sumOf { it.estimatedMinutes }} min", style = MaterialTheme.typography.titleMedium)
    if (work.isEmpty()) {
        plan.safetyNotes.forEach { Text(it, color = EnergyAmber) }
        return
    }
    Text("Sets × reps · rest in seconds. Times include warm-up, rest and any walking.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    plan.weeklyDays.forEachIndexed { index, day ->
        val workout = plan.workouts[index]
        HorizontalDivider(color = Hairline)
        Text("${day.name.take(3).readable()}   ${workout.name.readable()} · ${workout.estimatedMinutes} min", style = MaterialTheme.typography.titleMedium, color = EnergyCyan)
        workout.exercises.forEach { ex ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ex.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(if (ex.durationSeconds > 0) "${ex.durationSeconds / 60} min" else "${ex.sets} × ${ex.minReps}–${ex.maxReps} · ${TrainingGuide.restSeconds(ex.muscleGroup, ex.minReps)}s",
                    style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
        }
    }
    HorizontalDivider(color = Hairline)
    Text("How to train", style = MaterialTheme.typography.titleMedium)
    plan.safetyNotes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
}
