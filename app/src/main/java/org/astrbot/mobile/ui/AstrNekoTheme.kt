package org.astrbot.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colour tokens mirrored from the Nekolux-Reborn web client so the app and the
 * desktop dashboard look like the same product.
 *
 * Values are OKLCH tokens from `client/src/styles.css` converted to sRGB:
 * primary `oklch(57% 0.14 300)` (light) / `oklch(78% 0.115 300)` (dark).
 */
private val LightPrimary = Color(0xFF8561BD)
private val LightPrimaryContainer = Color(0xFFEEE7FD)
private val LightOnPrimaryContainer = Color(0xFF3A2361)
private val LightBackground = Color(0xFFFBFAFD)
private val LightForeground = Color(0xFF161616)
private val LightMuted = Color(0xFFF2F0F2)
private val LightMutedForeground = Color(0xFF636363)
private val LightBorder = Color(0xFFEAE7EA)

private val DarkPrimary = Color(0xFFC3A6F6)
private val DarkPrimaryContainer = Color(0xFF2D233E)
private val DarkOnPrimaryContainer = Color(0xFFD8BFFF)
private val DarkBackground = Color(0xFF1A181D)
private val DarkSurface = Color(0xFF242228)
private val DarkForeground = Color(0xFFF2F2F2)
private val DarkMutedForeground = Color(0xFF989898)
private val DarkBorder = Color(0xFF353339)

private val Success = Color(0xFF2FC183)
private val Warning = Color(0xFFF3B01D)
private val Destructive = Color(0xFFE6443D)

/** Semantic colours that Material 3 has no slot for. */
data class AstrNekoPalette(
    val success: Color,
    val warning: Color,
    val destructive: Color,
    val primarySoft: Color,
    val onPrimarySoft: Color,
)

private val LightPalette = AstrNekoPalette(
    success = Success,
    warning = Warning,
    destructive = Destructive,
    primarySoft = LightPrimaryContainer,
    onPrimarySoft = LightOnPrimaryContainer,
)

private val DarkPalette = AstrNekoPalette(
    success = Success,
    warning = Warning,
    destructive = Destructive,
    primarySoft = DarkPrimaryContainer,
    onPrimarySoft = DarkOnPrimaryContainer,
)

val LocalAstrNekoPalette = staticCompositionLocalOf { DarkPalette }

private val LightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightMuted,
    onSecondary = LightForeground,
    background = LightBackground,
    onBackground = LightForeground,
    surface = LightBackground,
    onSurface = LightForeground,
    surfaceVariant = LightMuted,
    onSurfaceVariant = LightMutedForeground,
    outline = LightBorder,
    error = Destructive,
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color.Black,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSurface,
    onSecondary = DarkForeground,
    background = DarkBackground,
    onBackground = DarkForeground,
    surface = DarkBackground,
    onSurface = DarkForeground,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = DarkMutedForeground,
    outline = DarkBorder,
    error = Destructive,
)

@Composable
fun AstrNekoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalAstrNekoPalette provides if (darkTheme) DarkPalette else LightPalette,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content,
        )
    }
}
