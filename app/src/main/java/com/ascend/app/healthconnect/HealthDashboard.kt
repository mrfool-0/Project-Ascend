package com.ascend.app.healthconnect

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ascend.app.R
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.*

internal fun number(amount: Double, decimals: Int = 0): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = decimals }.format(amount)

internal fun HealthMetric.format(amount: Double): String = when (this) {
    HealthMetric.SLEEP, HealthMetric.EXERCISE -> {
        val minutes = amount.roundToLong()
        when {
            minutes >= 60 -> "${minutes / 60} h ${minutes % 60} min"
            amount > 0 && minutes == 0L -> "<1 min"
            else -> "$minutes min"
        }
    }
    HealthMetric.DISTANCE -> if (amount in 0.000001..0.009999) "${number(amount * 1000)} m" else "${number(amount, 2)} km"
    HealthMetric.WEIGHT, HealthMetric.FLOORS -> "${number(amount, 1)} $unit"
    else -> "${number(amount)} $unit"
}

private val HealthMetric.sampled get() =
    this == HealthMetric.WEIGHT || this == HealthMetric.HEART || this == HealthMetric.RESTING

internal fun HealthMetric.changeText(change: Double): String {
    val amount = abs(change)
    if (amount < 1e-9) return "Unchanged"
    if (amount < .01) return "Change under 0.01 $unit"
    val value = if (amount >= 60 && (this == HealthMetric.EXERCISE || this == HealthMetric.SLEEP))
        format(amount) else "${number(amount, if (amount < 1 || this == HealthMetric.DISTANCE) 2 else 1)} $unit"
    return (if (change > 0) "+" else "−") + value
}

private val HealthMetric.color: Color get() = when (this) {
    HealthMetric.HEART, HealthMetric.RESTING -> EnergyCrimson
    HealthMetric.SLEEP, HealthMetric.WEIGHT -> EnergyViolet
    HealthMetric.ACTIVE -> EnergyAmber
    HealthMetric.EXERCISE, HealthMetric.FLOORS -> EnergyEmerald
    else -> EnergyCyan
}

private val HealthMetric.icon: ImageVector get() = when (this) {
    HealthMetric.STEPS -> Icons.AutoMirrored.Outlined.DirectionsWalk
    HealthMetric.DISTANCE -> Icons.Outlined.Route
    HealthMetric.ACTIVE -> Icons.Outlined.LocalFireDepartment
    HealthMetric.EXERCISE -> Icons.Outlined.FitnessCenter
    HealthMetric.FLOORS -> Icons.Outlined.Stairs
    HealthMetric.HEART -> Icons.Outlined.MonitorHeart
    HealthMetric.RESTING -> Icons.Outlined.FavoriteBorder
    HealthMetric.SLEEP -> Icons.Outlined.Bedtime
    HealthMetric.WEIGHT -> Icons.Outlined.MonitorWeight
}

@Composable
internal fun MiniDial(fraction: Float?) {
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Hairline, 135f, 270f, false, style = line)
            if (fraction != null) drawArc(if (fraction >= 1) EnergyEmerald else EnergyCyan, 135f,
                270f * fraction.coerceIn(0f, 1f), false, style = line)
        }
        Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, null, tint = EnergyCyan)
    }
}

