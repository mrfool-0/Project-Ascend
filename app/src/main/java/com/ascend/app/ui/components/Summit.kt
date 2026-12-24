package com.ascend.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.ascend.app.ui.theme.*

/** A small, original alpine panorama. The lit face and ridge mark the daily quest. */
@Composable
fun SummitPanel(modifier: Modifier = Modifier, complete: Boolean = false, muted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val motion = LocalMotionEnabled.current
    var shown by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (shown || !motion) 1f else 0f) }
    LaunchedEffect(motion) {
        if (!motion || shown) reveal.snapTo(1f)
        else {
            shown = true
            reveal.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
        }
    }
    val shape = MaterialTheme.shapes.extraLarge
    Box(modifier.clip(shape).background(DeepSurface).border(1.dp, Hairline, shape)) {
        Canvas(Modifier.fillMaxWidth().height(156.dp).graphicsLayer {
            alpha = .5f + .5f * reveal.value
            translationY = (1f - reveal.value) * 8.dp.toPx()
        }) {
            val w = size.width
            val h = size.height
            val ice = if (complete) EnergyEmerald else EnergyCyan
            fun polygon(color: Color, vararg points: Int) {
                val path = Path()
                path.moveTo(points[0] * w / 360, points[1] * h / 156)
                for (i in 2 until points.size step 2) path.lineTo(points[i] * w / 360, points[i+1] * h / 156)
                path.close()
                drawPath(path, color)
            }
            drawRect(Brush.horizontalGradient(listOf(DeepSurface, Color(0xff19264c), Color(0xff29376a))))
            val moon = Offset(.786f * w, .42f * h)
            drawCircle(ice.copy(.12f), 40.dp.toPx(), moon, style = Stroke(1.dp.toPx()))
            drawCircle(ice.copy(.20f), 30.dp.toPx(), moon, style = Stroke(1.dp.toPx()))
            drawCircle(ice, 21.dp.toPx(), moon)
            repeat(28) { i ->
                drawCircle(Color.White.copy(.5f), (if (i % 6 == 0) .9f else .45f).dp.toPx(),
                    Offset(w * (.40f + (i * 31 % 59) / 100f), h * ((i * 17 % 54 + 4) / 100f)))
            }
            polygon(Color(0xff4b6096), 70,156, 148,102, 168,89, 178,95, 205,70, 240,100, 272,78, 301,85, 344,52, 360,66, 360,156)
            polygon(Color(0xff344a7d), 110,156, 221,87, 240,96, 281,61, 322,90, 356,76, 360,77, 360,156)
            polygon(Color(0xff283964), 93,156, 183,106, 205,101, 227,78, 240,73, 258,49, 277,71, 283,72, 306,96, 321,102, 360,135, 360,156)
            polygon(Color(0xff7298ce), 158,129, 205,101, 227,78, 240,73, 258,49, 247,84, 224,95, 220,106)
            polygon(Color(0xffbdedff), 190,115, 227,78, 240,73, 258,49, 247,72, 244,70, 237,81, 229,82, 219,94, 216,92)
            polygon(ice.copy(.8f), 258,49, 277,71, 283,72, 304,94, 282,79, 277,80, 269,67, 269,73)
            polygon(Color(0xff486599), 223,106, 244,89, 258,65, 253,94, 242,98, 216,122)
            polygon(Color(0xff1c2b4d), 139,156, 248,104, 266,82, 275,98, 294,113, 316,120, 360,100, 360,156)
            polygon(Color(0xff16233e), 99,156, 169,133, 222,121, 244,127, 279,110, 293,110, 317,96, 331,95, 360,78, 360,156)
            drawRect(Brush.horizontalGradient(0f to DeepSurface, .35f to DeepSurface.copy(.93f), .7f to Color.Transparent))
            if (muted) drawRect(Brush.horizontalGradient(.38f to DeepSurface, .69f to DeepSurface.copy(.8f), 1f to DeepSurface.copy(.18f)))
            drawRect(Brush.verticalGradient(.55f to DeepSurface.copy(0f), 1f to DeepSurface))
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), content = content)
    }
}
