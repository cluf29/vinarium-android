package ch.cluf.vinarium.core

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * Date and timestamp conventions used across local storage and the outbox:
 *  - timestamps: ISO-8601 UTC with explicit offset, e.g. `2026-12-31T15:00:00+00:00`
 *  - business dates: `YYYY-MM-DD`
 */
object Dates {
    private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx").withZone(ZoneOffset.UTC)

    /** Formats an instant as `YYYY-MM-DDTHH:MM:SS+00:00`. */
    fun formatTimestamp(instant: Instant = Instant.now()): String =
        TIMESTAMP_FORMATTER.format(instant.truncatedTo(ChronoUnit.SECONDS))

    /** Current local business date (`YYYY-MM-DD`). */
    fun today(zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): String =
        now.atZone(zone).toLocalDate().toString()

    fun isDate(value: String): Boolean {
        if (!DATE_REGEX.matches(value)) return false
        return parseDate(value) != null
    }

    fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value)
    } catch (_: DateTimeParseException) {
        null
    }

    fun isTimestamp(value: String): Boolean = parseTimestamp(value) != null

    fun parseTimestamp(value: String): Instant? = try {
        OffsetDateTime.parse(value).toInstant()
    } catch (_: DateTimeParseException) {
        try {
            Instant.parse(value)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /**
     * Normalizes a user input that may be either a business date (`YYYY-MM-DD`,
     * stored as midnight UTC) or an ISO-8601 timestamp (converted to UTC, second
     * precision). Returns null when the input is blank or invalid.
     */
    fun normalizeTimestampOrDate(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (isDate(trimmed)) {
            val date = LocalDate.parse(trimmed)
            return formatTimestamp(date.atStartOfDay(ZoneOffset.UTC).toInstant())
        }
        val instant = parseTimestamp(trimmed) ?: return null
        return formatTimestamp(instant)
    }

    /**
     * Mirrors the server guard on tasting dates: rejects timestamps after the
     * start of tomorrow (UTC), which tolerates all client time zones.
     */
    fun isNotInFuture(timestamp: String, now: Instant = Instant.now()): Boolean {
        val instant = parseTimestamp(timestamp) ?: return false
        val limit = now.atZone(ZoneOffset.UTC).toLocalDate()
            .plusDays(1)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
        return !instant.isAfter(limit)
    }
}
