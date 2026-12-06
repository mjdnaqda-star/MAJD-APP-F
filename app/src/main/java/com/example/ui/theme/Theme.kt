package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val BlackGoldDarkColorScheme =
  darkColorScheme(
    primary = RoyalGold,
    onPrimary = OnGoldDark,
    primaryContainer = GoldContainerDark,
    onPrimaryContainer = BrightGold,
    secondary = BrightGold,
    onSecondary = OnGoldDark,
    secondaryContainer = ElevatedSurface,
    onSecondaryContainer = IvoryText,
    tertiary = EmeraldActive,
    onTertiary = ObsidianBlack,
    background = ObsidianBlack,
    onBackground = IvoryText,
    surface = CharcoalSurface,
    onSurface = IvoryText,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = SandSecondaryText,
    outline = SubtleGoldBorder,
    outlineVariant = HairlineDivider,
    error = CrimsonArchived,
    onError = IvoryText,
    errorContainer = CrimsonContainer,
    onErrorContainer = IvoryText,
  )

private val BlackGoldLightColorScheme =
  lightColorScheme(
    primary = LightGoldPrimary,
    onPrimary = LightSurface,
    primaryContainer = ColorTokens.LightGoldContainer,
    onPrimaryContainer = LightOnSurface,
    secondary = DeepBronzeGold,
    onSecondary = LightSurface,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = ColorTokens.LightSecondaryText,
    outline = SubtleGoldBorder,
    error = CrimsonArchived,
  )

private object ColorTokens {
  val LightGoldContainer = androidx.compose.ui.graphics.Color(0xFFF5E6B8)
  val LightSecondaryText = androidx.compose.ui.graphics.Color(0xFF5D5648)
}

val WaterSystemShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
  )

@Composable
fun WaterSystemTheme(
  darkTheme: Boolean = true,
  fontScaleMultiplier: Float = 1.0f,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) BlackGoldDarkColorScheme else BlackGoldLightColorScheme
  val baseDensity = LocalDensity.current
  val scaledDensity =
    Density(
      density = baseDensity.density,
      fontScale = baseDensity.fontScale * fontScaleMultiplier.coerceIn(0.85f, 1.3f),
    )
  CompositionLocalProvider(
    LocalLayoutDirection provides LayoutDirection.Rtl,
    LocalDensity provides scaledDensity,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = WaterSystemShapes,
      content = content,
    )
  }
}
