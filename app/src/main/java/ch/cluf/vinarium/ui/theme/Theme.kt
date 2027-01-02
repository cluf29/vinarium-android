package ch.cluf.vinarium.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.WineColor

private val LightColors = lightColorScheme(
    primary = Color(0xFF7B1E3A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2),
    onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFF75565C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9DF),
    onSecondaryContainer = Color(0xFF2C151A),
    tertiary = Color(0xFF5E5E2A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE4E4A4),
    onTertiaryContainer = Color(0xFF1C1D00),
    background = Color(0xFFFFF8F8),
    onBackground = Color(0xFF22191C),
    surface = Color(0xFFFFF8F8),
    onSurface = Color(0xFF22191C),
    surfaceVariant = Color(0xFFF1DEE1),
    onSurfaceVariant = Color(0xFF514347),
    outline = Color(0xFF837377),
    outlineVariant = Color(0xFFD5C2C6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB1C1),
    onPrimary = Color(0xFF4A0E23),
    primaryContainer = Color(0xFF64273D),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFE5BDC3),
    onSecondary = Color(0xFF43292E),
    secondaryContainer = Color(0xFF5B3F44),
    onSecondaryContainer = Color(0xFFFFD9DF),
    tertiary = Color(0xFFC8C888),
    onTertiary = Color(0xFF313200),
    tertiaryContainer = Color(0xFF474800),
    onTertiaryContainer = Color(0xFFE4E4A4),
    background = Color(0xFF1A1114),
    onBackground = Color(0xFFF0DEE1),
    surface = Color(0xFF1A1114),
    onSurface = Color(0xFFF0DEE1),
    surfaceVariant = Color(0xFF514347),
    onSurfaceVariant = Color(0xFFD5C2C6),
    outline = Color(0xFF9D8C90),
    outlineVariant = Color(0xFF514347),
)

/**
 * Dark scheme with pure black backgrounds for OLED screens. Text and accent
 * colours are inherited from [DarkColors] (WCAG AA contrast on black and on
 * the near-black surface containers).
 */
internal val OledColors = DarkColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF120B0D),
    surfaceContainer = Color(0xFF1A1114),
    surfaceContainerHigh = Color(0xFF241A1D),
    surfaceContainerHighest = Color(0xFF2F2327),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF2F2327),
)

/** Display colour for a wine colour (used for dots and cellar slot markers). */
fun wineColor(color: WineColor): Color = when (color) {
    WineColor.RED -> Color(0xFF8E1B2F)
    WineColor.WHITE -> Color(0xFFC9A94E)
    WineColor.ROSE -> Color(0xFFD97A8A)
    WineColor.SPARKLING -> Color(0xFFD4B23C)
    WineColor.DESSERT -> Color(0xFFB8742A)
    WineColor.FORTIFIED -> Color(0xFF6B3E2E)
}

fun bottleStatusColor(status: BottleStatus): Color = when (status) {
    BottleStatus.IN_STORAGE -> Color(0xFF2E7D32)
    BottleStatus.CONSUMED -> Color(0xFF6A4C93)
    BottleStatus.GIFTED -> Color(0xFFB26A00)
    BottleStatus.LOST -> Color(0xFF9E2F2F)
}

@Composable
fun VinariumTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    oledBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = when {
            oledBlack -> OledColors
            darkTheme -> DarkColors
            else -> LightColors
        },
        content = content,
    )
}
