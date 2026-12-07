package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val CodeMobDarkColorScheme = darkColorScheme(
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

private val CodeMobLightColorScheme = lightColorScheme(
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

@Composable
fun CodeMobTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CodeMobDarkColorScheme else CodeMobLightColorScheme
    val syntaxColors = if (darkTheme) DarkSyntaxColors else LightSyntaxColors

    CompositionLocalProvider(LocalSyntaxColors provides syntaxColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CodeMobTypography,
            content = content
        )
    }
}
