package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = OnCobaltPrimary,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = SlateSecondary,
    onSecondary = OnSlateSecondary,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = OnSlateContainer,
    tertiary = TealTertiary,
    onTertiary = OnTealTertiary,
    tertiaryContainer = TealContainer,
    onTertiaryContainer = OnTealContainer,
    background = MistBackground,
    onBackground = NavyOnBackground,
    surface = CardSurface,
    onSurface = NavyOnBackground,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = SlateOnSurfaceVariant,
    surfaceContainerLowest = CardSurface,
    surfaceContainerLow = MistBackground,
    surfaceContainer = SurfaceMuted,
    surfaceContainerHigh = SurfaceHighest,
    surfaceContainerHighest = SteelOutlineVariant,
    outline = SteelOutline,
    outlineVariant = SteelOutlineVariant,
    error = ErrorCrimson,
    onError = OnCobaltPrimary,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColors = darkColorScheme(
    primary = SkyCobaltPrimary,
    onPrimary = OnSkyCobaltPrimary,
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = OnCobaltContainerDark,
    secondary = SlateSecondaryDark,
    onSecondary = OnSlateSecondaryDark,
    secondaryContainer = SlateContainerDark,
    onSecondaryContainer = OnSlateContainerDark,
    tertiary = MintTertiaryDark,
    onTertiary = OnMintTertiaryDark,
    tertiaryContainer = TealContainerDark,
    onTertiaryContainer = OnTealContainerDark,
    background = MidnightBackground,
    onBackground = FrostOnBackground,
    surface = MidnightCard,
    onSurface = FrostOnBackground,
    surfaceVariant = MidnightSurfaceHigh,
    onSurfaceVariant = MistOnSurfaceVariant,
    surfaceContainerLowest = MidnightBackground,
    surfaceContainerLow = MidnightCard,
    surfaceContainer = MidnightSurfaceHigh,
    surfaceContainerHigh = MidnightSurfaceHighest,
    surfaceContainerHighest = MidnightOutline,
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
    error = ErrorCoral,
    onError = ErrorContainerDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PcZalohaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
