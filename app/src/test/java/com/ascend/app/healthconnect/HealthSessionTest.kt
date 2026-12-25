package com.ascend.app.healthconnect

import com.ascend.app.healthconnect.HealthMetric.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.*
import kotlin.test.*

class HealthSessionTest {
    private val now = ZonedDateTime.parse("2026-03-09T09:24:12-04:00[America/New_York]")
    private val today = now.toLocalDate()
    private val window = HealthWindow(now)
    private class Fake : HealthConnectGateway {
        var availability = Provider.AVAILABLE
        var access = setOf(STEPS)
        val queries = mutableListOf<Set<HealthMetric>>()
        var load: suspend (Set<HealthMetric>, HealthWindow) -> HealthReadings = { metrics, _ ->
            metrics.associateWith { emptyMap() }
        }
        override fun provider() = availability
        override suspend fun grants() = access
        override suspend fun aggregate(metrics: Set<HealthMetric>, window: HealthWindow): HealthReadings {
            queries += metrics
            return load(metrics, window)
        }
    }

    @Test fun noReadWithoutAnAvailableProviderAndRealGrants() = runBlocking {
        val source = Fake()
        val session = HealthSession(source)
        source.availability = Provider.UNAVAILABLE
        assertEquals(HealthStatus.UNSUPPORTED, session.read(window).status)
        source.availability = Provider.INSTALL
        assertEquals(HealthStatus.INSTALL, session.read(window).status)
        source.availability = Provider.AVAILABLE
        source.access = emptySet()
        assertEquals(HealthStatus.NOT_GRANTED, session.read(window).status)
        assertTrue(source.queries.isEmpty())
    }

    @Test fun oneAggregatePerWindowAndNeverSumTheSameDataAgain() = runBlocking {
        val source = Fake()
        source.access = setOf(STEPS, SLEEP, DISTANCE)
        source.load = { _, _ ->
            // Synthetic provider result with phone/watch overlap already resolved.
            mapOf(STEPS to mapOf(today to 7428.0), DISTANCE to mapOf(today to 5.65),
                SLEEP to mapOf(today.minusDays(1) to 420.0, today to 160.0),
                HEART to mapOf(today to 80.0))
        }
        val session = HealthSession(source)
        val first = session.read(window)
        assertEquals(listOf(source.access), source.queries)
        assertEquals(7428.0, first.today(STEPS))
        assertEquals(160.0, first.today(SLEEP))
        assertNull(first.today(HEART))
        assertEquals(first, session.read(window))
    }

    @Test fun noDataAndTrueZeroAreDifferentAndInvalidValuesStayOut() = runBlocking {
        val source = Fake()
        val session = HealthSession(source)
        val empty = session.read(window)
        assertEquals(HealthStatus.CONNECTED, empty.status)
        assertTrue(empty.records.getValue(STEPS).isEmpty())
        assertNull(empty.today(STEPS))
        source.load = { _, _ ->
            mapOf(STEPS to mapOf(today to 0.0, today.minusDays(1) to Double.NaN, today.minusDays(2) to -1.0,
                today.minusDays(29) to 123.0, today.minusDays(30) to 890.0, today.plusDays(1) to 222.0))
        }
        val fresh = session.read(window)
        assertEquals(0.0, fresh.today(STEPS))
        assertEquals(2, fresh.records.getValue(STEPS).size)
    }

    @Test fun permissionsWithdrawnDuringReadDiscardThoseValues() = runBlocking {
        val source = Fake()
        source.access = setOf(STEPS, WEIGHT)
        source.load = { _, _ ->
            source.access = setOf(STEPS)
            mapOf(STEPS to emptyMap(), WEIGHT to mapOf(today to 63.0))
        }
        val session = HealthSession(source)
        assertEquals(setOf(STEPS), session.read(window).records.keys)
        source.load = { _, _ -> source.access = emptySet(); throw SecurityException() }
        assertEquals(HealthStatus.NOT_GRANTED, session.read(window).status)
    }

    @Test fun oneUnsupportedMetricDoesNotDiscardSteps() = runBlocking {
        val source = Fake()
        source.access = setOf(STEPS, FLOORS)
        source.load = { metrics, _ ->
            require(FLOORS !in metrics)
            mapOf(STEPS to mapOf(today to 12.0))
        }
        val result = HealthSession(source).read(window)
        assertEquals(setOf(FLOORS), result.failed)
        assertEquals(12.0, result.today(STEPS))
    }

    @Test fun timeWindowUsesLocalCalendarIncludingBothDaylightTransitions() {
        for ((day, hours) in listOf("2026-03-09" to 23L, "2026-11-02" to 25L)) {
            val date = LocalDate.parse(day)
            val midnight = date.atStartOfDay(now.zone)
            val range = HealthWindow(midnight)
            assertEquals(date.minusDays(29).atStartOfDay(), range.first)
            assertEquals(date.atStartOfDay(), range.end)
            assertEquals(hours, Duration.between(midnight.minusDays(1), midnight).toHours())
            assertFalse(range.contains(date))
            assertTrue(HealthWindow(midnight.plusSeconds(1)).contains(date))
        }
        val moved = HealthWindow(now.withZoneSameInstant(ZoneId.of("Pacific/Kiritimati")))
        assertEquals(today.plusDays(1), moved.today)
        assertEquals(moved.today.minusDays(29), moved.first.toLocalDate())
    }

    @Test fun smallChangesNeverShowAsSignedZero() {
        assertEquals("Unchanged", HEART.changeText(0.0))
        assertEquals("Change under 0.01 kg", WEIGHT.changeText(-.002))
        assertEquals("+" + number(.14, 2) + " bpm", HEART.changeText(1.0 / 7))
        assertEquals("−" + number(.35, 2) + " kg", WEIGHT.changeText(-.35))
    }

    @Test fun trendIgnoresPartialTodayAndDoesNotInventMissingDays() {
        val full = (0L..29).associate { today.minusDays(it) to if (it == 0L) 1.0 else if (it <= 7) 100.0 else 80.0 }
        assertEquals(20.0, full.weekChange(today))
        val gap = full - today.minusDays(2)
        assertNull(gap.weekChange(today))
        assertEquals(30, gap.history(today, 30).size)
        assertNull(gap.history(today, 7)[4].amount)
        assertEquals(1.0, gap.history(today, 7).last().amount)
    }

    @Test fun retryReplacesStaleResultsAndForegroundExitPurgesReadings() = runBlocking {
        val source = Fake()
        var time = now
        source.load = { _, range -> mapOf(STEPS to mapOf(range.today to 8777.0)) }
        val session = HealthSession(source) { time }
        val active = launch { session.follow() }
        try {
            withTimeout(5000) {
                assertEquals(8777.0, session.state.first { it.status == HealthStatus.CONNECTED }.today(STEPS))
                source.load = { _, _ -> throw IOException("synthetic provider failure") }
                session.refresh()
                val failed = session.state.first { it.status == HealthStatus.ERROR }
                assertTrue(failed.records.isEmpty())
                assertEquals(now, failed.lastSync)
                time = now.plusDays(1)
                source.load = { _, range -> mapOf(STEPS to mapOf(range.today to 5.0)) }
                session.refresh()
                assertEquals(5.0, session.state.first { it.status == HealthStatus.CONNECTED }.today(STEPS))
            }
        } finally { active.cancelAndJoin() }
        assertEquals(HealthState(), session.state.value)
    }
}
