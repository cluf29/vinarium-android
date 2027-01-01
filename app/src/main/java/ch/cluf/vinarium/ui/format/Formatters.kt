package ch.cluf.vinarium.ui.format

import ch.cluf.vinarium.core.Dates
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Pure formatting helpers for the UI (localized dates, ratings, prices, inputs). */
object Formatters {
    const val NO_VALUE = "—"

    private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")

    fun parseInstant(value: String?): Instant? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return Dates.parseTimestamp(trimmed)
            ?: Dates.parseDate(trimmed)?.atStartOfDay(ZoneId.systemDefault())?.toInstant()
    }

    /** Localized medium date for a timestamp or a YYYY-MM-DD business date. */
    fun formatDate(
        value: String?,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return NO_VALUE
        val date = Dates.parseDate(trimmed)
            ?: Dates.parseTimestamp(trimmed)?.let { instant -> instant.atZone(zone).toLocalDate() }
            ?: return trimmed
        return formatLocalDate(date, locale)
    }

    fun formatLocalDate(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

    /** Localized date and time for a timestamp (or date-only value). */
    fun formatDateTime(
        value: String?,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return NO_VALUE
        val date = Dates.parseDate(trimmed)
        if (date != null) return formatLocalDate(date, locale)
        val instant = Dates.parseTimestamp(trimmed) ?: return trimmed
        val dtz = LocalDateTime.ofInstant(instant, zone)
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(dtz)
    }

    fun formatTime(
        value: String?,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val instant = parseInstant(value) ?: return ""
        return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(locale)
            .format(LocalDateTime.ofInstant(instant, zone))
    }

    /** "8.5" or "—" when unrated. */
    fun formatRating(rating: Double?, locale: Locale = Locale.ROOT): String {
        if (rating == null) return NO_VALUE
        return String.format(locale, "%.1f", rating)
    }

    /** "12.50 EUR" or null when no price. */
    fun formatPrice(price: Double?, currency: String?): String? {
        if (price == null) return null
        val cur = currency?.trim()?.takeIf { it.isNotEmpty() } ?: "EUR"
        return String.format(Locale.ROOT, "%.2f %s", price, cur)
    }

    fun formatBottleSize(ml: Int): String = "$ml ml"

    /** Compact bottle format in centilitres: 750 → "75 cl", 375 → "37.5 cl". */
    fun formatBottleSizeCl(ml: Int): String {
        if (ml <= 0) return NO_VALUE
        val cl = ml / 10.0
        return if (cl % 1.0 == 0.0) {
            "${cl.toInt()} cl"
        } else {
            String.format(Locale.ROOT, "%.1f cl", cl)
        }
    }

    fun formatPercent(value: Double?): String? {
        if (value == null) return null
        val dec = if (value % 1.0 == 0.0) "%.0f" else "%.1f"
        return String.format(Locale.ROOT, dec, value) + "%"
    }

    /** Formats a doubled rating value on the 0.5 step grid. */
    fun snapRating(value: Double): Double {
        val snapped = (value * 2.0).roundToInt() / 2.0
        return snapped.coerceIn(0.5, 10.0)
    }

    /** Parses "12,5" or "12.5" as a Double, blank as null. */
    fun parseDecimal(text: String): Double? {
        val normalized = text.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun parseInt(text: String): Int? = text.trim().toIntOrNull()

    /** Combines local date (YYYY-MM-DD) and time (HH:mm) fields into a UTC timestamp. */
    fun combineDateTimeToTimestamp(
        dateText: String,
        timeText: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        val date = parseLocalDateStrict(dateText) ?: return null
        val time = parseLocalTime(timeText) ?: return null
        return Dates.formatTimestamp(LocalDateTime.of(date, time).atZone(zone).toInstant())
    }

    /** Splits a timestamp into local `YYYY-MM-DD` and `HH:mm` form field values. */
    fun splitTimestampToLocalFields(
        value: String?,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Instant = Instant.now(),
    ): Pair<String, String> {
        val instant = parseInstant(value) ?: now
        val local = LocalDateTime.ofInstant(instant, zone)
        return local.toLocalDate().toString() to TIME_FORMATTER.format(local.toLocalTime())
    }

    fun parseLocalDateStrict(text: String): LocalDate? = try {
        LocalDate.parse(text.trim())
    } catch (_: DateTimeParseException) {
        null
    }

    fun parseLocalTime(text: String): LocalTime? = try {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) null else LocalTime.parse(trimmed)
    } catch (_: DateTimeParseException) {
        null
    }

    fun formatDurationHint(minutes: Int): String = "${minutes}min"
}
