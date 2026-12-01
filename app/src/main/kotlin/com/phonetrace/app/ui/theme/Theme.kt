package com.phonetrace.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.phonetrace.app.data.ThemeMode
import com.phonetrace.core.analysis.Category

private val Dark = darkColorScheme(
    primary = Color(0xFF34B9A1),
    onPrimary = Color(0xFF00201A),
    primaryContainer = Color(0xFF14463E),
    onPrimaryContainer = Color(0xFFB4F1E2),
    secondary = Color(0xFF8FB7C2),
    background = Color(0xFF101820),
    onBackground = Color(0xFFE3EAED),
    surface = Color(0xFF101820),
    onSurface = Color(0xFFE3EAED),
    surfaceVariant = Color(0xFF1B2C34),
    onSurfaceVariant = Color(0xFFB8C7CD),
    surfaceContainer = Color(0xFF1B2C34),
    surfaceContainerHigh = Color(0xFF223843),
    surfaceContainerLow = Color(0xFF16242B),
    outline = Color(0xFF52666F),
    error = Color(0xFFFF8A80),
)

private val Light = lightColorScheme(
    primary = Color(0xFF136B5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F1E2),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF41636D),
    background = Color(0xFFF3F6F7),
    onBackground = Color(0xFF101820),
    surface = Color(0xFFF3F6F7),
    onSurface = Color(0xFF101820),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF3F4D53),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE6EDEF),
    surfaceContainerLow = Color(0xFFF8FAFB),
    outline = Color(0xFF8A9A9F),
)

data class CategoryStyle(val color: Color, val icon: ImageVector)

data class StatusPalette(val normal: Color, val uncertain: Color, val possible: Color, val review: Color)

private val DarkStatus = StatusPalette(Color(0xFF5CCB8A), Color(0xFF6CA8F0), Color(0xFFF2B451), Color(0xFFF06A62))
private val LightStatus = StatusPalette(Color(0xFF1E7A45), Color(0xFF2361B0), Color(0xFF9A5B00), Color(0xFFB3261E))

val LocalStatus = staticCompositionLocalOf { DarkStatus }

@Composable
fun categoryStyle(c: Category): CategoryStyle {
    val p = LocalStatus.current
    return when (c) {
        Category.NORMAL -> CategoryStyle(p.normal, Icons.Filled.CheckCircle)
        Category.UNCERTAIN -> CategoryStyle(p.uncertain, Icons.Filled.Info)
        Category.POSSIBLE_INTERACTION -> CategoryStyle(p.possible, Icons.Filled.Person)
        Category.REVIEW -> CategoryStyle(p.review, Icons.Filled.Warning)
    }
}

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    )
}

@Composable
fun PhoneTraceTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalStatus provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, content = content)
    }
}