@Composable
internal fun StepQuest(steps: Double?, goal: Int, editGoal: () -> Unit, history: () -> Unit) {
    val complete = steps != null && steps >= goal
    val accent = if (complete) EnergyEmerald else EnergyCyan
    val progress = steps?.div(goal)?.coerceIn(0.0, 1.0)?.toFloat()
    val shape = MaterialTheme.shapes.extraLarge
    Column(
        Modifier.fillMaxWidth().reveal().clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xff10243d), DeepSurface)))
            .border(1.dp, accent.copy(.24f), shape).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (complete) Icons.Outlined.MilitaryTech else Icons.AutoMirrored.Outlined.DirectionsWalk, null, tint = accent)
            Spacer(Modifier.width(8.dp))
            Text(if (complete) "QUEST CLEAR" else "DAILY QUEST", Modifier.weight(1f), color = accent, style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = editGoal) { Text("Edit goal") }
        }
        val largeType = LocalDensity.current.fontScale > 1.25f
        val summary = if (steps == null) "No step data today" else "${number(steps)} of ${number(goal.toDouble())} steps today"
        Box(
            Modifier.widthIn(max = 310.dp).fillMaxWidth().aspectRatio(1.18f)
                .clearAndSetSemantics {
                    contentDescription = summary
                    if (progress != null) progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                },
            contentAlignment = Alignment.Center,
        ) {
            Orbit(progress ?: 0f, accent)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_ascend_mark), null, Modifier.size(if (largeType) 72.dp else 48.dp))
                if (!largeType) {
                    Text(steps?.let { number(it) } ?: "—", style = MaterialTheme.typography.displayMedium)
                    Text("Steps today", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (largeType) Text(summary, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        val caption = when {
            steps == null -> "No readings today"
            complete -> "Goal reached"
            else -> "${number(goal - steps)} to go"
        }
        Text(caption, style = MaterialTheme.typography.titleLarge, color = accent)
        Text("Daily goal · ${number(goal.toDouble())} steps", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(Modifier.height(16.dp))
        SystemButton("Step history", history, Modifier.fillMaxWidth(), secondary = true)
    }
}

@Composable
private fun Orbit(progress: Float, accent: Color) {
    val motion = LocalMotionEnabled.current
    var revealed by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { revealed = true }
    val value by animateFloatAsState(if (revealed || !motion) progress else 0f,
        tween(if (motion) 650 else 0), label = "step dial")
    Canvas(Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height * .55f)
        val radius = size.width * .406f
        fun at(degrees: Float, distance: Float): Offset {
            val angle = degrees * PI / 180
            return center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * distance
        }
        fun arc(r: Float, stroke: Float, tint: Color, span: Float = 270f) {
            drawArc(tint, 135f, span, false, center - Offset(r, r), Size(2*r, 2*r), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        drawCircle(Brush.radialGradient(listOf(accent.copy(.12f), Color.Transparent), center, radius * 1.25f), radius * 1.25f, center)
        arc(radius * .82f, 1.dp.toPx(), accent.copy(.16f))
        arc(radius, 10.dp.toPx(), Color(0xff283c57))
        if (value > 0) {
            arc(radius, 20.dp.toPx(), accent.copy(.07f), 270f * value)
            drawArc(Brush.sweepGradient(listOf(accent, EnergyViolet, EnergyViolet, accent, accent), center),
                135f, 270f * value, false, center - Offset(radius, radius), Size(radius*2, radius*2),
                style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            val target = at(135f + 270f * value, radius)
            drawCircle(accent.copy(.16f), 13.dp.toPx(), target)
            drawCircle(Color.White, 4.dp.toPx(), target)
        }
        repeat(49) { i ->
            val a = 135f + i * 270f / 48
            drawLine(if (value > 0 && i <= value * 48) accent else TextTertiary.copy(.6f),
                at(a, radius * 1.09f), at(a, radius * if (i % 6 == 0) 1.2f else 1.135f),
                (if (i % 6 == 0) 2f else 1f).dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun MetricGrid(metrics: List<HealthMetric>, state: HealthState, select: (HealthMetric) -> Unit) {
    val date = state.lastSync?.toLocalDate() ?: return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth.value / (157 * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, minOf(4, metrics.size))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (group in metrics.chunked(columns)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    group.forEach { metric ->
                        val history = state.records.getValue(metric)
                        val reading = history[date]
                        val value = reading?.let { metric.format(it) } ?: "No data"
                        Surface(
                            onClick = { select(metric) }, shape = MaterialTheme.shapes.large, color = DeepSurface,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(metric.icon, null, tint = metric.color, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Outlined.ChevronRight, null, tint = TextTertiary, modifier = Modifier.size(18.dp))
                                }
                                Text(metric.title + if (metric.sampled) " · avg" else "", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                Text(value, style = MaterialTheme.typography.titleLarge)
                                DailyChart(history.history(date, 7), metric, compact = true)
                            }
                        }
                    }
                    repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun HealthDetails(metric: HealthMetric, data: DailyReadings, today: LocalDate, goal: Int, editGoal: () -> Unit) {
    var count by rememberSaveable(metric) { mutableIntStateOf(7) }
    val days = data.history(today, count)
    val known = days.mapNotNull { it.amount }
    val change = data.weekChange(today)
    val fmt = DateTimeFormatter.ofPattern("EEE, d MMM")
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(7, 30).forEachIndexed { index, length ->
                    SegmentedButton(count == length, { count = length }, SegmentedButtonDefaults.itemShape(index, 2)) { Text("$length days") }
                }
            }
        }
        item {
            AscendCard(Modifier.fillMaxWidth().reveal()) {
                Text("Daily average", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                Text(if (known.isEmpty()) "No data" else metric.format(known.average()), style = MaterialTheme.typography.headlineLarge)
                Text("${known.size} of $count days recorded · Today is partial", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(20.dp))
                if (known.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val range = if (metric.sampled) "Range · " + metric.format(known.min()) + " to " + metric.format(known.max())
                            else "Peak · " + metric.format(known.max())
                        Text(range, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = metric.color)
                        if (metric == HealthMetric.STEPS) Text("Goal · " + number(goal.toDouble()), style = MaterialTheme.typography.bodySmall, color = EnergyEmerald)
                    }
                    Spacer(Modifier.height(6.dp))
                    DailyChart(days, metric, compact = false, goal = if (metric == HealthMetric.STEPS) goal else null)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(days.first().date.format(fmt), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("Today", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    if (days.any { it.amount == null }) Text(if (metric.sampled) "Gaps mean no reading" else "Dots mean no reading", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                } else Text("No readings for this period. Try a longer range or check your sources.", color = TextSecondary)
                if (metric == HealthMetric.STEPS && known.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("${known.count { it >= goal }} days at or above ${number(goal.toDouble())} steps",
                        color = metric.color, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = editGoal) { Text("Edit goal") }
                }
                if (change != null) {
                    Spacer(Modifier.height(8.dp))
                    val trend = metric.changeText(change)
                    Text("$trend · Last 7 full days vs previous 7", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Text("Health Connect", style = MaterialTheme.typography.labelMedium, color = metric.color)
            Text(metric.explanation, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        item { SectionHeader("Daily history") }
        items(days.asReversed(), key = { it.date.toEpochDay() }) { day ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 5.dp)) {
                Text(if (day.date == today) "Today" else day.date.format(fmt), Modifier.weight(1f), color = TextSecondary)
                Text(day.amount?.let(metric::format) ?: "No data")
            }
            HorizontalDivider(color = Hairline)
        }
    }
}

@Composable
private fun DailyChart(days: List<HealthDay>, metric: HealthMetric, compact: Boolean, goal: Int? = null) {
    val values = days.mapNotNull { it.amount }
    val high = values.maxOrNull() ?: 0.0
    val low = values.minOrNull() ?: 0.0
    val peak = maxOf(high, goal?.toDouble() ?: 0.01)
    val label = "${metric.title}, ${days.size} days, ${days.count { it.amount != null }} with readings" +
        if (compact) "" else ". Peak ${metric.format(days.maxOf { it.amount ?: 0.0 })}. Daily values listed below."
    Canvas(Modifier.fillMaxWidth().height(if (compact) 26.dp else 144.dp).semantics { contentDescription = label }) {
        val slot = size.width / days.size
        val bottom = size.height - 4.dp.toPx()
        val height = bottom - 4.dp.toPx()
        if (!compact) repeat(4) { index ->
            val y = bottom - height * index / 3f
            drawLine(Hairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        // Rates and weight are samples. Never draw a line through days without data.
        if (metric.sampled && values.isNotEmpty()) {
            val scale = maxOf((high - low) * 1.2, if (metric == HealthMetric.WEIGHT) 1.0 else 10.0)
            val middle = (high + low) / 2
            var previous: Offset? = null
            days.forEachIndexed { i, day ->
                if (day.amount == null) {
                    previous = null
                } else {
                    val point = Offset((i + .5f) * slot, bottom - height * (.5 + (day.amount - middle) / scale).toFloat())
                    previous?.let { drawLine(metric.color.copy(.8f), it, point, (if (compact) 1.5f else 2.5f).dp.toPx(), StrokeCap.Round) }
                    val r = minOf(slot * .28f, (if (compact) 2.5f else 4f).dp.toPx())
                    if (i == days.lastIndex) drawCircle(metric.color.copy(.22f), 2 * r, point)
                    drawCircle(metric.color, r, point)
                    previous = point
                }
            }
            return@Canvas
        }
        days.forEachIndexed { i, day ->
            val x = (i + .5f) * slot
            val amount = day.amount
            if (amount == null) drawCircle(TextTertiary, minOf(slot / 4, 1.6.dp.toPx()), Offset(x, bottom))
            else {
                val h = maxOf(2.dp.toPx(), height * (amount / peak).toFloat())
                val width = minOf(slot * .62f, (if (compact) 7 else 26).dp.toPx())
                drawRoundRect(if (i == days.lastIndex) metric.color else metric.color.copy(.66f),
                    Offset(x - width / 2, bottom - h), Size(width, h),
                    androidx.compose.ui.geometry.CornerRadius(minOf(width / 3, h / 2)))
            }
        }
        if (goal != null) {
            val y = bottom - height * (goal / peak).toFloat()
            drawLine(EnergyEmerald, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
    }
}
