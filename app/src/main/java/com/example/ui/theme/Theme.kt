package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val UniFilesDarkColorScheme = darkColorScheme(
    primary = ElectricBlueBright,
    onPrimary = Color.White,
    primaryContainer = ElectricBlueDarkContainer,
    onPrimaryContainer = Color(0xFFBFDBFE),
    secondary = SoftSilver,
    onSecondary = MidnightNavy,
    secondaryContainer = MidnightNavyElevated,
    onSecondaryContainer = SoftWhiteText,
    tertiary = Color(0xFF38BDF8),
    onTertiary = MidnightNavy,
    background = DeepCharcoal,
    onBackground = SoftWhiteText,
    surface = MidnightNavyPanel,
    onSurface = SoftWhiteText,
    surfaceVariant = MidnightNavyElevated,
    onSurfaceVariant = SecondaryInkDark,
    surfaceContainerLowest = DeepCharcoal,
    surfaceContainerLow = Color(0xFF0E1726),
    surfaceContainer = MidnightNavyPanel,
    surfaceContainerHigh = MidnightNavyElevated,
    surfaceContainerHighest = Color(0xFF213654),
    outline = SubtleBorderDark,
    outlineVariant = Color(0xFF1C2A40),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val UniFilesLightColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = ElectricBlueMuted,
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = MidnightNavy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = MidnightNavy,
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = WarmOffWhite,
    onBackground = CharcoalText,
    surface = CrispWhite,
    onSurface = CharcoalText,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = SecondaryInkLight,
    surfaceContainerLowest = CrispWhite,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF5),
    surfaceContainerHighest = Color(0xFFDFE7F0),
    outline = SubtleBorderLight,
    outlineVariant = Color(0xFFEAEFF5),
    error = ErrorCrimson,
    onError = Color.White
)

val UniFilesShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun UniFilesTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) UniFilesDarkColorScheme else UniFilesLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = UniFilesShapes,
        content = content
    )
}
