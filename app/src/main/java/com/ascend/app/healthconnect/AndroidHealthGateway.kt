package com.ascend.app.healthconnect

import android.content.Context
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Period

internal val HealthMetric.readPermission: String get() = HealthPermission.getReadPermission(
    when (this) {
        HealthMetric.STEPS -> StepsRecord::class
        HealthMetric.DISTANCE -> DistanceRecord::class
        HealthMetric.ACTIVE -> ActiveCaloriesBurnedRecord::class
        HealthMetric.EXERCISE -> ExerciseSessionRecord::class
        HealthMetric.FLOORS -> FloorsClimbedRecord::class
        HealthMetric.SLEEP -> SleepSessionRecord::class
        HealthMetric.HEART -> HeartRateRecord::class
        HealthMetric.RESTING -> RestingHeartRateRecord::class
        HealthMetric.WEIGHT -> WeightRecord::class
    }
)

internal val HealthMetric.aggregateKey: AggregateMetric<*> get() = when (this) {
    HealthMetric.STEPS -> StepsRecord.COUNT_TOTAL
    HealthMetric.DISTANCE -> DistanceRecord.DISTANCE_TOTAL
    HealthMetric.ACTIVE -> ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
    HealthMetric.EXERCISE -> ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
    HealthMetric.FLOORS -> FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL
    HealthMetric.SLEEP -> SleepSessionRecord.SLEEP_DURATION_TOTAL
    HealthMetric.HEART -> HeartRateRecord.BPM_AVG
    HealthMetric.RESTING -> RestingHeartRateRecord.BPM_AVG
    HealthMetric.WEIGHT -> WeightRecord.WEIGHT_AVG
}

internal fun AggregationResult.amount(metric: HealthMetric): Double? = when (metric) {
    HealthMetric.STEPS -> get(StepsRecord.COUNT_TOTAL)?.toDouble()
    HealthMetric.DISTANCE -> get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers
    HealthMetric.ACTIVE -> get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories
    HealthMetric.EXERCISE -> get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMillis()?.div(60_000.0)
    HealthMetric.FLOORS -> get(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
    HealthMetric.SLEEP -> get(SleepSessionRecord.SLEEP_DURATION_TOTAL)?.toMillis()?.div(60_000.0)
    HealthMetric.HEART -> get(HeartRateRecord.BPM_AVG)?.toDouble()
    HealthMetric.RESTING -> get(RestingHeartRateRecord.BPM_AVG)?.toDouble()
    HealthMetric.WEIGHT -> get(WeightRecord.WEIGHT_AVG)?.inKilograms
}

internal fun supportsPhoneSteps() = Build.VERSION.SDK_INT >= 34 &&
    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= 20

class AndroidHealthGateway(context: Context) : HealthConnectGateway {
    private val app = context.applicationContext
    private val client by lazy { HealthConnectClient.getOrCreate(app) }

    override fun provider() = when (HealthConnectClient.getSdkStatus(app)) {
        HealthConnectClient.SDK_AVAILABLE -> Provider.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Provider.INSTALL
        else -> Provider.UNAVAILABLE
    }

    override suspend fun grants(): Set<HealthMetric> {
        val permissions = client.permissionController.getGrantedPermissions()
        return HealthMetric.entries.filterTo(linkedSetOf()) { it.readPermission in permissions }
    }

    override suspend fun aggregate(metrics: Set<HealthMetric>, window: HealthWindow): HealthReadings {
        // Period + civil boundaries preserve 23/25-hour days. Never query each source and add their totals.
        val buckets = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = metrics.mapTo(mutableSetOf()) { it.aggregateKey },
                timeRangeFilter = TimeRangeFilter.between(window.first, window.end),
                timeRangeSlicer = Period.ofDays(1),
            )
        )
        return metrics.associateWith { metric ->
            buildMap {
                buckets.forEach { bucket ->
                    val day = bucket.startTime.toLocalDate()
                    bucket.result.amount(metric)?.let { put(day, it) }
                }
            }
        }
    }
}
