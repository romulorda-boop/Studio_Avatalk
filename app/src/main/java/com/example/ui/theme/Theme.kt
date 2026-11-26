package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val AuraDarkColorScheme = darkColorScheme(
  primary = AuraCyan,
  onPrimary = Color(0xFF041E2B),
  primaryContainer = Color(0xFF0E3A54),
  onPrimaryContainer = Color(0xFFBAE6FD),
  secondary = AuraViolet,
  onSecondary = Color(0xFF1E103D),
  secondaryContainer = Color(0xFF2E2252),
  onSecondaryContainer = Color(0xFFDDD6FE),
  tertiary = AuraEmerald,
  onTertiary = Color(0xFF022C22),
  background = StudioObsidian,
  onBackground = TextPrimary,
  surface = StudioSurface,
  onSurface = TextPrimary,
  surfaceVariant = StudioSurfaceElevated,
  onSurfaceVariant = TextSecondary,
  surfaceContainerHigh = StudioSurfaceHighest,
  outline = OutlineSubtle,
  error = AuraRose,
  onError = Color(0xFF3B0814),
)

private val AuraLightColorScheme = lightColorScheme(
  primary = AuraCyanMuted,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFE0F2FE),
  onPrimaryContainer = Color(0xFF075985),
  secondary = Color(0xFF6D28D9),
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFEDE9FE),
  onSecondaryContainer = Color(0xFF4C1D95),
  tertiary = Color(0xFF059669),
  background = LightCanvas,
  onBackground = LightTextPrimary,
  surface = LightSurface,
  onSurface = LightTextPrimary,
  surfaceVariant = LightSurfaceVariant,
  onSurfaceVariant = LightTextSecondary,
  outline = Color(0xFFCBD5E1),
  error = Color(0xFFE11D48),
)

@Composable
fun Aura3DTheme(
  darkTheme: Boolean = true, // Studio dark blends seamlessly with the 3D WebGL stage
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> AuraDarkColorScheme
    else -> AuraLightColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = AuraTypography,
    content = content,
  )
}
