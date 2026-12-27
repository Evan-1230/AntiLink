package com.antigravity.remote.shell.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.antigravity.remote.shell.data.PluginThemeSpec

private val DarkColorScheme = darkColorScheme(
  primary = AccentBlueDark,
  onPrimary = Color(0xFF091A3E),
  primaryContainer = AccentBlueContainerDark,
  onPrimaryContainer = Color(0xFFD9E4FF),
  secondary = AccentEmeraldDark,
  onSecondary = Color(0xFF042613),
  tertiary = AccentCoralDark,
  background = ObsidianBg,
  onBackground = Color(0xFFEDF2FA),
  surface = ObsidianSurface,
  onSurface = Color(0xFFEDF2FA),
  surfaceVariant = ObsidianSurfaceHigh,
  onSurfaceVariant = Color(0xFFA7B4CA),
  outline = ObsidianOutline,
)

private val LightColorScheme = lightColorScheme(
  primary = AccentBlueLight,
  onPrimary = Color.White,
  primaryContainer = AccentBlueContainerLight,
  onPrimaryContainer = Color(0xFF0A225A),
  secondary = AccentEmeraldLight,
  onSecondary = Color.White,
  tertiary = AccentCoralLight,
  background = LightBg,
  onBackground = Color(0xFF111827),
  surface = LightSurface,
  onSurface = Color(0xFF111827),
  surfaceVariant = LightSurfaceHigh,
  onSurfaceVariant = Color(0xFF4B5565),
  outline = LightOutline,
)

private fun parseThemeColorOrNull(hex: String?): Color? {
  val clean = hex?.trim().orEmpty()
  if (clean.isEmpty()) return null
  return runCatching { Color(android.graphics.Color.parseColor(clean)) }.getOrNull()
}

@Composable
fun AntigravityRemoteTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  themeOverride: PluginThemeSpec? = null,
  content: @Composable () -> Unit,
) {
  val baseScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val effectiveScheme = if (themeOverride == null) {
    baseScheme
  } else {
    val accentColor = parseThemeColorOrNull(
      if (darkTheme) themeOverride.accentDarkHex else themeOverride.accentLightHex,
    )
    val surfaceColor = parseThemeColorOrNull(
      if (darkTheme) themeOverride.surfaceDarkHex else themeOverride.surfaceLightHex,
    )
    baseScheme.copy(
      primary = accentColor ?: baseScheme.primary,
      surface = surfaceColor ?: baseScheme.surface,
    )
  }
  MaterialTheme(
    colorScheme = effectiveScheme,
    typography = Typography,
    content = content,
  )
}
