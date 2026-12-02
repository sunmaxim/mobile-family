package ru.ite.family.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = FamilyBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE6FF),
    onPrimaryContainer = Color(0xFF0B2A66),
    secondary = FamilyGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8F5E7),
    onSecondaryContainer = Color(0xFF053D2A),
    tertiary = FamilyAmber,
    onTertiary = Color(0xFF2A1800),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightMuted,
    onSurfaceVariant = LightOnMuted,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = LightError,
    onError = Color.White,
    surfaceDim = Color(0xFFD8E0EE),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF3F7FE),
    surfaceContainer = LightMuted,
    surfaceContainerHigh = Color(0xFFE8EFFA),
    surfaceContainerHighest = Color(0xFFE0E8F7),
    inverseSurface = LightOnSurface,
    inverseOnSurface = Color(0xFFF1F5FD),
    inversePrimary = FamilyBlueDark,
)

private val DarkColors = darkColorScheme(
    primary = FamilyBlueDark,
    onPrimary = Color(0xFF0B1220),
    primaryContainer = Color(0xFF1E3A75),
    onPrimaryContainer = Color(0xFFDBE6FF),
    secondary = FamilyGreenDark,
    onSecondary = Color(0xFF062B1D),
    secondaryContainer = Color(0xFF0B4A32),
    onSecondaryContainer = Color(0xFFD8F5E7),
    tertiary = FamilyAmberDark,
    onTertiary = Color(0xFF2A1800),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkMuted,
    onSurfaceVariant = DarkOnMuted,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = DarkError,
    onError = Color(0xFF3A0505),
    surfaceDim = DarkBackground,
    surfaceBright = Color(0xFF2A3752),
    surfaceContainerLowest = Color(0xFF080E18),
    surfaceContainerLow = Color(0xFF0E1626),
    surfaceContainer = Color(0xFF131D30),
    surfaceContainerHigh = Color(0xFF1A253B),
    surfaceContainerHighest = Color(0xFF232F47),
    inverseSurface = DarkOnSurface,
    inverseOnSurface = DarkBackground,
    inversePrimary = FamilyBlue,
)

@Composable
fun FamilyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FamilyTypography(),
        content = content,
    )
}
