package com.ascend.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ascend.app.*
import com.ascend.app.core.database.*
import com.ascend.app.domain.*
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class PlanExerciseEdit(val templateId: String, val linkId: String?, val name: String, val sets: Int, val min: Int, val max: Int, val remove: Boolean = false, val durationSeconds: Int = 0, val position: Int? = null, val group: String? = null)

@Composable
fun TrainingPlanScreen(
    profile: UserProfileEntity?, week: List<TrainingDay>, templates: List<WorkoutTemplateEntity>,
    links: List<WorkoutExerciseEntity>, exercises: List<ExerciseEntity>, busy: Boolean,
    onBack: () -> Unit, onSystem: () -> Unit, onRebuild: (ProgramSettings) -> Unit,
    onSwap: (LocalDate, LocalDate) -> Unit, onEdit: (PlanExerciseEdit) -> Unit,
) {
    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var rebuilding by rememberSaveable { mutableStateOf(false) }
    var swapFrom by rememberSaveable { mutableStateOf<String?>(null) }
    var swapTo by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<PlanExerciseEdit?>(null) }
    val active = templates.filter { it.active && !it.isRecovery && it.rotationIndex < (profile?.workoutFrequency ?: 6) }.sortedBy { it.rotationIndex }
    val today = LocalDate.now()
    val current = week.find { it.date == today }?.template
    val template = active.find { it.rotationIndex == (selectedIndex ?: current?.rotationIndex) } ?: active.firstOrNull()
    val session = links.filter { it.templateId == template?.id }.sortedBy { it.orderIndex }
    val names = exercises.associateBy { it.id }
    val working = links.filter { link -> active.any { it.id == link.templateId } && link.durationSeconds == 0 }
    val summary = working.groupBy { names[it.exerciseId]?.muscleGroup ?: "Custom" }
        .mapValues { (_, group) -> group.sumOf { it.targetSets } }.toList().sortedByDescending { it.second }
    var breakdown by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            ScreenHeader("Training", profile?.objective?.readable().orEmpty(),
                leading = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                trailing = { IconButton(onClick = onSystem) { Icon(Icons.Outlined.ChatBubbleOutline, "Ask SYSTEM") } })
        }
        item {
            AscendCard(Modifier.fillMaxWidth()) {
                Text(if (active.isEmpty()) "Training paused" else "${active.size} days · ${active.sumOf { it.estimatedMinutes }} min", style = MaterialTheme.typography.headlineMedium)
                Text("${profile?.equipment?.readable().orEmpty()} · ${profile?.sessionMinutes ?: 45} min limit", color = TextSecondary)
                Spacer(Modifier.height(16.dp))
                WeekSchedule(week.filter { it.template?.isRecovery == false }.joinToString(",") { it.date.dayOfWeek.value.toString() }, today,
                    completed = week.filter { it.completed }.map { it.date.dayOfWeek }.toSet())
                if (active.isEmpty()) Text("Review your equipment and exclusions. Discuss health limits with a clinician before training.", color = EnergyAmber)
                if (summary.isNotEmpty()) {
                    TextButton({ breakdown = !breakdown }) { Text(if (breakdown) "Hide set breakdown" else "${working.sumOf { it.targetSets }} sets · View by muscle") }
                    if (breakdown) {
                        Text("Base week by primary muscle. Secondary muscles and timed work are excluded.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        summary.forEach { (label, n) ->
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator({ n.toFloat() / summary.first().second.coerceAtLeast(1) }, Modifier.weight(1f), color = EnergyCyan, trackColor = Hairline, drawStopIndicator = {})
                                Text("  $n", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                if (active.any { it.estimatedMinutes > (profile?.sessionMinutes ?: 90) }) {
                    val over = active.count { it.estimatedMinutes > (profile?.sessionMinutes ?: 90) }
                    Text(if (over == 1) "One session runs long. Edit it or preview a shorter plan." else "$over sessions run long. Edit them or preview a shorter plan.", style = MaterialTheme.typography.bodySmall, color = EnergyAmber)
                    Spacer(Modifier.height(12.dp))
                }
                SystemButton("Customize plan", { rebuilding = true }, Modifier.fillMaxWidth(), enabled = !busy && profile != null)
            }
        }
        item {
            SectionHeader("This week", if (week.any { it.adjusted }) "Adjusted" else null)
            Text("Tap a workout to edit it. Arrows swap days this week.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            week.forEach { day ->
                val entry = day.template
                val canEdit = entry?.active == true && active.any { it.rotationIndex == entry.rotationIndex }
                val selected = entry != null && entry.rotationIndex == template?.rotationIndex
                Row(Modifier.fillMaxWidth().clickable(enabled = canEdit) { selectedIndex = entry?.rotationIndex
                    scope.launch { list.animateScrollToItem(3) }
                }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(day.date.format(DateTimeFormatter.ofPattern("EEE d")), Modifier.width(68.dp), style = MaterialTheme.typography.labelMedium,
                        color = if (day.date == today) EnergyCyan else TextSecondary)
                    Column(Modifier.weight(1f)) {
                        Text(when { entry == null -> "Loading"; entry.name == "TRAINING PAUSED" -> "Paused"; entry.isRecovery -> "Rest"; else -> entry.name.readable() },
                            style = MaterialTheme.typography.titleMedium, color = if (selected) EnergyCyan else if (entry?.isRecovery == true) TextTertiary else TextPrimary)
                        if (day.adjusted || entry?.active == false) Text(if (entry?.active == false) "Earlier plan" else "Swapped", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    if (entry != null && !entry.isRecovery) Text("${entry.estimatedMinutes}m", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    if (day.completed) Icon(Icons.Outlined.CheckCircle, "Completed", Modifier.width(48.dp), tint = EnergyEmerald)
                    else if (day.date >= today && entry != null && entry.name != "TRAINING PAUSED") {
                        IconButton({ swapFrom = day.date.toString() }, enabled = !busy) {
                            Icon(Icons.Outlined.SwapVert, "Swap ${day.date}", tint = TextSecondary)
                        }
                    } else Spacer(Modifier.width(48.dp))
                }
                HorizontalDivider(color = Hairline)
            }
        }
        if (template != null) item {
            SectionHeader("Edit sessions", "${template.estimatedMinutes} min")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                active.forEach { item -> FilterChip(selected = item.id == template.id, onClick = { selectedIndex = item.rotationIndex }, label = { Text(item.name.readable()) }) }
            }
            Text("Changes apply to future sessions. Started workouts keep their original exercises.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            if (template.estimatedMinutes > (profile?.sessionMinutes ?: 90)) Text("This session exceeds your time limit.", color = EnergyAmber)
        }
        items(session, key = { it.id }) { link ->
            val ex = names[link.exerciseId]
            val input = PlanExerciseEdit(link.templateId, link.id, ex?.name.orEmpty(), link.targetSets, link.minReps, link.maxReps,
                durationSeconds = link.durationSeconds, position = session.indexOf(link), group = ex?.muscleGroup)
            AscendCard(Modifier.fillMaxWidth(), onClick = if (busy) null else ({ editing = input })) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ex?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(if (link.durationSeconds > 0) "${link.durationSeconds / 60} min · Timed" else
                            "${link.targetSets} × ${link.minReps}–${link.maxReps} reps · ${TrainingGuide.restSeconds(ex?.muscleGroup.orEmpty(), link.minReps)}s rest", color = TextSecondary)
                    }
                    IconButton({ editing = input }, enabled = !busy) { Icon(Icons.Outlined.Edit, "Edit ${input.name}", tint = TextSecondary) }
                    IconButton({ editing = input.copy(remove = true) }, enabled = !busy && session.size > 1) { Icon(Icons.Outlined.DeleteOutline, "Remove ${input.name}", tint = TextSecondary) }
                }
            }
        }
        item { template?.let { SystemButton("Add exercise", { editing = PlanExerciseEdit(it.id, null, "", 3, 8, 12) }, Modifier.fillMaxWidth(), enabled = !busy, secondary = true) } }
    }
    if (rebuilding && profile != null) ProgramEditor(profile, { rebuilding = false }) { onRebuild(it); rebuilding = false }
    if (swapFrom != null) AlertDialog(onDismissRequest = { swapFrom = null; swapTo = null },
        title = { Text("Exchange this week's days") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Move " + week.find { it.date.toString() == swapFrom }?.template?.name + " from " + swapFrom + ". Choose another day.")
            val candidates = week.filter { it.date.toString() != swapFrom && it.date >= LocalDate.now() && !it.completed && it.template != null && it.template.name != TrainingGuide.PAUSED && it.template.id != week.find { source -> source.date.toString() == swapFrom }?.template?.id }
            if (candidates.isEmpty()) Text("No different uncompleted protocol remains this week. Rebuild your base schedule if you need a lasting change.", color = EnergyAmber)
            candidates.forEach { day ->
                FilterChip(selected = swapTo == day.date.toString(), onClick = { swapTo = day.date.toString() },
                    label = { Text(day.date.dayOfWeek.name + " · " + day.template?.name) })
            }
            Text("The two protocols exchange places. No habits are removed. Recorded workouts cannot be moved.", color = TextSecondary)
        } },
        confirmButton = { TextButton(enabled = swapTo != null && !busy, onClick = { onSwap(LocalDate.parse(swapFrom), LocalDate.parse(swapTo)); swapFrom = null; swapTo = null }) { Text("Confirm exchange") } },
        dismissButton = { TextButton(onClick = { swapFrom = null; swapTo = null }) { Text("Keep schedule") } })
    editing?.let { input -> ExerciseEditor(input, session.size, profile, session.mapNotNull { names[it.exerciseId]?.name }, { editing = null }) { onEdit(it); editing = null } }
}

@Composable
private fun ProgramEditor(profile: UserProfileEntity, dismiss: () -> Unit, save: (ProgramSettings) -> Unit) {
    var days by rememberSaveable { mutableStateOf(profile.workoutDays.split(',').mapNotNull(String::toIntOrNull).map(DayOfWeek::of).toSet()) }
    var focus by rememberSaveable { mutableStateOf(FocusRules.normalize(profile.focusAreas.split(',').mapNotNull { runCatching { FocusArea.valueOf(it) }.getOrNull() }.toSet())) }
    var split by rememberSaveable { mutableStateOf(TrainingSplit.valueOf(profile.trainingSplit)) }
    var equipment by rememberSaveable { mutableStateOf(Equipment.valueOf(profile.equipment)) }
    var experience by rememberSaveable { mutableStateOf(Experience.valueOf(profile.experience)) }
    var objective by rememberSaveable { mutableStateOf(Objective.valueOf(profile.objective)) }
    var minutes by rememberSaveable { mutableIntStateOf(profile.sessionMinutes) }
    var preferences by rememberSaveable { mutableStateOf(profile.trainingPreferences()) }
    var injuries by rememberSaveable { mutableStateOf(profile.limitations().map { it.name }.toSet()) }
    var notes by rememberSaveable { mutableStateOf(profile.injuryNotes) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val editorScroll = rememberScrollState()
    LaunchedEffect(step) { editorScroll.scrollTo(0) }
    val settings = ProgramSettings(days, focus, split, equipment, experience, objective, minutes, preferences, injuries.map(InjuryArea::valueOf).toSet(), notes.trim())
    val problem = when {
        step == 1 && InjuryArea.OTHER.name in injuries && notes.isBlank() -> "Add a note for the other limitation."
        step == 2 && days.size !in 2..6 -> "Choose between two and six training days."
        step == 2 && focus.isEmpty() -> "Choose your focus areas."
        else -> null
    }
    fun back() { if (step == 0) dismiss() else step-- }
    androidx.compose.ui.window.Dialog(onDismissRequest = ::back, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Void).safeDrawingPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOf("Training goals", "Health & limits", "Your schedule", "Review your week")[step],
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                Text("${step + 1} / 4", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = dismiss) { Icon(Icons.Outlined.Close, "Close editor") }
            }
            LinearProgressIndicator({ (step + 1) / 4f }, Modifier.fillMaxWidth(), trackColor = Hairline, drawStopIndicator = {})
            Column(Modifier.weight(1f).verticalScroll(editorScroll).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (step) {
                    0 -> {
                        ChoiceMenu("Main goal", objective, Objective.entries) { objective = it }
                        ChoiceMenu("Experience", experience, Experience.entries) { experience = it }
                        ChoiceMenu("Equipment", equipment, Equipment.entries) { equipment = it }
                        TrainingChoices(preferences) { preferences = it }
                    }
                    1 -> InjuryPage(injuries, { injuries = it }, notes, { notes = it })
                    2 -> {
                        FocusSelector(focus) { focus = it }
                        ChoiceMenu("Weekly split", split, TrainingSplit.entries) { split = it }
                        Text("Training days · choose 2–6", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DayOfWeek.entries.forEach { day -> FilterChip(selected = day in days,
                                onClick = { days = if (day in days) days - day else days + day },
                                label = { Text(day.name.take(3).readable()) }) }
                        }
                        Text("Time per session", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(30,45,60,75,90).forEach { value -> FilterChip(selected = value == minutes,
                                onClick = { minutes = value }, label = { Text("$value min") }) }
                        }
                    }
                    else -> {
                        Text("Saving replaces future sessions, manual edits and remaining swaps. Started workouts, logs and nutrition targets stay intact.", color = EnergyAmber, style = MaterialTheme.typography.bodySmall)
                        val plan = remember(settings) { settings.preview(profile) }
                        PlanPreview(plan)
                    }
                }
            }
            problem?.let { Text(it, color = EnergyAmber, style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = ::back) { Text(if (step == 0) "Cancel" else "Back") }
                SystemButton(when (step) { 2 -> "Generate preview"; 3 -> "Save plan"; else -> "Continue" },
                    { if (step == 3) save(settings) else step++ }, Modifier.weight(1f), enabled = problem == null)
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> ChoiceMenu(label: String, selected: T, values: List<T>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, shape = CompactShape, color = DeepSurface) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Text(selected.name.readable(), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.ExpandMore, null, tint = TextSecondary)
            }
        }
        DropdownMenu(expanded, { expanded = false }) {
            values.forEach { value -> DropdownMenuItem(text = { Text(value.name.readable()) }, onClick = { onSelect(value); expanded = false }) }
        }
    }
}

