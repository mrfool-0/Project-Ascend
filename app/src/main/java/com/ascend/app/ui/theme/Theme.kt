package com.ascend.app.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ascend.app.R

// Obsidian-first palette: high contrast where it matters, quiet everywhere else.
val Void = Color(0xFF050A14)
val DeepSurface = Color(0xFF0C1729)
val RaisedSurface = Color(0xFF112B47)
val GlassSurface = DeepSurface
val EnergyCyan = Color(0xFF63E6FF)
val EnergyViolet = Color(0xFFB0AEFF)
val EnergyEmerald = Color(0xFF6BE0BE)
val EnergyAmber = Color(0xFFFFCA7A)
val EnergyCrimson = Color(0xFFFF8793)
val TextPrimary = Color(0xFFF3F6FF)
val TextSecondary = Color(0xFFB6C3DA)
val TextTertiary = Color(0xFF93A3C0)
val Hairline = Color(0xFF233B57)

// Matching a weight does not configure the wght axis of a variable font.
private fun variableFamily(resource: Int) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(resource, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)
val DisplayFace = FontFamily(Font(R.font.barlow_display))
val Manrope = variableFamily(R.font.manrope_variable)
val SystemMono = variableFamily(R.font.jetbrains_mono_variable)

private val AscendColors = darkColorScheme(
    primary = EnergyCyan,
    onPrimary = Void,
    primaryContainer = RaisedSurface,
    onPrimaryContainer = EnergyCyan,
    secondary = EnergyCyan,
    onSecondary = Color(0xFF002B34),
    secondaryContainer = Color(0xFF233F56),
    onSecondaryContainer = EnergyCyan,
    tertiary = EnergyEmerald,
    background = Void,
    onBackground = TextPrimary,
    surface = DeepSurface,
    onSurface = TextPrimary,
    surfaceVariant = RaisedSurface,
    onSurfaceVariant = TextSecondary,
    outline = Color(0xFF435573),
    surfaceContainerLow = DeepSurface,
    surfaceContainerHigh = RaisedSurface,
    surfaceContainer = DeepSurface,
    surfaceContainerHighest = RaisedSurface,
    outlineVariant = Hairline.copy(alpha = .7f),
    error = EnergyCrimson,
)

private val AscendTypography = androidx.compose.material3.Typography(
    displayLarge = TextStyle(fontFamily = DisplayFace, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = DisplayFace, fontSize = 35.sp, lineHeight = 40.sp, letterSpacing = (-.8).sp),
    displaySmall = TextStyle(fontFamily = DisplayFace, fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-.5).sp),
    headlineLarge = TextStyle(fontFamily = DisplayFace, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-.35).sp),
    headlineMedium = TextStyle(fontFamily = DisplayFace, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-.2).sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-.1).sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = SystemMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontFamily = SystemMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
)

private val AscendShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = androidx.compose.foundation.shape.CutCornerShape(topEnd = 15.dp, bottomStart = 9.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AscendTheme(content: @Composable () -> Unit) {
    val motion = rememberSystemMotionEnabled()
    CompositionLocalProvider(LocalMotionEnabled provides motion) {
        MaterialTheme(
            colorScheme = AscendColors,
            typography = AscendTypography,
            shapes = AscendShapes,
        ) {
            Surface(Modifier.fillMaxSize(), color = Void, contentColor = TextPrimary, content = content)
        }
    }
}
