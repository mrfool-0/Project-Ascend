package com.ascend.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.ascend.app.R
import com.ascend.app.ui.theme.*

val LocalAvatar = staticCompositionLocalOf { 0 }
private val callsigns = listOf("Rift", "Forge", "Veil")
private val silhouettes = listOf("Lean runner", "Power boxer", "Athletic fighter")
private val accents = listOf(EnergyCyan, EnergyAmber, EnergyViolet)
val HudShape = CutCornerShape(topEnd = 22.dp, bottomStart = 14.dp)

@Composable
fun Portrait(index: Int, modifier: Modifier = Modifier, description: String? = null) {
    val sheet = ImageBitmap.imageResource(R.drawable.roster)
    Canvas(modifier.semantics { description?.let { contentDescription = it } }) {
        val third = sheet.width / 3
        val width = third - 6
        val height = (width * size.height / size.width).toInt().coerceIn(1, sheet.height)
        val cropWidth = (height * size.width / size.height).toInt().coerceIn(1, width)
        drawImage(sheet, IntOffset(index.coerceIn(0, 2) * third + (third - cropWidth) / 2, 0),
            IntSize(cropWidth, height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Medium)
    }
}

@Composable
fun AvatarSelector(index: Int, choose: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("Choose your avatar")
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            callsigns.forEachIndexed { i, name ->
                val tint = accents[i]
                val selected = index == i
                Box(Modifier.weight(1f).heightIn(max = 228.dp).aspectRatio(.62f).clip(AngularShape)
                    .selectable(selected, role = Role.RadioButton) { choose(i) }
                    .border(if (selected) 2.dp else 1.dp, if (selected) tint else Hairline, AngularShape)) {
                    Portrait(i, Modifier.matchParentSize(), silhouettes[i])
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Transparent,
                        .5f to Color.Transparent, 1f to Void.copy(.98f))))
                    Text(name.uppercase(), Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                        style = MaterialTheme.typography.headlineMedium, color = if (selected) tint else TextPrimary)
                    if (selected) Box(Modifier.align(Alignment.BottomCenter).width(32.dp).height(4.dp).background(tint))
                }
            }
        }
        Text("${silhouettes[index]}  /  Cosmetic only. Change anytime in Profile.", color = TextSecondary,
            style = MaterialTheme.typography.bodySmall)
    }
}

/** Content sizes the panel, art sits behind it and leaves the left edge clear for text. */
@Composable
fun QuestFrame(modifier: Modifier = Modifier, avatar: Int? = null, accent: Color = EnergyCyan,
               content: @Composable ColumnScope.() -> Unit) {
    val motion = LocalMotionEnabled.current
    val line = Brush.linearGradient(listOf(accent, accent.copy(.22f), accent.copy(.65f)))
    Box(modifier.clip(HudShape).background(DeepSurface).border(1.dp, line, HudShape)) {
        if (avatar == null) Image(painterResource(R.drawable.gate), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.TopEnd)
        else Crossfade(avatar, modifier = Modifier.matchParentSize(), animationSpec = tween(if (motion) 260 else 0),
            label = "Player portrait") { choice ->
            Box(Modifier.fillMaxSize()) {
                Portrait(choice, Modifier.fillMaxHeight().fillMaxWidth(.54f).align(Alignment.TopEnd))
            }
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Void.copy(.94f), .4f to Void.copy(.84f), .73f to Color.Transparent))
            .background(Brush.verticalGradient(0f to Color.Transparent, .36f to Color.Transparent,
                .75f to DeepSurface.copy(.97f), 1f to DeepSurface)))
        Column(Modifier.fillMaxWidth().padding(18.dp), content = content)
        Canvas(Modifier.matchParentSize()) {
            val cut = 22.dp.toPx()
            drawLine(accent, Offset(size.width - cut, 0f), Offset(size.width, cut), 4.dp.toPx())
            drawLine(accent, Offset(0f, 0f), Offset(48.dp.toPx(), 0f), 4.dp.toPx())
            repeat(3) {
                val x = size.width - (20 + it * 7).dp.toPx()
                drawLine(accent.copy(1f - it * .25f), Offset(x, size.height), Offset(x + 5.dp.toPx(), size.height - 7.dp.toPx()), 3.dp.toPx())
            }
        }
    }
}
