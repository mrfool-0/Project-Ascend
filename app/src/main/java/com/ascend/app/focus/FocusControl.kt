package com.ascend.app.focus

import android.accessibilityservice.AccessibilityService
import android.content.*
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.edit
import com.ascend.app.AscendApplication
import com.ascend.app.domain.QuestStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class FocusApp(val id: String, val label: String)
data class FocusState(
    val selected: Set<String>, val consent: Boolean, val automatic: Boolean,
    val manualEnd: Long, val penaltyEnd: Long, val misses: Int,
) {
    val until get() = maxOf(manualEnd, if (automatic) penaltyEnd else 0L)
    fun blocks(pkg: String, now: Long) = consent && pkg in selected && now < until
}

object FocusControl {
    private val reviewLock = Mutex()
    fun prefs(context: Context) = context.getSharedPreferences("focus_local", Context.MODE_PRIVATE)
    fun state(context: Context) = with(prefs(context)) {
        FocusState(getStringSet("apps", emptySet()).orEmpty().toSet(), getBoolean("consent", false),
            getBoolean("auto", false), getLong("manual", 0), getLong("penalty", 0), getInt("misses", 0))
    }
    private fun protectedApps(context: Context): Set<String> {
        val reserved = setOf(context.packageName, "android", "com.android.systemui", "com.android.settings",
                "com.android.phone", "com.android.emergency", "com.android.permissioncontroller",
                "com.google.android.permissioncontroller", context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
                Telephony.Sms.getDefaultSmsPackage(context)).filterNotNull().toSet()
        val pm = context.packageManager
        return reserved + listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), Intent(Settings.ACTION_SETTINGS),
            Intent(Intent.ACTION_DIAL), Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
            .flatMap { intent -> pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName } }
    }
    fun safe(context: Context, pkg: String) = pkg !in protectedApps(context)

    fun apps(context: Context): List<FocusApp> {
        val reserved = protectedApps(context)
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filterNot { it.activityInfo.packageName in reserved }
            .map { FocusApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
    }
    fun stop(context: Context) = prefs(context).edit { remove("manual"); remove("penalty") }
    fun automatic(context: Context, enabled: Boolean) = prefs(context).edit {
        putBoolean("auto", enabled)
        putString("checked", LocalDate.now().toString())
        remove("due")
        remove("observed")
        remove("trainingDue")
        remove("misses")
        remove("penalty")
    }
    fun missedMinutes(misses: Int, priorDays: Int) =
        if (misses == 0) 0 else 15 * (misses + priorDays).coerceIn(1, 4)

    fun misses(workoutDue: Boolean, workoutDone: Boolean, paused: Boolean, previousIds: Set<String>,
               unfinished: Collection<String>): Int {
        if (paused || !workoutDue) return 0
        return (if (workoutDone) 0 else 1) + unfinished.toSet().count { it in previousIds }
    }

    // Freeze eligible IDs during the day. A new quest can never count against yesterday.
    suspend fun review(app: AscendApplication, date: LocalDate) = reviewLock.withLock {
        val options = state(app)
        if (!options.automatic || !options.consent || options.selected.isEmpty() || !FocusService.connected) return@withLock
        val store = prefs(app)
        val last = store.getString("checked", "")
        val yesterday = date.minusDays(1)
        val quests = app.repository.quests().first()
        val today = app.repository.dashboard(date).first()
        if (today.profile == null) return@withLock
        val eligible = today.habits.map { it.id } + quests.filter {
            it.id.startsWith("custom_") && QuestStatus.isAvailable(it, today, date)
        }.map { it.id }
        var missed = 0
        val consecutive = last == yesterday.toString()
        if (consecutive && store.getString("observed", null) == last) {
            val earlier = app.repository.dashboard(yesterday).first()
            val session = app.repository.training.day(yesterday)
            val ids = store.getStringSet("due", emptySet()).orEmpty()
            val unfinished = earlier.habits.filterNot { it.id in earlier.habitCompletions }.map { it.id } +
                quests.filter { QuestStatus.isAvailable(it, earlier, yesterday) && it.id !in earlier.questCompletions }.map { it.id }
            missed = misses(session.template?.isRecovery == false && store.getBoolean("trainingDue", false),
                session.completed, earlier.trainingPaused || today.trainingPaused, ids, unfinished)
        }
        val trainingDue = app.repository.training.day(date).template?.isRecovery == false && !today.trainingPaused
        if (state(app) != options || !FocusService.connected) return@withLock
        store.edit {
            putString("observed", date.toString())
            putBoolean("trainingDue", trainingDue)
            putStringSet("due", eligible.toSet())
            if (last != date.toString()) {
                putString("checked", date.toString())
                val days = if (consecutive) options.misses else 0
                putInt("misses", if (missed == 0) 0 else (days + 1).coerceAtMost(3))
                if (missed > 0) putLong("penalty", System.currentTimeMillis() + missedMinutes(missed, days) * 60_000L)
            }
        }
    }
}

class FocusService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object { @Volatile var connected = false; private set }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { updateFilter() }

    override fun onServiceConnected() {
        connected = true
        FocusControl.prefs(this).registerOnSharedPreferenceChangeListener(this)
        updateFilter()
    }
    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) = updateFilter()

    private fun updateFilter() {
        handler.removeCallbacks(expire)
        val state = FocusControl.state(this)
        if (!state.consent) {
            disableSelf()
            return
        }
        val info = serviceInfo ?: return
        // Never pass an empty filter (Android would deliver every package).
        val remaining = state.until - System.currentTimeMillis()
        if (remaining > 0) handler.postDelayed(expire, remaining)
        info.packageNames = state.selected.takeIf { it.isNotEmpty() && remaining > 0 }
            ?.toTypedArray() ?: arrayOf(packageName)
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val state = FocusControl.state(this)
        if (state.blocks(pkg, System.currentTimeMillis()) && FocusControl.safe(this, pkg)) {
            if (performGlobalAction(GLOBAL_ACTION_HOME))
                Toast.makeText(this, "Focus active · End timer in ASCEND → Profile", Toast.LENGTH_SHORT).show()
        } else updateFilter()
    }

    override fun onInterrupt() = Unit
    override fun onDestroy() {
        connected = false
        handler.removeCallbacks(expire)
        FocusControl.prefs(this).unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }
}
