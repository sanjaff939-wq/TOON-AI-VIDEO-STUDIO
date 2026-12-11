package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioCyanBright,
    onPrimary = StudioNavyDeep,
    primaryContainer = StudioPurple,
    onPrimaryContainer = StudioTextPrimary,
    secondary = StudioPurpleBright,
    onSecondary = StudioNavyDeep,
    secondaryContainer = StudioNavyElevated,
    onSecondaryContainer = StudioTextPrimary,
    tertiary = StudioBlueBright,
    onTertiary = StudioNavyDeep,
    background = StudioNavyDeep,
    onBackground = StudioTextPrimary,
    surface = StudioNavyBase,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioNavyCard,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioNavyBorder,
    outlineVariant = StudioNavyBorder.copy(alpha = 0.5f),
    error = StudioError,
    onError = StudioTextPrimary,
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun ToonAIStudioTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content,
    )
}
