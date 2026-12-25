package com.ascend.app

import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ascend.app.healthconnect.*
import com.ascend.app.healthconnect.HealthMetric.*
import com.ascend.app.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

class HealthDashboardTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = ZonedDateTime.parse("2026-06-22T14:12:00+05:30[Asia/Kolkata]")
    private val today = now.toLocalDate()
    private val values = mapOf(STEPS to 7428.0, DISTANCE to 5.65, ACTIVE to 420.0,
        EXERCISE to 45.0, FLOORS to 14.0, SLEEP to 440.0, HEART to 78.0, RESTING to 58.0, WEIGHT to 72.5)
    private val sample = HealthState(
        status = HealthStatus.CONNECTED, granted = values.keys, lastSync = now,
        records = values.mapValues { (metric, amount) ->
            (0L..29L).filter { it != 9L && it != 24L }.associate { day ->
                today.minusDays(day) to if (day == 0L) amount else when (metric) {
                    STEPS -> 2600.0 + day * 5239 % 9400
                    WEIGHT -> amount + day * .05
                    else -> amount * (.7 + (day * 7 % 10) / 20.0)
                }
            }
        }
    )
    private var health by mutableStateOf(sample)
    private var goal by mutableIntStateOf(StepGoal.DEFAULT)
    private var picked = emptySet<HealthMetric>()
    private var refreshed = 0
    private var managed = 0

    private fun show(asked: Set<HealthMetric> = emptySet(), large: Boolean = false) {
        ui.setContent {
            AscendTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalMotionEnabled provides false,
                    LocalDensity provides if (large) Density(density.density, 1.5f) else density) {
                    Column(if (large) Modifier.width(320.dp) else Modifier.fillMaxSize()) {
                        Text("SYNTHETIC TEST DATA", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = EnergyAmber)
                        HealthScreen(health, asked, goal, {}, { refreshed++ }, { picked = it },
                            { managed++ }, {}, {}, { goal = it })
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        val directory = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        File(directory, "health-$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun manifestHasOnlyTheReadTypesShownByThePicker() {
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().filter { it.startsWith("android.permission.health.") }.toSet()
        assertEquals(HealthMetric.entries.map { it.readPermission }.toSet(), permissions)
        assertEquals(9, permissions.size)
        assertTrue(permissions.all { it.startsWith("android.permission.health.READ_") })
        assertEquals(9, HealthMetric.entries.map { it.aggregateKey }.toSet().size)
    }

    @Test fun explicitConsentOnlyAndRevocationClearsTheDial() {
        health = HealthState(HealthStatus.NOT_GRANTED)
        show()
        ui.onNodeWithText("Choose metrics").performClick()
        ui.onNodeWithText("Steps").assertIsOn()
        ui.onNodeWithText("Distance").assertIsOff().performClick()
        ui.onNodeWithText("Continue").performClick()
        ui.runOnIdle {
            assertEquals(setOf(STEPS, DISTANCE), picked)
            health = sample
        }
        ui.onNodeWithText("Step history").assertIsDisplayed()
        ui.onNodeWithContentDescription("Refresh health data").performClick()
        ui.runOnIdle { assertEquals(1, refreshed); health = HealthState(HealthStatus.NOT_GRANTED) }
        ui.onNodeWithText("Step history").assertDoesNotExist()
        ui.onNodeWithText("Manage permissions").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(1, managed) }
    }

    @Test fun accessibilityHistoryAndGoalGuard() {
        show()
        ui.onNodeWithContentDescription("${number(7428.0)} of ${number(10000.0)} steps today").assertIsDisplayed()
        capture("dashboard")
        ui.onNodeWithText("Step history").performClick()
        ui.onNodeWithText("7 days").assertIsSelected()
        ui.onNodeWithText("30 days").performClick()
        ui.onNodeWithContentDescription("Steps, 30 days, 28 with readings", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Dots mean no reading").assertIsDisplayed()
        capture("trend")
        ui.onNodeWithText("Edit goal").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("0")
        ui.onNodeWithText("Save goal").assertIsNotEnabled()
        ui.onNode(hasSetTextAction()).performTextReplacement("7000")
        ui.onNodeWithText("Save goal").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Goal reached").assertIsDisplayed()
        capture("clear")
    }

    @Test fun missingDataPartialPermissionAndRecoveryStayExplicit() {
        health = HealthState(HealthStatus.CHECKING, refreshing = true)
        show(setOf(STEPS, WEIGHT))
        ui.onNodeWithText("Refreshing…").assertIsDisplayed()
        ui.runOnIdle { health = sample.copy(granted = setOf(STEPS), records = mapOf(STEPS to emptyMap())) }
        ui.onNodeWithText("Access not granted · Weight").assertIsDisplayed()
        ui.onNodeWithContentDescription("No step data today").assertIsDisplayed()
        ui.onNodeWithText("No data yet").performScrollTo().assertIsDisplayed()
        capture("empty")
        ui.runOnIdle { health = HealthState(HealthStatus.ERROR) }
        ui.onNodeWithText("Try again").performClick()
        ui.runOnIdle { assertEquals(1, refreshed); health = HealthState(HealthStatus.UNSUPPORTED) }
        ui.onNodeWithText("Health Connect unavailable").assertIsDisplayed()
        ui.runOnIdle { health = HealthState(HealthStatus.INSTALL) }
        ui.onNodeWithText("Open Google Play").assertIsDisplayed()
    }

    @Test fun returningFromDetailsPreservesDashboardPosition() {
        show()
        ui.onNodeWithText("Weight · avg").performScrollTo().performClick()
        ui.onNodeWithText("Range · ", substring = true).assertIsDisplayed()
        capture("weight")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Weight · avg").assertIsDisplayed()
    }

    @Test fun largeTextSupportsScrollingToSecondaryMetricsAndTheirDescriptions() {
        show(large = true)
        ui.onNodeWithText("Sleep").performScrollTo().performClick()
        ui.onNodeWithText(SLEEP.explanation).performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Weight · avg").performScrollTo().performClick()
        ui.onNodeWithText(WEIGHT.explanation).performScrollTo().assertIsDisplayed()
    }
}
