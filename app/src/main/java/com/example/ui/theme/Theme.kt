package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TuneShellColorScheme = darkColorScheme(
    primary = SonicCrimson,
    onPrimary = TextPrimary,
    primaryContainer = SonicCrimsonContainer,
    onPrimaryContainer = SonicCrimsonBright,
    secondary = ShieldMint,
    onSecondary = ObsidianVoid,
    secondaryContainer = ShieldMintContainer,
    onSecondaryContainer = ShieldMint,
    tertiary = AmberWarn,
    onTertiary = ObsidianVoid,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianBase,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = ObsidianHighlight,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = ErrorRose,
    onError = ObsidianVoid,
    errorContainer = ErrorRoseContainer,
    onErrorContainer = ErrorRose,
)

private val TuneShellShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TuneShellTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = TuneShellColorScheme,
        typography = TuneShellTypography,
        shapes = TuneShellShapes,
        content = content,
    )
}
