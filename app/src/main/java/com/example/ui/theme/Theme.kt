package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val BlueDarkColorScheme = darkColorScheme(
    primary = ObsidianPrimary,
    onPrimary = ObsidianOnPrimary,
    primaryContainer = ObsidianPrimaryContainer,
    onPrimaryContainer = ObsidianOnPrimaryContainer,
    secondary = ObsidianSecondary,
    onSecondary = ObsidianOnSecondary,
    secondaryContainer = ObsidianSecondaryContainer,
    onSecondaryContainer = ObsidianOnSecondaryContainer,
    tertiary = ObsidianTertiary,
    onTertiary = ObsidianOnTertiary,
    background = ObsidianBackground,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianOnSurfaceMuted,
    surfaceContainerHigh = ObsidianSurfaceElevated,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder,
    error = ObsidianError,
    onError = ObsidianOnError,
    errorContainer = ObsidianErrorContainer,
    onErrorContainer = ObsidianOnErrorContainer
)

private val BlueLightColorScheme = lightColorScheme(
    primary = AlabasterPrimary,
    onPrimary = AlabasterOnPrimary,
    primaryContainer = AlabasterPrimaryContainer,
    onPrimaryContainer = AlabasterOnPrimaryContainer,
    secondary = AlabasterSecondary,
    onSecondary = AlabasterOnSecondary,
    secondaryContainer = AlabasterSecondaryContainer,
    onSecondaryContainer = AlabasterOnSecondaryContainer,
    tertiary = AlabasterTertiary,
    onTertiary = AlabasterOnTertiary,
    background = AlabasterBackground,
    onBackground = AlabasterOnSurface,
    surface = AlabasterSurface,
    onSurface = AlabasterOnSurface,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = AlabasterOnSurfaceMuted,
    surfaceContainerHigh = AlabasterSurfaceElevated,
    outline = AlabasterBorder,
    outlineVariant = AlabasterBorder,
    error = AlabasterError,
    onError = AlabasterOnError,
    errorContainer = AlabasterErrorContainer,
    onErrorContainer = AlabasterOnErrorContainer
)

private val GreenDarkColorScheme = darkColorScheme(
    primary = EmeraldDarkPrimary,
    onPrimary = EmeraldDarkOnPrimary,
    primaryContainer = EmeraldDarkPrimaryContainer,
    onPrimaryContainer = EmeraldDarkOnPrimaryContainer,
    secondary = EmeraldDarkSecondary,
    onSecondary = EmeraldDarkOnSecondary,
    secondaryContainer = EmeraldDarkSecondaryContainer,
    onSecondaryContainer = EmeraldDarkOnSecondaryContainer,
    tertiary = EmeraldDarkTertiary,
    onTertiary = EmeraldDarkOnTertiary,
    background = EmeraldDarkBackground,
    onBackground = EmeraldDarkOnSurface,
    surface = EmeraldDarkSurface,
    onSurface = EmeraldDarkOnSurface,
    surfaceVariant = EmeraldDarkSurfaceVariant,
    onSurfaceVariant = EmeraldDarkOnSurfaceMuted,
    surfaceContainerHigh = EmeraldDarkSurfaceElevated,
    outline = EmeraldDarkBorder,
    outlineVariant = EmeraldDarkBorder,
    error = EmeraldDarkError,
    onError = EmeraldDarkOnError,
    errorContainer = EmeraldDarkErrorContainer,
    onErrorContainer = EmeraldDarkOnErrorContainer
)

private val GreenLightColorScheme = lightColorScheme(
    primary = EmeraldLightPrimary,
    onPrimary = EmeraldLightOnPrimary,
    primaryContainer = EmeraldLightPrimaryContainer,
    onPrimaryContainer = EmeraldLightOnPrimaryContainer,
    secondary = EmeraldLightSecondary,
    onSecondary = EmeraldLightOnSecondary,
    secondaryContainer = EmeraldLightSecondaryContainer,
    onSecondaryContainer = EmeraldLightOnSecondaryContainer,
    tertiary = EmeraldLightTertiary,
    onTertiary = EmeraldLightOnTertiary,
    background = EmeraldLightBackground,
    onBackground = EmeraldLightOnSurface,
    surface = EmeraldLightSurface,
    onSurface = EmeraldLightOnSurface,
    surfaceVariant = EmeraldLightSurfaceVariant,
    onSurfaceVariant = EmeraldLightOnSurfaceMuted,
    surfaceContainerHigh = EmeraldLightSurfaceElevated,
    outline = EmeraldLightBorder,
    outlineVariant = EmeraldLightBorder,
    error = EmeraldLightError,
    onError = EmeraldLightOnError,
    errorContainer = EmeraldLightErrorContainer,
    onErrorContainer = EmeraldLightOnErrorContainer
)

