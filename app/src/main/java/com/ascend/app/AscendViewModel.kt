package com.ascend.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ascend.app.core.database.*
import com.ascend.app.healthconnect.*
import com.ascend.app.core.datastore.AppPreferences
import com.ascend.app.core.notifications.ReminderScheduler
import com.ascend.app.domain.HabitType
import com.ascend.app.domain.MealType
import com.ascend.app.domain.SystemTone
import com.ascend.app.ui.screens.NewFoodInput
import com.ascend.app.ui.screens.NewHabitInput
import com.ascend.app.ui.screens.NewExerciseInput
import com.ascend.app.ui.screens.PlanExerciseEdit
import com.ascend.app.domain.WeekRules
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class QuestComplete(val xp: Int) : UiEvent
    data class LevelUp(val from: Int, val to: Int) : UiEvent
    data object PersonalRecord : UiEvent
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AscendViewModel(application: Application, private val repository: AscendRepository) : AndroidViewModel(application) {
    private val _currentDate = MutableStateFlow(LocalDate.now())
    val currentDate: StateFlow<LocalDate> = _currentDate.asStateFlow()
    fun refreshDate() { _currentDate.value = LocalDate.now() }
    private val _onboardingError = MutableStateFlow<String?>(null)
    val onboardingError: StateFlow<String?> = _onboardingError.asStateFlow()
    val preferences: StateFlow<AppPreferences?> = repository.preferencesFlow().map<AppPreferences, AppPreferences?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val dashboard = _currentDate.flatMapLatest(repository::dashboard).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())
    val foods = repository.foods().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val savedMeals = repository.savedMeals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val foodLogs = _currentDate.flatMapLatest(repository::foodLogs).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val habits = repository.habits().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val templates = repository.templates().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val dayOverrides = repository.dayOverrides().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val workoutLinks = repository.workoutLinks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val exerciseCatalog = repository.exerciseCatalog().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val pendingProposal = repository.pendingProposal().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val trainingWeek = combine(dashboard, templates, dayOverrides, currentDate) { state, plans, changes, date ->
        (0..6).map { offset -> TrainingSchedule.resolve(state.profile, plans, changes, state.workoutHistory, WeekRules.monday(date).plusDays(offset.toLong())) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _trainingBusy = MutableStateFlow(false)
    val trainingBusy = _trainingBusy.asStateFlow()
    fun removeHabit(habit: HabitEntity) = changeTraining("Habit removed. Past completions and earned XP kept.") { repository.removeHabit(habit.id) }
    fun rebuildProgram(settings: ProgramSettings) = changeTraining {
        repository.training.rebuild(settings)
        repository.scheduleProgress()
    }
    fun swapDays(first: LocalDate, second: LocalDate) = changeTraining { repository.training.swap(first, second) }
    fun editPlanExercise(input: PlanExerciseEdit) = changeTraining { repository.training.editExercise(input.templateId, input.linkId, input.name, input.sets, input.min, input.max, input.remove, input.durationSeconds, input.position, input.group) }
    fun confirmProposal(id: String, accept: Boolean) = changeTraining(if (accept) "SYSTEM // Change confirmed" else "SYSTEM // Plan kept unchanged") { repository.confirmSystemProposal(id, accept) }
    private val _googleBusy = MutableStateFlow(false)
    val googleBusy = _googleBusy.asStateFlow()
    fun linkGoogle(activity: android.app.Activity) {
        if (_googleBusy.value) return
        _googleBusy.value = true
        viewModelScope.launch {
            try {
                _events.emit(UiEvent.Message(repository.linkGoogle(activity).message))
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { _events.emit(UiEvent.Message(failure.safeMessage()))
            } finally { _googleBusy.value = false }
        }
    }
    private fun changeTraining(success: String = "SYSTEM // Changes saved", action: suspend () -> Unit) {
        if (_trainingBusy.value) return
        _trainingBusy.value = true
        viewModelScope.launch {
            try {
                action()
                _activeWorkout.value?.let { _activeWorkout.value = repository.launchForSession(it.session.id) }
                _events.emit(UiEvent.Message(success))
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { _events.emit(UiEvent.Message(failure.safeMessage()))
            } finally { _trainingBusy.value = false }
        }
    }
    val quests = repository.quests().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val achievements = repository.achievements().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val unlockedAchievements = repository.unlockedAchievements().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val systemMessages = repository.systemMessages().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _systemThinking = MutableStateFlow(false)
    val systemThinking = _systemThinking.asStateFlow()

    private val _activeWorkout = MutableStateFlow<WorkoutLaunch?>(null)
    val activeWorkout: StateFlow<WorkoutLaunch?> = _activeWorkout.asStateFlow()
    val activeSets: StateFlow<List<WorkoutSetEntity>> = _activeWorkout.flatMapLatest { launch ->
        if (launch == null) flowOf(emptyList()) else repository.workoutSets(launch.session.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                _currentDate.value = LocalDate.now()
            }
        }
        viewModelScope.launch {
            preferences.filterNotNull().filter { it.onboardingComplete }.first()
            ReminderScheduler.install(getApplication())
            repository.retryPendingBackup()
            runCatching { repository.seedCoreData() }.onFailure { _events.emit(UiEvent.Message(it.safeMessage())) }
        }
        viewModelScope.launch {
            var previous: Int? = null
            dashboard.filter { it.profile != null }.map { it.level.level }.distinctUntilChanged().collect { level ->
                previous?.let { old -> if (level > old) _events.emit(UiEvent.LevelUp(old, level)) }
                previous = level
            }
        }
    }

    private var savingPlayer = false
    fun finishOnboarding(input: OnboardingProfile) = viewModelScope.launch {
        if (savingPlayer) return@launch
        savingPlayer = true
        _onboardingError.value = null
        runCatching {
            repository.finishOnboarding(input)
        }.onFailure { savingPlayer = false; _onboardingError.value = it.safeMessage() }
    }

    suspend fun prepareWorkout(): Boolean {
        return try {
            _activeWorkout.value = repository.startTodayWorkout(_currentDate.value)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            _events.emit(UiEvent.Message(failure.safeMessage()))
            false
        }
    }

    fun restoreWorkout(sessionId: String) = launchAction { _activeWorkout.value = repository.launchForSession(sessionId) }

    fun updateSet(set: WorkoutSetEntity, weight: Double, reps: Int, complete: Boolean) = viewModelScope.launch {
        runCatching { repository.updateSet(set, weight, reps, complete) }
            .onSuccess { if (it) _events.emit(UiEvent.PersonalRecord) }
            .onFailure { _events.emit(UiEvent.Message(it.safeMessage())) }
    }

    fun completeWorkout(onComplete: () -> Unit) = viewModelScope.launch {
        val launch = _activeWorkout.value ?: return@launch
        runCatching { repository.completeWorkout(launch) }
            .onSuccess {
                _activeWorkout.value = null
                onComplete()
                _events.emit(UiEvent.QuestComplete(launch.template.rewardXp))
                runCatching { com.ascend.app.core.notifications.ReminderWorker.finished(getApplication(), launch) }
            }
            .onFailure { _events.emit(UiEvent.Message(it.safeMessage())) }
    }

    fun addWorkoutExercise(input: NewExerciseInput) = viewModelScope.launch {
        val launch = _activeWorkout.value ?: return@launch
        runCatching {
            repository.addWorkoutExercise(launch, input.name, input.sets, input.minReps, input.maxReps)
            _activeWorkout.value = repository.launchForSession(launch.session.id)
        }.onFailure { _events.emit(UiEvent.Message(it.safeMessage())) }
    }

    fun removeWorkoutExercise(detail: WorkoutExerciseDetail) = viewModelScope.launch {
        val launch = _activeWorkout.value ?: return@launch
        runCatching {
            repository.removeWorkoutExercise(launch, detail)
            _activeWorkout.value = repository.launchForSession(launch.session.id)
        }.onFailure { _events.emit(UiEvent.Message(it.safeMessage())) }
    }

    fun addWater(amount: Int) = launchAction { repository.addWater(amount, _currentDate.value); _events.emit(UiEvent.Message("+$amount ml recorded")) }
    fun toggleHabit(habit: HabitEntity, complete: Boolean) = launchAction { repository.setHabitCompletion(habit, complete, habit.target, _currentDate.value) }
    fun toggleCustomQuest(quest: QuestEntity, complete: Boolean) = launchAction { repository.setCustomQuestCompletion(quest, complete, _currentDate.value) }
    fun createHabit(input: NewHabitInput) = launchAction { repository.createHabit(input.name, input.type, input.target, input.unit, input.difficulty, input.frequency) }
    fun createAndLogFood(input: NewFoodInput) = launchAction {
        repository.createFoodAndLog(
            input.name, input.servingQuantity, input.servingUnit, input.calories,
            input.protein, input.carbs, input.fat, input.servings, input.meal, _currentDate.value,
            input.barcode, input.fiber, input.sugar, input.saturatedFat, input.sodiumMg,
        )
    }
    fun logFood(food: FoodEntity, servings: Double, meal: MealType) = launchAction { repository.logFood(food.id, servings, meal, _currentDate.value) }
    fun deleteFoodLog(log: FoodLogEntity) = launchAction { repository.deleteFoodLog(log) }
    fun copyPreviousMeal(meal: MealType) = launchAction { repository.copyMeal(_currentDate.value.minusDays(1), meal, _currentDate.value); _events.emit(UiEvent.Message("Previous ${meal.name.lowercase()} copied")) }
    fun saveMeal(name: String, logs: List<FoodLogWithFood>) = launchAction { repository.saveMeal(name, logs); _events.emit(UiEvent.Message("Meal saved")) }
    fun logSavedMeal(mealId: String, meal: MealType) = launchAction { repository.logSavedMeal(mealId, meal, _currentDate.value); _events.emit(UiEvent.Message("Saved meal added")) }
    fun logWeight(weight: Double, note: String) = launchAction { repository.addWeight(weight, _currentDate.value, note); _events.emit(UiEvent.Message("Weight recorded • +15 XP")) }
    fun updateTargets(calories: Int, protein: Int, carbs: Int, fat: Int, water: Int) = launchAction { repository.updateNutritionTargets(calories, protein, carbs, fat, water) }
    fun sendSystemMessage(message: String, tone: SystemTone) {
        if (_systemThinking.value || _trainingBusy.value || message.isBlank()) return
        _systemThinking.value = true
        viewModelScope.launch {
            try {
                repository.sendSystemMessage(message, tone, _currentDate.value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _events.emit(UiEvent.Message(failure.safeMessage()))
            } finally {
                _systemThinking.value = false
            }
        }
    }
    fun clearSystemMessages() = launchAction { if (!_systemThinking.value) repository.clearSystemMessages() }

    fun updateNotification(category: String, enabled: Boolean) = launchAction {
        repository.updateNotification(category, enabled)
    }
    fun setEveningHour(hour: Int) = launchAction { repository.preferences.setEveningHour(hour) }
    fun setAvatar(choice: Int) = launchAction { repository.preferences.setAvatar(choice) }
    fun updateMealSections(sections: Set<String>) = launchAction { repository.preferences.setMealSections(sections) }
    fun updateProfileImage(path: String?) = launchAction { repository.preferences.setProfileImage(path) }
    val health = HealthSession(AndroidHealthGateway(application))
    fun noteHealthRequest(metrics: Set<HealthMetric>) = launchAction { repository.preferences.noteHealthRequest(metrics) }
    fun setStepGoal(goal: Int) = launchAction { repository.preferences.setStepGoal(goal) }

    private fun launchAction(fallback: String = "Unable to complete action", action: suspend () -> Unit) = viewModelScope.launch {
        runCatching { action() }.onFailure { _events.emit(UiEvent.Message(it.message?.takeIf(String::isNotBlank) ?: fallback)) }
    }

    private fun Throwable.safeMessage() = message?.takeIf { it.isNotBlank() } ?: "Unable to complete action"

    class Factory(private val application: AscendApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AscendViewModel(application, application.repository) as T
    }
}
