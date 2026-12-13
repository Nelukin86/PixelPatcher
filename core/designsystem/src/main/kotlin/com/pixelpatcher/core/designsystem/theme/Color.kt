package com.pixelpatcher.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Expressive Pixel-inspired fallback palette (used when Monet dynamic color is disabled)
private val SeedPrimaryLight = Color(0xFF155CE0)
private val OnPrimaryLight = Color(0xFFFFFFFF)
private val PrimaryContainerLight = Color(0xFFD8E5FF)
private val OnPrimaryContainerLight = Color(0xFF001A4D)

private val SecondaryLight = Color(0xFF475D7A)
private val OnSecondaryLight = Color(0xFFFFFFFF)
private val SecondaryContainerLight = Color(0xFFD3E4FF)
private val OnSecondaryContainerLight = Color(0xFF0A1D36)

private val TertiaryLight = Color(0xFF006B58)
private val OnTertiaryLight = Color(0xFFFFFFFF)
private val TertiaryContainerLight = Color(0xFF9DF2DC)
private val OnTertiaryContainerLight = Color(0xFF002019)

private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)

private val SurfaceLight = Color(0xFFF8F9FF)
private val OnSurfaceLight = Color(0xFF181C23)
private val OnSurfaceVariantLight = Color(0xFF434752)
private val OutlineLight = Color(0xFF737784)
private val OutlineVariantLight = Color(0xFFC3C6D4)
private val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val SurfaceContainerLowLight = Color(0xFFF1F3FC)
private val SurfaceContainerLight = Color(0xFFEBEEF8)
private val SurfaceContainerHighLight = Color(0xFFE5E8F2)
private val SurfaceContainerHighestLight = Color(0xFFDFE2EC)

private val SeedPrimaryDark = Color(0xFFAEC7FF)
private val OnPrimaryDark = Color(0xFF002E78)
private val PrimaryContainerDark = Color(0xFF0043A8)
private val OnPrimaryContainerDark = Color(0xFFD8E5FF)

private val SecondaryDark = Color(0xFFB5C7E7)
private val OnSecondaryDark = Color(0xFF1D314B)
private val SecondaryContainerDark = Color(0xFF334763)
private val OnSecondaryContainerDark = Color(0xFFD3E4FF)

private val TertiaryDark = Color(0xFF7ED6C0)
private val OnTertiaryDark = Color(0xFF00382D)
private val TertiaryContainerDark = Color(0xFF005142)
private val OnTertiaryContainerDark = Color(0xFF9DF2DC)

private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

private val SurfaceDark = Color(0xFF10131A)
private val OnSurfaceDark = Color(0xFFE1E2EC)
private val OnSurfaceVariantDark = Color(0xFFC3C6D4)
private val OutlineDark = Color(0xFF8D909D)
private val OutlineVariantDark = Color(0xFF434752)
private val SurfaceContainerLowestDark = Color(0xFF0B0E14)
private val SurfaceContainerLowDark = Color(0xFF181C23)
private val SurfaceContainerDark = Color(0xFF1C2028)
private val SurfaceContainerHighDark = Color(0xFF272A33)
private val SurfaceContainerHighestDark = Color(0xFF31353F)

val PixelLightColorScheme = lightColorScheme(
    primary = SeedPrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight
)

val PixelDarkColorScheme = darkColorScheme(
    primary = SeedPrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerHighDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark
)

@Immutable
data class PixelSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val LightPixelSemanticColors = PixelSemanticColors(
    success = Color(0xFF0E6E46),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFC5F4D8),
    onSuccessContainer = Color(0xFF002113),
    warning = Color(0xFF8C5000),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFE0B5),
    onWarningContainer = Color(0xFF2D1600),
)

val DarkPixelSemanticColors = PixelSemanticColors(
    success = Color(0xFF84DDA9),
    onSuccess = Color(0xFF003821),
    successContainer = Color(0xFF005233),
    onSuccessContainer = Color(0xFFC5F4D8),
    warning = Color(0xFFFFB963),
    onWarning = Color(0xFF4A2800),
    warningContainer = Color(0xFF6A3B00),
    onWarningContainer = Color(0xFFFFE0B5),
)

val LocalPixelSemanticColors = staticCompositionLocalOf { LightPixelSemanticColors }
