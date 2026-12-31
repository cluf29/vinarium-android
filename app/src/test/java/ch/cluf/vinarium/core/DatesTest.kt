package ch.cluf.vinarium.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class DatesTest {

    @Test
    fun `formatTimestamp emits UTC ISO-8601 with offset seconds precision`() {
        val instant = Instant.parse("2026-12-31T15:00:00.789Z")
        assertEquals("2026-12-31T15:00:00+00:00", Dates.formatTimestamp(instant))
    }

    @Test
    fun `today uses provided zone and clock`() {
        val instant = Instant.parse("2026-12-31T23:30:00Z")
        assertEquals("2026-12-31", Dates.today(ZoneOffset.UTC, instant))
        assertEquals("2027-01-01", Dates.today(ZoneId.of("Europe/Zurich"), instant))
    }

    @Test
    fun `isDate validates strict YYYY-MM-DD`() {
        assertTrue(Dates.isDate("2026-12-31"))
        assertTrue(Dates.isDate("2024-02-29"))
        assertFalse(Dates.isDate("2026-2-3"))
        assertFalse(Dates.isDate("2025-02-29"))
        assertFalse(Dates.isDate("31.12.2026"))
    }

    @Test
    fun `normalizeTimestampOrDate converts date to midnight UTC`() {
        assertEquals("2026-12-31T00:00:00+00:00", Dates.normalizeTimestampOrDate("2026-12-31"))
        assertEquals(
            "2026-12-31T14:30:00+00:00",
            Dates.normalizeTimestampOrDate("2026-12-31T15:30:00+01:00"),
        )
        assertNull(Dates.normalizeTimestampOrDate(""))
        assertNull(Dates.normalizeTimestampOrDate("not a date"))
    }

    @Test
    fun `isNotInFuture tolerates until start of tomorrow UTC`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        assertTrue(Dates.isNotInFuture("2026-12-31T23:59:59+00:00", now))
        assertTrue(Dates.isNotInFuture("2027-01-01T00:00:00+00:00", now))
        assertFalse(Dates.isNotInFuture("2027-01-01T00:00:01+00:00", now))
    }

    @Test
    fun `parseTimestamp handles Z and explicit offsets`() {
        val a = Dates.parseTimestamp("2026-12-31T15:00:00+00:00")
        val b = Dates.parseTimestamp("2026-12-31T16:00:00+01:00")
        val c = Dates.parseTimestamp("2026-12-31T15:00:00Z")
        assertEquals(a, b)
        assertEquals(a, c)
        assertNull(Dates.parseTimestamp("2026-12-31"))
    }

    @Test
    fun `isNotInFuture rejects invalid timestamps`() {
        assertFalse(Dates.isNotInFuture("garbage", Instant.parse("2026-12-31T12:00:00Z")))
    }
}
