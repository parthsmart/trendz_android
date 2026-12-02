package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TrendzExtendedColors(
    val success: Color,
    val successContainer: Color,
    val gold: Color,
    val goldContainer: Color,
    val onGoldContainer: Color,
    val heroBannerBg: Color,
    val heroBannerAccent: Color,
    val beadRod: Color,
    val keypadSurface: Color,
    val keypadPressed: Color
)

private val LightExtendedColors = TrendzExtendedColors(
    success = EmeraldSuccess,
    successContainer = EmeraldSuccessContainer,
    gold = ChampionshipGold,
    goldContainer = ChampionshipGoldContainer,
    onGoldContainer = ChampionshipGoldOnContainer,
    heroBannerBg = CompetitionIndigo,
    heroBannerAccent = ChampionshipGoldBright,
    beadRod = Color(0xFFBFA886),
    keypadSurface = ChalkPaper,
    keypadPressed = ChalkSurfaceHigh
)

private val DarkExtendedColors = TrendzExtendedColors(
    success = DarkEmerald,
    successContainer = DarkEmeraldContainer,
    gold = DarkGold,
    goldContainer = DarkGoldContainer,
    onGoldContainer = DarkTextPrimary,
    heroBannerBg = Color(0xFF1A2A44),
    heroBannerAccent = DarkGold,
    beadRod = Color(0xFF6B5D4A),
    keypadSurface = DarkSurface,
    keypadPressed = DarkSurfaceHigh
)

val LocalTrendzColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = SorobanVermilion,
    onPrimary = Color.White,
    primaryContainer = SorobanVermilionLight,
    onPrimaryContainer = SorobanVermilionDark,
    secondary = CompetitionIndigo,
    onSecondary = Color.White,
    secondaryContainer = CompetitionIndigoContainer,
    onSecondaryContainer = CompetitionIndigoOnContainer,
    tertiary = ChampionshipGold,
    onTertiary = Color.White,
    tertiaryContainer = ChampionshipGoldContainer,
    onTertiaryContainer = ChampionshipGoldOnContainer,
    background = ChalkIvory,
    onBackground = SlateInk,
    surface = ChalkPaper,
    onSurface = SlateInk,
    surfaceVariant = ChalkSurfaceLow,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ChalkPaper,
    surfaceContainerLow = ChalkSurfaceLow,
    surfaceContainer = Color(0xFFEEE7DA),
    surfaceContainerHigh = ChalkSurfaceHigh,
    outline = SlateOutline,
    outlineVariant = SlateOutlineSubtle,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = Color(0xFF690005)
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkVermilion,
    onPrimary = Color(0xFF3E1000),
    primaryContainer = DarkVermilionContainer,
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = DarkIndigo,
    onSecondary = Color(0xFF0E213C),
    secondaryContainer = DarkIndigoContainer,
    onSecondaryContainer = Color(0xFFDCE6F7),
    tertiary = DarkGold,
    onTertiary = Color(0xFF3E2600),
    tertiaryContainer = DarkGoldContainer,
    onTertiaryContainer = Color(0xFFFFECB3),
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = Color(0xFF1C2434),
    surfaceContainerHigh = DarkSurfaceHigh,
    outline = DarkOutline,
    outlineVariant = Color(0xFF2B3548),
    error = DarkCrimson,
    onError = Color(0xFF570A0A),
    errorContainer = DarkCrimsonContainer,
    onErrorContainer = Color(0xFFFFDAD6)
)

val TrendzShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TrendzTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalTrendzColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TrendzTypography,
            shapes = TrendzShapes,
            content = content
        )
    }
}

object TrendzTheme {
    val colors: TrendzExtendedColors
        @Composable get() = LocalTrendzColors.current
}
