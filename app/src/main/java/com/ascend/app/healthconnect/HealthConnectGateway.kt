package com.ascend.app.healthconnect

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

object StepGoal {
    const val DEFAULT = 10_000
    val RANGE = 100..100_000
}

enum class HealthMetric(val title: String, val unit: String, val explanation: String) {
    STEPS("Steps", "steps", "Daily steps from Health Connect. Change source priority there if a phone and watch disagree."),
    DISTANCE("Distance", "km", "Distance reported by your sources. ASCEND never estimates it from steps."),
    ACTIVE("Active energy", "kcal", "Energy from activity only. Total energy also includes resting energy. This does not change your food budget."),
    EXERCISE("Exercise", "min", "Time in exercise sessions recorded by connected sources. ASCEND workouts stay in Progress and are never added here."),
    FLOORS("Floors climbed", "floors", "Daily floors reported by compatible trackers."),
    SLEEP("Sleep", "min", "Sleep duration within each calendar day. Overnight sleep is split at midnight, so it can differ from a night summary."),
    HEART("Heart rate", "bpm", "Daily average of available heart rate samples, not a live pulse."),
    RESTING("Resting HR", "bpm", "Daily average of resting heart rate records. Separate from the all-day average."),
    WEIGHT("Weight", "kg", "Daily average in Health Connect. Weigh-ins logged manually in ASCEND stay in Progress and are never merged here."),
}

enum class Provider { AVAILABLE, INSTALL, UNAVAILABLE }
enum class HealthStatus { CHECKING, UNSUPPORTED, INSTALL, NOT_GRANTED, CONNECTED, ERROR }

data class HealthWindow(val now: ZonedDateTime) {
    val today: LocalDate = now.toLocalDate()
    val first: LocalDateTime = today.minusDays(29).atStartOfDay()
    val end: LocalDateTime = now.toLocalDateTime().truncatedTo(ChronoUnit.MILLIS)
    fun contains(day: LocalDate) = day in first.toLocalDate()..today && day.atStartOfDay() < end
}

typealias DailyReadings = Map<LocalDate, Double>
typealias HealthReadings = Map<HealthMetric, DailyReadings>

data class HealthState(
    val status: HealthStatus = HealthStatus.CHECKING,
    val granted: Set<HealthMetric> = emptySet(),
    val failed: Set<HealthMetric> = emptySet(),
    val records: HealthReadings = emptyMap(),
    val lastSync: ZonedDateTime? = null,
    val refreshing: Boolean = false,
) {
    fun today(metric: HealthMetric): Double? = lastSync?.let { records[metric]?.get(it.toLocalDate()) }
}

data class HealthDay(val date: LocalDate, val amount: Double?)
fun DailyReadings.history(today: LocalDate, count: Int): List<HealthDay> =
    (count - 1 downTo 0).map { offset -> today.minusDays(offset.toLong()).let { HealthDay(it, get(it)) } }

// Compare complete weeks only. A missing or partial day must never count as zero.
fun DailyReadings.weekChange(today: LocalDate): Double? {
    val values = (1..14).map { get(today.minusDays(it.toLong())) ?: return null }
    return values.take(7).average() - values.drop(7).average()
}

interface HealthConnectGateway {
    fun provider(): Provider
    suspend fun grants(): Set<HealthMetric>
    suspend fun aggregate(metrics: Set<HealthMetric>, window: HealthWindow): HealthReadings
}

/** No database, server or account dependency. Each refresh replaces the entire visible window. */
class HealthSession(
    private val gateway: HealthConnectGateway,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now(ZoneId.systemDefault()) },
) {
    private val requests = MutableStateFlow(0L)
    private val _state = MutableStateFlow(HealthState())
    val state = _state.asStateFlow()

    fun refresh() = requests.update { it + 1 }

    // Owned by repeatOnLifecycle(RESUMED). Drop readings as soon as the app leaves the foreground.
    suspend fun follow(): Unit = coroutineScope {
        val ticker = launch {
            var last = clock()
            while (true) {
                delay(30_000)
                val now = clock()
                if (now.toLocalDate() != last.toLocalDate() || last.zone != now.zone || last.offset != now.offset ||
                    now.isBefore(last) || !now.isBefore(last.plusMinutes(5))) {
                    last = now
                    refresh()
                }
            }
        }
        try {
            requests.collectLatest {
                val before = state.value
                val now = clock()
                val sameDay = before.lastSync?.let { it.toLocalDate() == now.toLocalDate() && it.zone == now.zone } == true
                _state.value = if (sameDay && before.status == HealthStatus.CONNECTED) before.copy(refreshing = true)
                    else HealthState(refreshing = true)
                val fresh = try {
                    withTimeoutOrNull(15_000) { read(HealthWindow(now)) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) { null }
                currentCoroutineContext().ensureActive()
                _state.value = if (fresh == null || fresh.status == HealthStatus.ERROR) {
                    HealthState(HealthStatus.ERROR, lastSync = before.lastSync)
                } else fresh
            }
        } finally {
            ticker.cancel()
            _state.value = HealthState()
        }
    }

    internal suspend fun read(window: HealthWindow): HealthState {
        when (gateway.provider()) {
            Provider.UNAVAILABLE -> return HealthState(HealthStatus.UNSUPPORTED)
            Provider.INSTALL -> return HealthState(HealthStatus.INSTALL)
            Provider.AVAILABLE -> Unit
        }
        var allowed = gateway.grants()
        if (allowed.isEmpty()) return HealthState(HealthStatus.NOT_GRANTED)
        val records = try {
            gateway.aggregate(allowed, window)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (security: SecurityException) {
            // If one grant was withdrawn while the binder call was running, retry only the remaining grants once.
            val remaining = allowed.intersect(gateway.grants())
            if (remaining.isEmpty()) return HealthState(HealthStatus.NOT_GRANTED)
            if (remaining == allowed) return HealthState(HealthStatus.ERROR)
            allowed = remaining
            gateway.aggregate(remaining, window)
        } catch (_: IllegalArgumentException) {
            // A provider may reject one metric. Isolate it without multiplying requests on network/IPC failures.
            if (allowed.size == 1) return HealthState(HealthStatus.ERROR)
            buildMap {
                for (metric in allowed) {
                    try {
                        putAll(gateway.aggregate(setOf(metric), window))
                    } catch (_: IllegalArgumentException) { /* mark missing key unavailable */ }
                }
            }
        }
        val stillAllowed = allowed.intersect(gateway.grants())
        if (stillAllowed.isEmpty()) return HealthState(HealthStatus.NOT_GRANTED)
        val visible = records.filterKeys { it in stillAllowed }.mapValues { (_, days) ->
            days.filter { (date, value) -> window.contains(date) && value.isFinite() && value >= 0 }
        }
        if (visible.isEmpty()) return HealthState(HealthStatus.ERROR)
        return HealthState(HealthStatus.CONNECTED, stillAllowed, stillAllowed - visible.keys, visible, window.now)
    }
}
