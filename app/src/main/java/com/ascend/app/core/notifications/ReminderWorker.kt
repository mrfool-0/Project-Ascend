package com.ascend.app.core.notifications

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ascend.app.AscendApplication
import com.ascend.app.MainActivity
import com.ascend.app.R
import com.ascend.app.domain.QuestStatus
import com.ascend.app.focus.FocusControl
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = delivery.withLock { checkDue() }

    private suspend fun checkDue(): Result {
        val app = applicationContext as AscendApplication
        val preferences = app.preferences.values.first()
        if (!preferences.onboardingComplete) return Result.success()
        val now = LocalDateTime.now()
        val unlocked = app.getSystemService(PowerManager::class.java).isInteractive &&
            !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (unlocked && now.hour in 5..22) FocusControl.review(app, now.toLocalDate())
        if (!canNotify(app) || now.hour < 5) return Result.success()
        val date = now.toLocalDate()
        val ledger = app.getSharedPreferences("ascend_reminder_delivery", Context.MODE_PRIVATE)
        if (now.hour < 12 && preferences.morningNotifications && !unlocked &&
            ledger.getString("morning", null) != date.toString()) return Result.success()
        val possible = ReminderPolicy.possibleKeys(preferences, now.hour, unlocked)
        if (possible.all { ledger.getString(it, null) == date.toString() }) return Result.success()
        val state = app.repository.dashboard(date).first()
        val player = state.profile ?: return Result.success()
        val today = app.repository.training.day(date)
        val recovery = today.template?.isRecovery == true
        val slots = ReminderPolicy.due(preferences, now.hour, unlocked, player.trainingTime, today.completed,
            recovery, state.trainingPaused, state.waterMl >= (state.target?.waterMl ?: Int.MAX_VALUE))
        val mission = when {
            state.trainingPaused -> "Training paused. Review your plan and choose a habit for today."
            today.completed -> "Today's session is clear. Check the remaining quests."
            recovery -> "Here’s your special quest for the day · ${today.template?.name}. Keep today light."
            else -> "Here’s your quest for the day · ${today.template?.name ?: "Review your plan"}"
        }
        for (slot in slots) {
            val (title, body) = when (slot.category) {
                "morning" -> "Good morning, ${player.displayName}" to mission
                "workout" -> (if (recovery) "Special quest" else "Training window") to mission
                "nutrition" -> "Fuel check" to "Review your food log and protein progress."
                "water" -> "Water break" to "Time for a drink? Tap to log your water."
                "walk" -> "Movement break" to "If it feels right, take a short walk away from your screen."
                else -> {
                    val remaining = QuestStatus.pending(state, app.repository.quests().first(), date)
                    if (remaining.isEmpty()) "Day cleared" to "All daily quests complete. Time to wind down."
                    else "Before bed · ${remaining.size} open" to remaining.take(6).joinToString("\n") { "• $it" }
                }
            }
            if (send(app, slot, date.toString(), title, body)) break
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "ascend_reminders"
        private val delivery = Mutex()
        private val gate = Mutex()
        private fun canNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

        suspend fun finished(app: AscendApplication, launch: com.ascend.app.WorkoutLaunch) {
            if (!app.preferences.values.first().workoutNotifications || !canNotify(app)) return
            send(app, ReminderSlot("finished"), launch.session.id,
                if (launch.template.isRecovery) "Recovery complete" else "Quest complete",
                "${launch.template.name} · +${launch.template.rewardXp} XP. Review your progress.")
        }

        private suspend fun send(app: AscendApplication, slot: ReminderSlot, stamp: String, title: String, text: String) = gate.withLock {
            val category = slot.category
            val sent = app.getSharedPreferences("ascend_reminder_delivery", Context.MODE_PRIVATE)
            if (sent.getString(slot.key, null) == stamp) return@withLock false
            val now = LocalDateTime.now()
            val morningAt = sent.getString("morningAt", null)?.let(LocalDateTime::parse)
            if (category == "workout" && morningAt?.toLocalDate() == now.toLocalDate() && morningAt.plusHours(1) > now)
                return@withLock false
            val destination = when (category) {
                "nutrition", "water" -> "nutrition"
                "workout" -> "training"
                "finished" -> "progress"
                else -> "quests"
            }
            val manager = app.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "ASCEND reminders", NotificationManager.IMPORTANCE_DEFAULT))
            val notification = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_system_notification)
                .setContentTitle(title).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(NotificationCompat.Builder(app, CHANNEL_ID).setSmallIcon(R.drawable.ic_system_notification)
                    .setContentTitle("ASCEND").setContentText("Review your quests.").build())
                .setContentIntent(PendingIntent.getActivity(app, category.hashCode(),
                    Intent(app, MainActivity::class.java).putExtra("ascend_destination", destination)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build()
            if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                return@withLock false
            manager.notify(category.hashCode(), notification)
            sent.edit {
                putString(slot.key, stamp)
                if (category == "morning") putString("morningAt", now.toString())
            }
            true
        }
    }
}

class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_USER_PRESENT || intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val now = LocalDateTime.now()
            val sent = context.getSharedPreferences("ascend_reminder_delivery", Context.MODE_PRIVATE)
            val focus = FocusControl.prefs(context)
            val today = now.toLocalDate().toString()
            if (now.hour in 5..11 && sent.getString("morning", null) != today ||
                focus.getBoolean("auto", false) && focus.getString("checked", null) != today)
                ReminderScheduler.check(context)
        }
    }
}

object ReminderScheduler {
    fun install(context: Context) {
        val manager = WorkManager.getInstance(context)
        // Remove pre-1.13 fixed-time jobs on upgrade.
        for (category in listOf("morning", "workout", "nutrition", "evening"))
            manager.cancelUniqueWork("ascend_reminder_$category")
        manager.enqueueUniquePeriodicWork("ascend_clock", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES).build())
        check(context)
    }

    fun check(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("ascend_wake", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }
}
