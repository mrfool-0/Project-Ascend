package com.ascend.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ascend.app.AscendApplication
import com.ascend.app.OnboardingProfile
import com.ascend.app.plan
import com.ascend.app.domain.*
import com.ascend.app.ui.components.AngularShape
import com.ascend.app.ui.components.AscendCard
import com.ascend.app.ui.components.SystemButton
import com.ascend.app.ui.theme.*
import com.ascend.app.ui.components.StatusPill
import com.ascend.app.ui.components.FocusSelector
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

private const val LAST_STEP = 16

@Composable
fun OnboardingScreen(externalError: String? = null, onComplete: (OnboardingProfile) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var ageText by rememberSaveable { mutableStateOf("28") }
    var heightText by rememberSaveable { mutableStateOf("175") }
    var weightText by rememberSaveable { mutableStateOf("75") }
    var targetWeightText by rememberSaveable { mutableStateOf("70") }
    var sex by rememberSaveable { mutableStateOf(BiologicalSex.UNSPECIFIED) }
    var units by rememberSaveable { mutableStateOf(UnitSystem.METRIC) }
    var objective by rememberSaveable { mutableStateOf(Objective.GENERAL_HEALTH) }
    var activity by rememberSaveable { mutableStateOf(ActivityLevel.MODERATE) }
    var experience by rememberSaveable { mutableStateOf(Experience.BEGINNER) }
    var equipment by rememberSaveable { mutableStateOf(Equipment.FULL_GYM) }
    var diet by rememberSaveable { mutableStateOf(DietPreference.NON_VEGETARIAN) }
    var trainingTime by rememberSaveable { mutableStateOf(TrainingTime.EVENING) }
    var focusNames by rememberSaveable { mutableStateOf(setOf(FocusArea.FULL_BODY.name)) }
    var sessionMinutes by rememberSaveable { mutableIntStateOf(45) }
    var preferences by rememberSaveable { mutableStateOf(TrainingPreferences()) }
    var injuryNames by rememberSaveable { mutableStateOf(setOf(InjuryArea.NONE.name)) }
    var injuryNotes by rememberSaveable { mutableStateOf("") }
    var frequency by rememberSaveable { mutableIntStateOf(3) }
    var trainingSplit by rememberSaveable { mutableStateOf(TrainingSplit.AUTO) }
    var workoutDayValues by rememberSaveable { mutableStateOf(setOf(1, 3, 5)) }
    var futureVision by rememberSaveable { mutableStateOf("") }
    var coreReason by rememberSaveable { mutableStateOf("") }
    var minimumPromise by rememberSaveable { mutableStateOf("") }
    var lastEstimate by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var calorieText by rememberSaveable { mutableStateOf("") }
    var proteinText by rememberSaveable { mutableStateOf("") }
    var carbsText by rememberSaveable { mutableStateOf("") }
    var fatText by rememberSaveable { mutableStateOf("") }
    var waterText by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var initializationReady by remember { mutableStateOf(false) }
    val motion = LocalMotionEnabled.current
    val pageScroll = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(step, motion) {
        pageScroll.scrollToItem(0)
        initializationReady = false
        if (step == 15) { if (motion) delay(4_100); initializationReady = true }
    }

    fun metricValues(): Triple<Double, Double, Double> {
        val height = heightText.toDoubleOrNull() ?: 0.0
        val weight = weightText.toDoubleOrNull() ?: 0.0
        val target = targetWeightText.toDoubleOrNull() ?: 0.0
        return if (units == UnitSystem.METRIC) Triple(height, weight, target)
        else Triple(height * 2.54, weight * .45359237, target * .45359237)
    }

    fun estimate(): NutritionCalculation? = runCatching {
        val (height, weight) = metricValues()
        NutritionEngine.calculate(weight, height, ageText.toInt(), sex, activity, objective)
    }.getOrNull()

    fun profile(): OnboardingProfile? = runCatching {
        val estimated = estimate() ?: error("Profile values are incomplete")
        val manual = NutritionCalculation(
            estimated.bmr, estimated.maintenanceCalories,
            calorieText.toIntOrNull() ?: estimated.calories,
            proteinText.toIntOrNull() ?: estimated.proteinGrams,
            carbsText.toIntOrNull() ?: estimated.carbohydrateGrams,
            fatText.toIntOrNull() ?: estimated.fatGrams,
            waterText.toIntOrNull() ?: estimated.waterMl,
        )
        val (height, weight, target) = metricValues()
        OnboardingProfile(
            name = name.trim(), birthDate = LocalDate.now().minusYears(ageText.toLong()),
            heightCm = height, weightKg = weight, targetWeightKg = target,
            sex = sex, units = units, objective = objective, activity = activity,
            experience = experience, equipment = equipment, diet = diet, trainingTime = trainingTime,
            focusAreas = focusNames.map(FocusArea::valueOf).toSet(),
            sessionMinutes = sessionMinutes, trainingPreferences = preferences,
            injuries = injuryNames.map(InjuryArea::valueOf).toSet(), injuryNotes = injuryNotes.trim(),
            workoutFrequency = frequency, trainingSplit = trainingSplit,
            workoutDays = workoutDayValues.map(DayOfWeek::of).toSet(),
            futureVision = futureVision.trim(), coreReason = coreReason.trim(), minimumPromise = minimumPromise.trim(),
            manualTargets = manual.takeUnless {
                it.calories == estimated.calories &&
                    it.proteinGrams == estimated.proteinGrams &&
                    it.carbohydrateGrams == estimated.carbohydrateGrams &&
                    it.fatGrams == estimated.fatGrams &&
                    it.waterMl == estimated.waterMl
            },
        )
    }.getOrNull()

    fun next() {
        error = null
        when (step) {
            1 -> if (name.isBlank() || estimate() == null || metricValues().third !in 25.0..400.0) {
                error = "Enter a player name and valid age, height, weight, and target weight"; return
            }
            3 -> if (focusNames.isEmpty()) { error = "Select at least one focus area"; return }
            4 -> if (InjuryArea.OTHER.name in injuryNames && injuryNotes.isBlank()) { error = "Add a note for your records. Other limitations pause generated training."; return }
            9 -> if (workoutDayValues.size != frequency) { error = "Select exactly $frequency workout days"; return }
            12 -> if (listOf(futureVision, coreReason, minimumPromise).any { it.trim().length < 5 }) {
                error = "Enter at least five characters for each answer"; return
            }
            13 -> {
                val values = listOf(calorieText, proteinText, carbsText, fatText, waterText).map { it.toIntOrNull() }
                val calories = values[0] ?: 0
                val protein = values[1] ?: 0
                val carbs = values[2] ?: -1
                val fat = values[3] ?: -1
                val water = values[4] ?: 0
                if (values.any { it == null } || !NutritionTargetRules.isValid(calories, protein, carbs, fat, water)) {
                    error = "Use supported targets and keep macro energy within 70–120% of calories"; return
                }
            }
        }
        if (step == 12) estimate()?.let {
            val inputs = listOf(calorieText, proteinText, carbsText, fatText, waterText)
            val updated = listOf(it.calories, it.proteinGrams, it.carbohydrateGrams, it.fatGrams, it.waterMl).map(Int::toString)
            // Recalculate untouched estimates on backtracking. Preserve deliberate overrides.
            val values = inputs.mapIndexed { index, value ->
                if (value.isBlank() || value == lastEstimate.getOrNull(index)) updated[index] else value
            }
            calorieText = values[0]
            proteinText = values[1]
            carbsText = values[2]
            fatText = values[3]
            waterText = values[4]
            lastEstimate = updated
        }
        step = (step + 1).coerceAtMost(LAST_STEP)
    }

    fun back() {
        error = null
        step--
    }
    androidx.activity.compose.BackHandler(enabled = step in 1 until LAST_STEP) { back() }

    val titles = listOf(
        "Your first week", "Your starting point", "What’s your main goal?", "Where do you want to focus?",
        "What limits your training?", "How active is your day?", "How do you train?", "What can you use?",
        "How often can you train?", "Which days work best?", "What do you eat?", "When do you train?",
        "What keeps you going?", "Daily nutrition targets", "Your training plan", "Setting up your player",
        "Secure your progress",
    )

    Box(Modifier.fillMaxSize().background(Void)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Column(Modifier.padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AscendEmblem(38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ASCEND", style = MaterialTheme.typography.titleLarge)
                        Text("Player setup", style = MaterialTheme.typography.labelSmall, color = EnergyCyan)
                    }
                    if (step > 0) Text("${step.toString().padStart(2, '0')} / $LAST_STEP", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { if (step == 0) .03f else step / LAST_STEP.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = EnergyViolet,
                    trackColor = Hairline,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(16.dp))
                Text(titles[step], style = MaterialTheme.typography.headlineLarge)
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = pageScroll,
                contentPadding = PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
            ) {
                item {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            if (!motion) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                            else (slideInHorizontally(tween(300, delayMillis = 90)) { it / 16 * direction } + fadeIn(tween(220, delayMillis = 90))) togetherWith
                                fadeOut(tween(90))
                        },
                        label = "player_creation",
                    ) { page ->
                    when (page) {
                        0 -> InitializationIntro()
                        1 -> ProfilePage(name, { name = it }, ageText, { ageText = it }, heightText, { heightText = it }, weightText, { weightText = it }, targetWeightText, { targetWeightText = it }, sex, { sex = it }, units, { units = it })
                        2 -> ChoicePage(Objective.entries, objective, { objective = it }, objectiveCopy)
                        3 -> FocusSelector(focusNames.map(FocusArea::valueOf).toSet()) { selected ->
                            val updated = selected.map { it.name }.toSet()
                            focusNames = updated
                        }
                        4 -> InjuryPage(injuryNames, { injuryNames = it }, injuryNotes, { injuryNotes = it })
                        5 -> ChoicePage(ActivityLevel.entries, activity, { activity = it }, activityCopy)
                        6 -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("How familiar are you with lifting?", style = MaterialTheme.typography.titleMedium)
                            ChoicePage(Experience.entries, experience, { experience = it }) { experienceCopy(it) }
                            TrainingChoices(preferences) { preferences = it }
                        }
                        7 -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            ChoicePage(Equipment.entries, equipment, { equipment = it }) { equipmentCopy(it) }
                            Text("How much time can you give each session?", style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30, 45, 60, 75, 90).forEach { minutes ->
                                    FilterChip(selected = sessionMinutes == minutes, onClick = { sessionMinutes = minutes }, label = { Text("$minutes min") })
                                }
                            }
                        }
                        8 -> FrequencyPage(frequency, trainingSplit, { selected ->
                            if (frequency != selected) workoutDayValues = defaultDays(selected)
                            frequency = selected
                        }, { trainingSplit = it })
                        9 -> WorkoutDaysPage(frequency, workoutDayValues) { workoutDayValues = it }
                        10 -> ChoicePage(DietPreference.entries, diet, { diet = it }) { choice ->
                            when (choice) {
                                DietPreference.VEGETARIAN -> "Plant foods and dairy"
                                DietPreference.EGGETARIAN -> "Vegetarian meals and eggs"
                                DietPreference.NON_VEGETARIAN -> "Includes meat or fish"
                                DietPreference.VEGAN -> "Plant foods only"
                                DietPreference.CUSTOM -> "I’ll choose foods myself"
                            }
                        }
                        11 -> ChoicePage(TrainingTime.entries.filterNot { it == TrainingTime.CUSTOM }, trainingTime, { trainingTime = it }) { choice ->
                            when (choice) {
                                TrainingTime.MORNING -> "Remind me around 7 am"
                                TrainingTime.AFTERNOON -> "Remind me around 1 pm"
                                else -> "Remind me around 6 pm"
                            }
                        }
                        12 -> MindsetPage(futureVision, { futureVision = it }, coreReason, { coreReason = it }, minimumPromise, { minimumPromise = it })
                        13 -> NutritionTargetsPage(
                            estimate(),
                            calorieText, { calorieText = NutritionTargetRules.boundedIntegerInput(it, NutritionTargetRules.MAX_CALORIES) },
                            proteinText, { proteinText = NutritionTargetRules.boundedIntegerInput(it, NutritionTargetRules.MAX_PROTEIN) },
                            carbsText, { carbsText = NutritionTargetRules.boundedIntegerInput(it, NutritionTargetRules.MAX_CARBS) },
                            fatText, { fatText = NutritionTargetRules.boundedIntegerInput(it, NutritionTargetRules.MAX_FAT) },
                            waterText, { waterText = NutritionTargetRules.boundedIntegerInput(it, NutritionTargetRules.MAX_WATER_ML) },
                        )
                        14 -> profile()?.let { PlayerReportPage(it) }
                        15 -> SystemInitializationPage(name.ifBlank { "PLAYER" }, profile())
                        else -> profile()?.let { CloudSavePage(it, onComplete) }
                    }
                }
                }
            }

            (error ?: externalError)?.let { message ->
                Text(message, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = EnergyCrimson, style = MaterialTheme.typography.bodyMedium)
            }
            if (step != LAST_STEP) {
                Surface(
                    modifier = Modifier.navigationBarsPadding(),
                    color = GlassSurface,
                    shadowElevation = 0.dp,
                ) {
                    if (step == 0) {
                        SystemButton("Begin player creation", ::next, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SystemButton("Back", ::back, Modifier.weight(.32f), secondary = true)
                            SystemButton(
                                when (step) { 13 -> "Generate report"; 14 -> "Initialize"; 15 -> "Secure progress"; else -> "Continue" },
                                ::next,
                                Modifier.weight(.68f),
                                enabled = step != 15 || initializationReady,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InitializationIntro() {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Which days can you train?", style = MaterialTheme.typography.displayMedium)
        Text("Choose your schedule, equipment and goals. Review every session before you save.", color = TextSecondary)
        com.ascend.app.ui.components.SummitPanel(Modifier.fillMaxWidth()) {
            Text("Example week", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text("3 days", style = MaterialTheme.typography.displayMedium)
            Text("Full body · 30 min each", color = TextSecondary)
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(12.dp))
            WeekSchedule("1,3,5", LocalDate.now())
            Spacer(Modifier.height(16.dp))
            listOf("Mon" to "Full body A", "Wed" to "Full body B", "Fri" to "Full body C").forEach { (day, label) ->
                Row(Modifier.padding(vertical = 8.dp)) {
                    Text(day, Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("30 min", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
            }
        }
        Text("Your plan stays editable. You can use ASCEND offline.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun ProfilePage(
    name: String, setName: (String) -> Unit, age: String, setAge: (String) -> Unit,
    height: String, setHeight: (String) -> Unit, weight: String, setWeight: (String) -> Unit,
    target: String, setTarget: (String) -> Unit, sex: BiologicalSex, setSex: (BiologicalSex) -> Unit,
    units: UnitSystem, setUnits: (UnitSystem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceRow(UnitSystem.entries, units) { newUnits ->
            if (newUnits != units) {
                fun convert(text: String, factor: Double): String {
                    val current = text.toDoubleOrNull() ?: return text
                    val converted = if (newUnits == UnitSystem.METRIC) current * factor else current / factor
                    return "%.2f".format(java.util.Locale.ROOT, converted).trimEnd('0').trimEnd('.')
                }
                setHeight(convert(height, 2.54))
                setWeight(convert(weight, .45359237))
                setTarget(convert(target, .45359237))
                setUnits(newUnits)
            }
        }
        AscendTextField(name, setName, "Player name")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AscendTextField(age, setAge, "Age", true, Modifier.weight(1f))
            AscendTextField(height, setHeight, if (units == UnitSystem.METRIC) "Height cm" else "Height in", true, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AscendTextField(weight, setWeight, if (units == UnitSystem.METRIC) "Weight kg" else "Weight lb", true, Modifier.weight(1f))
            AscendTextField(target, setTarget, if (units == UnitSystem.METRIC) "Target kg" else "Target lb", true, Modifier.weight(1f))
        }
        Text("For adults 18+. Sex informs the calorie estimate. You can leave it unspecified and edit every target.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        ChoiceRow(BiologicalSex.entries, sex, setSex)
    }
}

@Composable
private fun <T : Enum<T>> ChoicePage(values: List<T>, selected: T, onSelect: (T) -> Unit, copy: (T) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        values.forEach { value ->
            AscendCard(Modifier.fillMaxWidth(), accent = if (value == selected) EnergyCyan else EnergyViolet, highlighted = value == selected, onClick = { onSelect(value) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = value == selected, onClick = null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(value.name.readable(), style = MaterialTheme.typography.titleMedium)
                        Text(copy(value), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun InjuryPage(selected: Set<String>, onChange: (Set<String>) -> Unit, notes: String, onNotes: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AscendCard(Modifier.fillMaxWidth(), accent = EnergyAmber) {
            Text("Health check", style = MaterialTheme.typography.labelLarge, color = EnergyAmber)
            Text("Select current limitations. These choices filter movements. Check your plan with a clinician if you have pain or a medical condition.", color = TextSecondary)
        }
        InjuryArea.entries.chunked(2).forEach { rowValues ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowValues.forEach { value ->
                    val active = value.name in selected
                    FilterChip(
                        selected = active,
                        onClick = {
                            onChange(when {
                                value == InjuryArea.NONE -> setOf(InjuryArea.NONE.name)
                                active -> (selected - value.name).ifEmpty { setOf(InjuryArea.NONE.name) }
                                else -> (selected - InjuryArea.NONE.name) + value.name
                            })
                        },
                        label = { Text(value.name.readable(), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        modifier = Modifier.weight(1f), shape = AngularShape,
                    )
                }
                if (rowValues.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        AscendTextField(notes, onNotes, "Personal notes (not used for filtering)")
        if (InjuryArea.CARDIOVASCULAR.name in selected || InjuryArea.OTHER.name in selected) Text("Training will pause until you review these limits with a clinician and update your plan.", color = EnergyCrimson, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun FrequencyPage(
    selected: Int,
    split: TrainingSplit,
    onSelect: (Int) -> Unit,
    onSplit: (TrainingSplit) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { days ->
                FilterChip(selected == days, { onSelect(days) }, label = { Text("$days") }, modifier = Modifier.weight(1f))
            }
        }
        Text(if (selected == 6) "6 training days · 1 recovery day" else "$selected training days · ${7 - selected} recovery days", color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Text("How should we divide the week?", style = MaterialTheme.typography.titleMedium)
        if (selected == 2 && split == TrainingSplit.PUSH_PULL_LEGS)
            Text("Two days use full body to cover all major movements.", color = EnergyAmber)
        TrainingSplit.entries.forEach { option ->
            AscendCard(
                Modifier.fillMaxWidth(),
                highlighted = split == option,
                accent = if (option == TrainingSplit.FULL_BODY) EnergyCyan else EnergyViolet,
                onClick = { onSplit(option) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = split == option, onClick = null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(option.displayName.readable(), style = MaterialTheme.typography.titleMedium)
                        Text(option.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutDaysPage(required: Int, selected: Set<Int>, onChange: (Set<Int>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Days selected · ${selected.size} / $required", style = MaterialTheme.typography.labelLarge, color = if (selected.size == required) EnergyEmerald else EnergyAmber)
        DayOfWeek.entries.chunked(2).forEach { days ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEach { day ->
                    val active = day.value in selected
                    FilterChip(
                        selected = active,
                        onClick = { onChange(if (active) selected - day.value else if (selected.size < required) selected + day.value else selected) },
                        label = { Text(day.name.lowercase().replaceFirstChar(Char::uppercase), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        modifier = Modifier.weight(1f), shape = AngularShape,
                    )
                }
                if (days.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        AscendCard(Modifier.fillMaxWidth(), accent = EnergyEmerald) {
            Text("Recovery days", style = MaterialTheme.typography.labelLarge, color = EnergyEmerald)
            Text("Tap a selected day to free its place. You can swap days later without changing the rest of your schedule.", color = TextSecondary)
        }
    }
}

@Composable
private fun MindsetPage(vision: String, onVision: (String) -> Unit, reason: String, onReason: (String) -> Unit, promise: String, onPromise: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Give SYSTEM a goal, a reason and a fallback for a difficult day.", color = TextSecondary)
        PromptField("01", "Three months from now, what would you love to do that feels hard today?", vision, onVision)
        PromptField("02", "Why does that matter to you outside the gym?", reason, onReason)
        PromptField("03", "If your usual training time falls through, what small action will you take instead?", promise, onPromise)
    }
}

@Composable
private fun PromptField(number: String, question: String, value: String, onChange: (String) -> Unit) {
    AscendCard(Modifier.fillMaxWidth(), highlighted = value.length >= 5) {
        Text("Question $number", style = MaterialTheme.typography.labelMedium, color = EnergyCyan)
        Spacer(Modifier.height(6.dp)); Text(question, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value, { onChange(it.take(240)) }, Modifier.fillMaxWidth(), minLines = 2, placeholder = { Text("Your answer") }, shape = AngularShape)
    }
}

@Composable
private fun NutritionTargetsPage(
    estimate: NutritionCalculation?, calories: String, setCalories: (String) -> Unit,
    protein: String, setProtein: (String) -> Unit, carbs: String, setCarbs: (String) -> Unit,
    fat: String, setFat: (String) -> Unit, water: String, setWater: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AscendCard(Modifier.fillMaxWidth(), accent = EnergyCyan, highlighted = true) {
            Text("Daily energy estimate", style = MaterialTheme.typography.labelLarge, color = EnergyCyan)
            Spacer(Modifier.height(8.dp))
            Text("BMR  ${estimate?.bmr ?: "—"} kcal", style = MaterialTheme.typography.titleMedium)
            Text("Maintenance · ${estimate?.maintenanceCalories ?: "—"} kcal", color = TextSecondary)
            Spacer(Modifier.height(8.dp))
            Text("Based on your profile and activity using Mifflin–St Jeor. Adjust any estimate below.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AscendTextField(calories, setCalories, "Calories", true, Modifier.weight(1f))
            AscendTextField(protein, setProtein, "Protein g", true, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AscendTextField(carbs, setCarbs, "Carbs g", true, Modifier.weight(1f))
            AscendTextField(fat, setFat, "Fat g", true, Modifier.weight(1f))
        }
        AscendTextField(water, setWater, "Water ml", true)
        val waterMl = water.toIntOrNull() ?: 0
        Text(
            if (waterMl > 0) "Daily water · ${NutritionTargetRules.waterLabel(waterMl)}" else "Enter milliliters · up to 6 L",
            style = MaterialTheme.typography.labelMedium,
            color = EnergyCyan,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2_000, 2_500, 3_000, 3_500).forEach { preset ->
                FilterChip(
                    selected = waterMl == preset,
                    onClick = { setWater(preset.toString()) },
                    label = { Text("${preset / 1_000.0} L") },
                    modifier = Modifier.weight(1f),
                    shape = AngularShape,
                )
            }
        }
        MacroBalanceFeedback(calories, protein, carbs, fat)
    }
}

@Composable
internal fun MacroBalanceFeedback(calories: String, protein: String, carbs: String, fat: String) {
    val target = calories.toIntOrNull() ?: 0
    val proteinValue = protein.toIntOrNull() ?: 0
    val carbValue = carbs.toIntOrNull() ?: 0
    val fatValue = fat.toIntOrNull() ?: 0
    val macroEnergy = NutritionTargetRules.macroCalories(proteinValue, carbValue, fatValue)
    val ratio = if (target > 0) macroEnergy.toFloat() / target else 0f
    val total = macroEnergy.coerceAtLeast(1)
    val aligned = target > 0 && ratio in .70f..1.20f
    AscendCard(Modifier.fillMaxWidth(), accent = if (aligned) EnergyEmerald else EnergyAmber, highlighted = aligned) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Energy from macros", style = MaterialTheme.typography.labelLarge, color = if (aligned) EnergyEmerald else EnergyAmber)
            Spacer(Modifier.weight(1f))
            Text("$macroEnergy kcal", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (target == 0) "Enter a calorie target to calculate alignment."
            else "${(ratio * 100).roundToInt()}% of the $target kcal target · ${macroEnergy - target} kcal difference",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { ratio.coerceIn(0f, 1.2f) / 1.2f },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = if (aligned) EnergyEmerald else EnergyAmber,
            trackColor = Hairline,
            strokeCap = StrokeCap.Round,
        )
        Spacer(Modifier.height(9.dp))
        Text(
            "P ${proteinValue * 4 * 100 / total}%  ·  C ${carbValue * 4 * 100 / total}%  ·  F ${fatValue * 9 * 100 / total}%",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
        )
    }
}

@Composable
private fun PlayerReportPage(profile: OnboardingProfile) {
    val age = java.time.Period.between(profile.birthDate, LocalDate.now()).years
    val target = profile.manualTargets ?: NutritionEngine.calculate(
        profile.weightKg, profile.heightCm, age, profile.sex, profile.activity, profile.objective,
    )
    val bmi = profile.weightKg / ((profile.heightCm / 100) * (profile.heightCm / 100))
    val plan = remember(profile) { profile.plan() }
    val sessionMinutes = plan.weeklyDays.mapIndexed { index, day ->
        val session = plan.workouts[index]
        "${day.name.take(3).readable()} · ${session.name.readable()}" to session.estimatedMinutes
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AscendCard(Modifier.fillMaxWidth(), highlighted = true, accent = EnergyEmerald) {
            Text(profile.name, style = MaterialTheme.typography.headlineMedium)
            Text(plan.title.readable(), style = MaterialTheme.typography.titleLarge, color = EnergyCyan)
            Text("${profile.equipment.name.readable()} · Up to ${profile.sessionMinutes} min", color = TextSecondary)
        }
        AscendCard(Modifier.fillMaxWidth()) {
            Text("Your training week", style = MaterialTheme.typography.labelLarge, color = EnergyViolet)
            Spacer(Modifier.height(6.dp))
            Text("Estimated session time · ${sessionMinutes.sumOf { it.second }} min / week", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(Modifier.height(16.dp)); AttributeGraph(sessionMinutes)
            Spacer(Modifier.height(12.dp))
            Text("Recovery days are separate from these scheduled sessions.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        AscendCard(Modifier.fillMaxWidth()) {
            Text("Nutrition targets", style = MaterialTheme.typography.labelLarge, color = EnergyCyan)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    MacroGraph(target.proteinGrams, target.carbohydrateGrams, target.fatGrams, Modifier.sizeIn(maxWidth = 120.dp, maxHeight = 120.dp).fillMaxWidth().aspectRatio(1f))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.calories} kcal", style = MaterialTheme.typography.titleMedium)
                    listOf(
                        "Protein" to (target.proteinGrams to EnergyCyan),
                        "Carbs" to (target.carbohydrateGrams to EnergyAmber),
                        "Fat" to (target.fatGrams to EnergyEmerald),
                    ).forEach { (label, amount) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(amount.second, androidx.compose.foundation.shape.CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text("${amount.first} g", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Water · ${NutritionTargetRules.waterLabel(target.waterMl)}    BMI · ${"%.1f".format(bmi)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        AscendCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { PlanPreview(plan) }
        }
        Text("Use Back to adjust your answers. Once you start, you can edit any session from Training.", color = TextSecondary)
    }
}

@Composable
private fun AttributeGraph(values: List<Pair<String, Int>>) {
    val maximum = values.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        values.forEach { (label, value) ->
            val animated by animateFloatAsState(value.toFloat() / maximum, tween(650), label = label)
            Column {
                Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = TextSecondary); Text("$value min", style = MaterialTheme.typography.labelMedium, color = EnergyCyan) }
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(progress = { animated }, Modifier.fillMaxWidth().height(5.dp), color = EnergyCyan, trackColor = Hairline, strokeCap = StrokeCap.Round, drawStopIndicator = {})
            }
        }
    }
}

@Composable
private fun MacroGraph(protein: Int, carbs: Int, fat: Int, modifier: Modifier = Modifier) {
    val values = listOf(protein * 4f, carbs * 4f, fat * 9f)
    val total = values.sum().coerceAtLeast(1f)
    Canvas(modifier.semantics { contentDescription = "Macro calorie distribution graph" }) {
        var start = -90f
        val stroke = size.minDimension * .12f
        val inset = stroke / 2
        listOf(EnergyCyan, EnergyAmber, EnergyEmerald).forEachIndexed { index, color ->
            val sweep = values[index] / total * 360f
            if (sweep > 0f) drawArc(color, start, (sweep - 3f).coerceAtLeast(.1f), false, topLeft = Offset(inset, inset), size = Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
            start += sweep
        }
    }
}

@Composable
private fun SystemInitializationPage(name: String, profile: OnboardingProfile?) {
    val lines = remember(profile) {
        val sessions = profile?.plan()?.workouts?.count { !it.recovery } ?: 0
        listOf(
            "IDENTITY LOCKED  //  ${name.uppercase()}",
            "OBJECTIVE MATRIX LINKED",
            if (sessions > 0) "$sessions TRAINING DAYS LINKED" else "TRAINING PAUSED",
            "QUEST ENGINE ONLINE",
        )
    }
    var visibleLines by remember { mutableIntStateOf(0) }
    val motion = LocalMotionEnabled.current
    LaunchedEffect(lines, motion) {
        if (!motion) visibleLines = lines.size
        else { visibleLines = 0; lines.indices.forEach { index -> delay(if (index == 0) 420 else 680); visibleLines = index + 1 } }
    }
    val completion by animateFloatAsState(visibleLines / lines.size.toFloat(), tween(520), label = "initialization_completion")
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(136.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(EnergyViolet.copy(.14f)); drawCircle(EnergyCyan, style = Stroke(2.dp.toPx()))
                drawArc(EnergyViolet, -90f, completion * 360f, false, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            }
            AscendEmblem(72.dp)
        }
        Text("INITIALIZING PLAYER…", style = MaterialTheme.typography.headlineMedium, color = EnergyCyan)
        AscendCard(Modifier.fillMaxWidth(), highlighted = visibleLines == lines.size, accent = if (visibleLines == lines.size) EnergyCyan else EnergyViolet) {
            lines.forEachIndexed { index, line ->
                AnimatedVisibility(
                    visible = index < visibleLines,
                    enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 3 },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = if (index % 2 == 0) EnergyCyan else EnergyViolet, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        TypewriterText(line, line + index)
                    }
                }
            }
            if (visibleLines < lines.size) Text("▌", color = EnergyCyan, style = MaterialTheme.typography.titleMedium)
        }
        if (visibleLines == lines.size) {
            Text("YOU ARE SET, PLAYER.", style = MaterialTheme.typography.displayMedium, color = EnergyEmerald, textAlign = TextAlign.Center)
            Text("The campaign begins with the next honest action.", color = TextSecondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TypewriterText(text: String, key: Any) {
    val motion = LocalMotionEnabled.current
    var count by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, motion) { count = if (motion) 0 else text.length; while (count < text.length) { delay(13); count++ } }
    Text(text.take(count), style = MaterialTheme.typography.labelMedium, color = if (text.startsWith(">")) EnergyCyan else TextSecondary, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun CloudSavePage(profile: OnboardingProfile, onComplete: (OnboardingProfile) -> Unit) {
    val context = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val app = context.applicationContext as AscendApplication
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var linkedEmail by remember { mutableStateOf<String?>(null) }
    val signInStage by app.cloudProgress.stage.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AscendCard(Modifier.fillMaxWidth(), highlighted = true, accent = EnergyCyan) {
            Icon(Icons.Outlined.CloudDone, null, tint = EnergyCyan, modifier = Modifier.size(38.dp)); Spacer(Modifier.height(12.dp))
            Text("Back up your progress", style = MaterialTheme.typography.titleLarge)
            Text("Sign in with Google to save a private progress snapshot to your account.", color = TextSecondary)
        }
        AscendCard(Modifier.fillMaxWidth(), accent = EnergyEmerald) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Security, null, tint = EnergyEmerald); Spacer(Modifier.width(12.dp)); Text("Your data stays private", style = MaterialTheme.typography.labelLarge, color = EnergyEmerald) }
            Spacer(Modifier.height(8.dp)); Text("Offline mode keeps your health and progress data on this device. You can connect Google later in Profile.", color = TextSecondary)
        }
        SystemButton(
            if (working) signInStage?.label ?: "Finishing connection…" else if (app.cloudProgress.isConfigured) "Sign in with Google" else "Google save unavailable",
            {
                if (activity == null) { resultMessage = "Google sign-in is unavailable in this context."; return@SystemButton }
                working = true; resultMessage = null
                scope.launch {
                    try {
                        app.cloudProgress.signInAndCreateBackup(activity, profile)
                            .onSuccess { result ->
                                linkedEmail = result.email
                                if (result.backup.saved) onComplete(profile.copy(googleAccountEmail = result.email))
                                else resultMessage = result.backup.message
                            }
                            .onFailure {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                resultMessage = it.message ?: "Google sign-in failed"
                            }
                    } finally { working = false }
                }
            }, Modifier.fillMaxWidth(), enabled = !working && app.cloudProgress.isConfigured,
        )
        SystemButton(
            if (linkedEmail != null) "Continue · backup pending" else "Continue offline",
            { onComplete(profile.copy(googleAccountEmail = linkedEmail)) }, Modifier.fillMaxWidth(), secondary = true, enabled = !working,
        )
        if (working) Text("Checking your account and waiting for backup confirmation. Your setup stays on this device.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        resultMessage?.let { Text(it, color = EnergyAmber, style = MaterialTheme.typography.bodyMedium) }
        if (!app.cloudProgress.isConfigured) Text("Google save is not configured for this build. You can save your progress privately on this device.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        QuoteCard("Protect the progress, but never confuse the record with the work. You are the work.")
    }
}

@Composable
private fun QuoteCard(quote: String) {
    AscendCard(Modifier.fillMaxWidth(), accent = EnergyViolet) {
        Text("“$quote”", style = MaterialTheme.typography.bodyLarge); Spacer(Modifier.height(5.dp)); Text("— ASCEND SYSTEM", style = MaterialTheme.typography.labelMedium, color = EnergyViolet)
    }
}

@Composable
private fun <T : Enum<T>> ChoiceRow(values: List<T>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(if (value.name == "UNSPECIFIED") "Skip" else value.name.readable(), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center) }, modifier = Modifier.weight(1f), shape = AngularShape)
        }
    }
}

@Composable
@SuppressLint("ModifierParameter")
fun AscendTextField(value: String, onValueChange: (String) -> Unit, label: String, numeric: Boolean = false, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, onValueChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text), shape = AngularShape,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = EnergyViolet, unfocusedBorderColor = Hairline, focusedContainerColor = DeepSurface.copy(.72f), unfocusedContainerColor = DeepSurface.copy(.55f)),
    )
}

@Composable
fun AscendEmblem(size: Dp) {
    Canvas(Modifier.size(size)) {
        val p = Path().apply {
            moveTo(this@Canvas.size.width / 2, 0f); lineTo(this@Canvas.size.width, this@Canvas.size.height)
            lineTo(this@Canvas.size.width * .72f, this@Canvas.size.height * .82f); lineTo(this@Canvas.size.width / 2, this@Canvas.size.height * .34f)
            lineTo(this@Canvas.size.width * .28f, this@Canvas.size.height * .82f); lineTo(0f, this@Canvas.size.height); close()
        }
        drawPath(p, Brush.verticalGradient(listOf(EnergyCyan, EnergyViolet)))
    }
}

private fun defaultDays(frequency: Int): Set<Int> = when (frequency) { 2 -> setOf(2, 5); 3 -> setOf(1, 3, 5); 4 -> setOf(1, 2, 4, 5); 5 -> setOf(1, 2, 3, 5, 6); else -> setOf(1, 2, 3, 4, 5, 6) }
private fun experienceCopy(value: Experience) = when (value) { Experience.BEGINNER -> "New to structured resistance training"; Experience.INTERMEDIATE -> "Consistent training for 1–3 years"; Experience.ADVANCED -> "Experienced with programming and load management" }
private fun equipmentCopy(value: Equipment) = when (value) { Equipment.FULL_GYM -> "Machines, cables, barbells and dumbbells"; Equipment.DUMBBELLS -> "Dumbbells and space to move"; Equipment.HOME_GYM -> "Dumbbells and floor space, no machines required"; Equipment.BODYWEIGHT -> "No equipment required" }

private val objectiveCopy: (Objective) -> String = {
    when (it) {
        Objective.FAT_LOSS -> "A moderate, sustainable calorie deficit"; Objective.MUSCLE_GAIN -> "A controlled surplus supporting training"
        Objective.RECOMPOSITION -> "Near-maintenance body composition focus"; Objective.MAINTAIN_FITNESS -> "Preserve performance and current weight"
        Objective.GENERAL_HEALTH -> "Build strength for everyday activities"; Objective.BUILD_CONSISTENCY -> "Start with shorter sessions you can repeat"
    }
}
private val activityCopy: (ActivityLevel) -> String = {
    when (it) { ActivityLevel.SEDENTARY -> "Mostly seated outside planned exercise"; ActivityLevel.LIGHT -> "Light movement or training 1–3 days weekly"; ActivityLevel.MODERATE -> "Regular movement or training 3–5 days weekly"; ActivityLevel.VERY_ACTIVE -> "Hard training or physical work most days" }
}