private val MonoDarkColorScheme = darkColorScheme(
    primary = MonoDarkPrimary,
    onPrimary = MonoDarkOnPrimary,
    primaryContainer = MonoDarkPrimaryContainer,
    onPrimaryContainer = MonoDarkOnPrimaryContainer,
    secondary = MonoDarkSecondary,
    onSecondary = MonoDarkOnSecondary,
    secondaryContainer = MonoDarkSecondaryContainer,
    onSecondaryContainer = MonoDarkOnSecondaryContainer,
    tertiary = MonoDarkTertiary,
    onTertiary = MonoDarkOnTertiary,
    background = MonoDarkBackground,
    onBackground = MonoDarkOnSurface,
    surface = MonoDarkSurface,
    onSurface = MonoDarkOnSurface,
    surfaceVariant = MonoDarkSurfaceVariant,
    onSurfaceVariant = MonoDarkOnSurfaceMuted,
    surfaceContainerHigh = MonoDarkSurfaceElevated,
    outline = MonoDarkBorder,
    outlineVariant = MonoDarkBorder,
    error = MonoDarkError,
    onError = MonoDarkOnError,
    errorContainer = MonoDarkErrorContainer,
    onErrorContainer = MonoDarkOnErrorContainer
)

private val MonoLightColorScheme = lightColorScheme(
    primary = MonoLightPrimary,
    onPrimary = MonoLightOnPrimary,
    primaryContainer = MonoLightPrimaryContainer,
    onPrimaryContainer = MonoLightOnPrimaryContainer,
    secondary = MonoLightSecondary,
    onSecondary = MonoLightOnSecondary,
    secondaryContainer = MonoLightSecondaryContainer,
    onSecondaryContainer = MonoLightOnSecondaryContainer,
    tertiary = MonoLightTertiary,
    onTertiary = MonoLightOnTertiary,
    background = MonoLightBackground,
    onBackground = MonoLightOnSurface,
    surface = MonoLightSurface,
    onSurface = MonoLightOnSurface,
    surfaceVariant = MonoLightSurfaceVariant,
    onSurfaceVariant = MonoLightOnSurfaceMuted,
    surfaceContainerHigh = MonoLightSurfaceElevated,
    outline = MonoLightBorder,
    outlineVariant = MonoLightBorder,
    error = MonoLightError,
    onError = MonoLightOnError,
    errorContainer = MonoLightErrorContainer,
    onErrorContainer = MonoLightOnErrorContainer
)

@Composable
fun CodeMobTheme(
    darkTheme: Boolean = true,
    palette: EditorColorPalette = EditorColorPalette.BLUE,
    content: @Composable () -> Unit
) {
    val colorScheme = when (palette) {
        EditorColorPalette.BLUE -> if (darkTheme) BlueDarkColorScheme else BlueLightColorScheme
        EditorColorPalette.GREEN -> if (darkTheme) GreenDarkColorScheme else GreenLightColorScheme
        EditorColorPalette.MONO -> if (darkTheme) MonoDarkColorScheme else MonoLightColorScheme
    }
    val syntaxColors = when (palette) {
        EditorColorPalette.BLUE -> if (darkTheme) DarkSyntaxColors else LightSyntaxColors
        EditorColorPalette.GREEN -> if (darkTheme) EmeraldDarkSyntaxColors else EmeraldLightSyntaxColors
        EditorColorPalette.MONO -> if (darkTheme) MonoDarkSyntaxColors else MonoLightSyntaxColors
    }

    CompositionLocalProvider(LocalSyntaxColors provides syntaxColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CodeMobTypography,
            content = content
        )
    }
}
