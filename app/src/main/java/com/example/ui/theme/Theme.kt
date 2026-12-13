package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val TabExtendColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = EmeraldLive,
    onSecondary = OnElectricCyan,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldLive,
    tertiary = AmberWarn,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianOutline,
    error = CoralError,
    errorContainer = CoralContainer,
    onErrorContainer = CoralError,
  )

@Composable
fun TabExtendTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = TabExtendColorScheme,
    typography = Typography,
    content = content,
  )
}
