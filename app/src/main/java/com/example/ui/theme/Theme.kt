package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val AmoledColorScheme = darkColorScheme(
    primary = ChronometerGold,
    onPrimary = AmoledBlack,
    primaryContainer = ChronometerGoldDim,
    onPrimaryContainer = ChronometerGold,
    secondary = EmeraldPulse,
    onSecondary = AmoledBlack,
    secondaryContainer = EmeraldPulseDim,
    onSecondaryContainer = EmeraldPulse,
    tertiary = EmeraldPulse,
    background = AmoledBlack,
    onBackground = AlabasterPrimary,
    surface = ObsidianSurface,
    onSurface = AlabasterPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = SageSecondary,
    outline = HairlineDivider,
    outlineVariant = HairlineActive,
    error = AlertCrimson,
    errorContainer = AlertCrimsonDim,
    onError = AlabasterPrimary,
)

private val ChronometerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * Pure AMOLED Dark theme with enforced Arabic RTL layout direction.
 */
@Composable
fun DailyPrayerAlarmTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = AmoledColorScheme,
            typography = AppTypography,
            shapes = ChronometerShapes,
            content = content,
        )
    }
}
