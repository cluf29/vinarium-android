package ch.cluf.vinarium.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Guards the OLED colour scheme: pure black backgrounds and WCAG AA contrast
 * for primary and secondary text on every background surface.
 */
class OledColorsTest {

    private fun channel(value: Float): Double {
        val c = value.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun `oled background and surfaces are pure black or near-black`() {
        assertEquals(Color(0xFF000000), OledColors.background)
        assertEquals(Color(0xFF000000), OledColors.surface)
        assertEquals(Color(0xFF000000), OledColors.surfaceContainerLowest)
        assertEquals(Color(0xFF000000), OledColors.surfaceDim)
    }

    @Test
    fun `primary and secondary text meet wcag aa on oled surfaces`() {
        val surfaces = listOf(
            OledColors.background,
            OledColors.surface,
            OledColors.surfaceContainer,
            OledColors.surfaceContainerHighest,
            OledColors.surfaceVariant,
        )
        for (surface in surfaces) {
            assertTrue(
                "onSurface contrast on $surface",
                contrast(OledColors.onSurface, surface) >= 4.5,
            )
            assertTrue(
                "onSurfaceVariant contrast on $surface",
                contrast(OledColors.onSurfaceVariant, surface) >= 4.5,
            )
        }
    }

    @Test
    fun `accent text and primary container pairs remain readable`() {
        assertTrue(contrast(OledColors.primary, OledColors.background) >= 4.5)
        assertTrue(contrast(OledColors.onPrimary, OledColors.primary) >= 4.5)
        assertTrue(contrast(OledColors.onPrimaryContainer, OledColors.primaryContainer) >= 4.5)
        assertTrue(contrast(OledColors.error, OledColors.background) >= 4.5)
    }
}
