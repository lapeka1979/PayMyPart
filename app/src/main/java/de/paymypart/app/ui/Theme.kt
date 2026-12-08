package de.paymypart.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Feste Farben der Personen (gut unterscheidbar, weiße Schrift lesbar). */
val PersonColors = listOf(
    Color(0xFF2563EB), Color(0xFFC2410C), Color(0xFF7C3AED), Color(0xFF047857),
    Color(0xFFBE185D), Color(0xFF0E7490), Color(0xFFB45309), Color(0xFF4338CA),
)

fun personColor(index: Int) = PersonColors[((index % PersonColors.size) + PersonColors.size) % PersonColors.size]

private val Light = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF134E4A),
    secondary = Color(0xFFEA580C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5), onSecondaryContainer = Color(0xFF9A3412),
    background = Color(0xFFF5F6F8), onBackground = Color(0xFF111827),
    surface = Color.White, onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFF1F3F5), onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerHighest = Color(0xFFE5E7EB),
    outline = Color(0xFFD1D5DB), outlineVariant = Color(0xFFE5E7EB),
    error = Color(0xFFB91C1C), errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF2DD4BF), onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF134E4A), onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFFFB923C), onSecondary = Color(0xFF431407),
    secondaryContainer = Color(0xFF7C2D12), onSecondaryContainer = Color(0xFFFFEDD5),
    background = Color(0xFF0B0F14), onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF151B23), onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF1F2731), onSurfaceVariant = Color(0xFFA1A9B5),
    surfaceContainerHighest = Color(0xFF2A333E),
    outline = Color(0xFF3A4450), outlineVariant = Color(0xFF2A333E),
    error = Color(0xFFF87171), errorContainer = Color(0xFF450A0A), onErrorContainer = Color(0xFFFECACA),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, lineHeight = 16.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PayMyPartTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}

/** Ampelfarben für Hinweise (Summe stimmt / prüfen / passt nicht). */
data class StatusColors(val container: Color, val content: Color)

object Status {
    private val dark @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val ok @Composable @ReadOnlyComposable get() =
        if (dark) StatusColors(Color(0xFF052E2B), Color(0xFF6EE7B7)) else StatusColors(Color(0xFFECFDF5), Color(0xFF065F46))
    val warn @Composable @ReadOnlyComposable get() =
        if (dark) StatusColors(Color(0xFF3B2A06), Color(0xFFFCD34D)) else StatusColors(Color(0xFFFFFBEB), Color(0xFF92400E))
    val bad @Composable @ReadOnlyComposable get() =
        if (dark) StatusColors(Color(0xFF450A0A), Color(0xFFFCA5A5)) else StatusColors(Color(0xFFFEF2F2), Color(0xFF991B1B))
}
