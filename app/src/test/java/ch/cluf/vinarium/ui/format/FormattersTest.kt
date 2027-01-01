package ch.cluf.vinarium.ui.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

class FormattersTest {

    @Test
    fun ratingFormatting() {
        assertEquals("8.5", Formatters.formatRating(8.5))
        assertEquals("—", Formatters.formatRating(null))
        assertEquals("0.5", Formatters.snapRating(0.1).formatRatingRaw())
        assertEquals("7.5", Formatters.snapRating(7.3).formatRatingRaw())
        assertEquals("7.0", Formatters.snapRating(7.2).formatRatingRaw())
        assertEquals("10.0", Formatters.snapRating(42.0).formatRatingRaw())
    }

    private fun Double.formatRatingRaw(): String = String.format(Locale.ROOT, "%.1f", this)

    @Test
    fun priceAndSizeFormatting() {
        assertEquals("12.50 EUR", Formatters.formatPrice(12.5, "EUR"))
        assertEquals("12.50 CHF", Formatters.formatPrice(12.5, " CHF "))
        assertEquals("12.50 EUR", Formatters.formatPrice(12.5, null))
        assertNull(Formatters.formatPrice(null, "EUR"))
        assertEquals("750 ml", Formatters.formatBottleSize(750))
        assertEquals("75 cl", Formatters.formatBottleSizeCl(750))
        assertEquals("50 cl", Formatters.formatBottleSizeCl(500))
        assertEquals("37.5 cl", Formatters.formatBottleSizeCl(375))
        assertEquals("150 cl", Formatters.formatBottleSizeCl(1500))
        assertEquals("—", Formatters.formatBottleSizeCl(0))
        assertEquals("13.5%", Formatters.formatPercent(13.5))
        assertEquals("13%", Formatters.formatPercent(13.0))
        assertNull(Formatters.formatPercent(null))
    }

    @Test
    fun decimalParsingAcceptsComma() {
        assertEquals(12.5, Formatters.parseDecimal("12,5"))
        assertEquals(12.5, Formatters.parseDecimal(" 12.5 "))
        assertNull(Formatters.parseDecimal(""))
        assertNull(Formatters.parseDecimal("abc"))
        assertNull(Formatters.parseDecimal("NaN"))
    }

    @Test
    fun combineAndSplitDateTime() {
        assertEquals(
            "2026-12-31T15:00:00+00:00",
            Formatters.combineDateTimeToTimestamp("2026-12-31", "15:00", ZoneOffset.UTC),
        )
        assertNull(Formatters.combineDateTimeToTimestamp("2026-13-40", "15:00", ZoneOffset.UTC))
        assertNull(Formatters.combineDateTimeToTimestamp("2026-12-31", "99:99", ZoneOffset.UTC))

        val (date, time) = Formatters.splitTimestampToLocalFields(
            "2026-12-31T15:00:00+00:00",
            ZoneOffset.UTC,
            Instant.parse("2026-01-01T00:00:00Z"),
        )
        assertEquals("2026-12-31", date)
        assertEquals("15:00", time)
    }

    @Test
    fun localizedDateFormatting() {
        val timestamp = Formatters.formatDate(
            "2026-12-31T15:00:00+00:00",
            Locale.US,
            ZoneOffset.UTC,
        )
        assertTrue(timestamp.contains("2026"))

        val dateOnly = Formatters.formatDate("2026-12-31", Locale.US, ZoneOffset.UTC)
        assertTrue(dateOnly.contains("2026"))

        assertEquals("—", Formatters.formatDate(null))

        val dateTime = Formatters.formatDateTime(
            "2026-12-31T15:00:00+00:00",
            Locale.US,
            ZoneOffset.UTC,
        )
        assertTrue(dateTime.contains("2026"))
    }
}
