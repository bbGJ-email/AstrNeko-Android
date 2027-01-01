package org.astrbot.mobile.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Palette values are converted from the Nekolux web console's OKLCH tokens.
// Light/dark surfaces share the same hue so both modes stay in sync.
private val NekoluxLight = lightColorScheme(
    primary = Color(0xFF8561BD),
    onPrimary = Color(0xFFFCFCFC),
    primaryContainer = Color(0xFFEEE7FD),
    onPrimaryContainer = Color(0xFF3B2459),
    secondary = Color(0xFFE0DBED),
    onSecondary = Color(0xFF322944),
    secondaryContainer = Color(0xFFE0DBED),
    onSecondaryContainer = Color(0xFF3B2459),
    background = Color(0xFFFEFEFE),
    onBackground = Color(0xFF161616),
    surface = Color(0xFFFDFCFE),
    onSurface = Color(0xFF161616),
    surfaceVariant = Color(0xFFF1EFF5),
    onSurfaceVariant = Color(0xFF636363),
    outline = Color(0xFFB9B4C2),
    outlineVariant = Color(0xFFE4E0EA),
    error = Color(0xFFE62C2C),
    onError = Color(0xFFFEFEFE),
)

private val NekoluxDark = darkColorScheme(
    primary = Color(0xFFC3A6F6),
    onPrimary = Color(0xFF232323),
    primaryContainer = Color(0xFF2D233E),
    onPrimaryContainer = Color(0xFFE4D4FF),
    secondary = Color(0xFF2D233E),
    onSecondary = Color(0xFFE4D4FF),
    secondaryContainer = Color(0xFF2D233E),
    onSecondaryContainer = Color(0xFFE4D4FF),
    background = Color(0xFF0D0D0D),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF232323),
    onSurfaceVariant = Color(0xFF989898),
    outline = Color(0xFF49454F),
    outlineVariant = Color(0xFF2C2833),
    error = Color(0xFFE6443D),
    onError = Color(0xFFFEFEFE),
)

private val NekoluxTypography = Typography()

private val NekoluxShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** Applies the Nekolux-reborn console palette and corner scale to the Compose UI. */
@Composable
fun NekoluxTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) NekoluxDark else NekoluxLight,
        typography = NekoluxTypography,
        shapes = NekoluxShapes,
        content = content,
    )
}
