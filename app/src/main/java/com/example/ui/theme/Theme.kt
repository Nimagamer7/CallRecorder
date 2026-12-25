package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeMode

private val StudioDarkColorScheme = darkColorScheme(
    primary = AcousticTeal,
    onPrimary = OnAcousticTeal,
    primaryContainer = AcousticTealDark,
    onPrimaryContainer = AcousticTeal,
    secondary = VoipSky,
    onSecondary = Color(0xFF042230),
    secondaryContainer = VoipSkyContainer,
    onSecondaryContainer = VoipSky,
    tertiary = StudioAmber,
    onTertiary = Color(0xFF2B1A00),
    tertiaryContainer = StudioAmberContainer,
    onTertiaryContainer = StudioAmber,
    error = RecordCrimson,
    onError = OnRecordCrimson,
    errorContainer = RecordCrimsonContainer,
    onErrorContainer = Color(0xFFFFB4C1),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = GraphiteSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = SlateElevated,
    surfaceContainerHigh = SlateHighest,
    surfaceContainerHighest = Color(0xFF2B3949),
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant
)

private val DaylightLightColorScheme = lightColorScheme(
    primary = AcousticTealLight,
    onPrimary = Color.White,
    primaryContainer = AcousticTealLightContainer,
    onPrimaryContainer = OnAcousticTealLightContainer,
    secondary = VoipSkyLight,
    onSecondary = Color.White,
    secondaryContainer = VoipSkyLightContainer,
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = StudioAmberLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    error = RecordCrimsonLight,
    onError = Color.White,
    errorContainer = RecordCrimsonLightContainer,
    onErrorContainer = Color(0xFF881337),
    background = DaylightBg,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = DaylightElevated,
    surfaceContainerHigh = DaylightHighest,
    surfaceContainerHighest = Color(0xFFD1DBE6),
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineVariant
)

val SedaYarShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SedaYarTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (isDark) StudioDarkColorScheme else DaylightLightColorScheme,
        typography = SedaYarTypography,
        shapes = SedaYarShapes,
        content = content
    )
}