@Composable
private fun ExerciseEditor(input: PlanExerciseEdit, count: Int, profile: UserProfileEntity?, existing: List<String>, dismiss: () -> Unit, save: (PlanExerciseEdit) -> Unit) {
    var name by remember { mutableStateOf(input.name) }; var sets by remember { mutableStateOf(input.sets.toString()) }
    var min by remember { mutableStateOf(input.min.toString()) }; var max by remember { mutableStateOf(input.max.toString()) }
    var timed by remember { mutableStateOf(input.durationSeconds > 0) }
    var minutes by remember { mutableStateOf(if (timed) (input.durationSeconds / 60).toString() else "10") }
    var position by remember { mutableStateOf(input.position) }
    val alternatives = remember(input, profile, existing) {
        if (profile == null || input.group == null) emptyList() else CustomPlanEngine.alternatives(
            input.group, Equipment.valueOf(profile.equipment), profile.limitations(), profile.trainingPreferences().avoid
        ).filterNot { ex -> existing.any { it.equals(ex.name, true) } }
    }
    val selected = alternatives.firstOrNull { it.name == name.trim() }
    val unique = name.trim().equals(input.name, true) || existing.none { it.equals(name.trim(), true) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (input.remove) "Remove exercise?" else "Exercise prescription") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (input.remove) Text(input.name + " will be removed from future sessions. Past logs stay intact.") else {
                if (input.linkId == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!timed, { timed = false }, label = { Text("Sets") })
                    FilterChip(timed, { timed = true }, label = { Text("Minutes") })
                }
                if (position != null) {
                    Text("Position in session")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(count) { i -> FilterChip(position == i, { position = i }, label = { Text("${i+1}") }) }
                    }
                }
                if (!timed && alternatives.isNotEmpty()) {
                    Text("Swap for another ${input.group?.lowercase()} exercise")
                    alternatives.take(4).forEach { ex ->
                        TextButton({ name = ex.name; min = ex.minReps.toString(); max = ex.maxReps.toString() }) { Text(ex.name) }
                    }
                }
                if (!unique) Text("Already in this session", color = EnergyAmber)
                Text("Check custom exercises against your movement limits.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Exercise name") })
                (if (timed) listOf(Triple("Minutes", minutes, { v: String -> minutes = v })) else listOf(Triple("Sets", sets, { v: String -> sets = v }), Triple("Min reps", min, { v: String -> min = v }), Triple("Max reps", max, { v: String -> max = v }))).forEach { (label, value, update) ->
                    OutlinedTextField(value, { if (it.length <= 3 && it.all(Char::isDigit)) update(it) }, label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }
        } },
        confirmButton = { TextButton(enabled = input.remove || unique && (if (timed) name.trim().length in 2..80 && minutes.toIntOrNull() in 1..120 else WorkoutInputRules.isValidExercise(name, sets.toIntOrNull(), min.toIntOrNull(), max.toIntOrNull())),
            onClick = { save(input.copy(name = name.trim(), position = position, group = selected?.muscleGroup ?: input.group?.takeIf { name.trim() == input.name }, sets = if (timed) 1 else sets.toIntOrNull() ?: input.sets, min = if (timed) 1 else min.toIntOrNull() ?: input.min, max = if (timed) 1 else max.toIntOrNull() ?: input.max, durationSeconds = if (timed) (minutes.toIntOrNull() ?: 1) * 60 else 0)) }) { Text(if (input.remove) "Remove" else "Save prescription") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}
