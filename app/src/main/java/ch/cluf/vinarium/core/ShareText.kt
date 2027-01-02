package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Localized labels needed to render share text. Resolved from Android string
 * resources by the UI so [ShareText] stays pure and testable on the JVM.
 */
data class ShareLabels(
    val wine: String,
    val producer: String,
    val vintage: String,
    val color: String,
    val appellation: String,
    val grapes: String,
    val drinkWindow: String,
    val reference: String,
    val bottleSize: String,
    val date: String,
    val rating: String,
    val occasion: String,
    val tastingNotes: String,
    val drinkWindowFromUntil: String,
    val drinkWindowFrom: String,
    val drinkWindowUntil: String,
    val ratingValueFormat: String,
    val bottleSizeFormat: String,
)

/** Plain-text content shared from a wine/vintage sheet. */
data class WineShareContent(
    val wineName: String,
    val producerName: String,
    val colorLabel: String,
    val vintageYear: Int? = null,
    val appellation: String? = null,
    val grapeVarieties: String? = null,
    val drinkFromYear: Int? = null,
    val drinkUntilYear: Int? = null,
    val referenceUrl: String? = null,
    val bottleSizeMl: Int? = null,
)

/** Plain-text content shared from a tasting. */
data class TastingShareContent(
    val wineName: String,
    val producerName: String,
    val vintageYear: Int,
    val tastedAt: String,
    val rating: Double? = null,
    val occasion: String? = null,
    val notes: String? = null,
)

/**
 * Builds the plain-text content shared from the app (Android shares sheet,
 * `text/plain`). The format is one `Label: value` line per field, skipping
 * blank fields.
 *
 * Privacy: only the public sheet fields are included. Never included are the
 * wine/producer/bottle notes, the cellar or shelf location, purchase details,
 * tasting companions, the "would rebuy" flag or any photo (no stream is ever
 * attached, only text).
 */
object ShareText {
    const val FIELD_SEPARATOR: String = ": "

    fun wineSheet(
        wine: Wine,
        producer: Producer?,
        vintage: Vintage?,
        colorLabel: String,
        labels: ShareLabels,
        locale: Locale = Locale.getDefault(),
        bottleSizeMl: Int? = null,
    ): String = wineSheet(
        content = WineShareContent(
            wineName = wine.name,
            producerName = producer?.name.orEmpty(),
            colorLabel = colorLabel,
            vintageYear = vintage?.year,
            appellation = wine.appellation,
            grapeVarieties = vintage?.grapeVarieties,
            drinkFromYear = vintage?.drinkFromYear,
            drinkUntilYear = vintage?.drinkUntilYear,
            referenceUrl = vintage?.referenceUrl,
            bottleSizeMl = bottleSizeMl,
        ),
        labels = labels,
        locale = locale,
    )

    fun wineSheet(
        detail: BottleDetail,
        colorLabel: String,
        labels: ShareLabels,
        locale: Locale = Locale.getDefault(),
    ): String = wineSheet(
        wine = detail.wine,
        producer = detail.producer,
        vintage = detail.vintage,
        colorLabel = colorLabel,
        labels = labels,
        locale = locale,
        bottleSizeMl = detail.purchase.bottleSizeMl,
    )

    fun wineSheet(
        content: WineShareContent,
        labels: ShareLabels,
        locale: Locale = Locale.getDefault(),
    ): String {
        val lines = mutableListOf<String>()
        lines.addLine(labels.wine, content.wineName)
        lines.addLine(labels.producer, content.producerName)
        content.vintageYear?.let { lines.addLine(labels.vintage, it.toString()) }
        lines.addLine(labels.color, content.colorLabel)
        lines.addLine(labels.appellation, content.appellation)
        lines.addLine(labels.grapes, content.grapeVarieties)
        drinkWindow(content.drinkFromYear, content.drinkUntilYear, labels, locale)
            ?.let { lines.addLine(labels.drinkWindow, it) }
        content.bottleSizeMl?.takeIf { it > 0 }?.let {
            lines.addLine(labels.bottleSize, String.format(locale, labels.bottleSizeFormat, it))
        }
        lines.addLine(labels.reference, content.referenceUrl)
        return lines.joinToString("\n")
    }

    fun tasting(
        detail: TastingDetail,
        labels: ShareLabels,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = tasting(
        content = TastingShareContent(
            wineName = detail.wineName,
            producerName = detail.producerName,
            vintageYear = detail.year,
            tastedAt = detail.tasting.tastedAt,
            rating = detail.tasting.rating,
            occasion = detail.tasting.occasion,
            notes = detail.tasting.notes,
        ),
        labels = labels,
        locale = locale,
        zone = zone,
    )

    fun tasting(
        content: TastingShareContent,
        labels: ShareLabels,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val lines = mutableListOf<String>()
        lines.addLine(labels.wine, content.wineName)
        lines.addLine(labels.producer, content.producerName)
        lines.addLine(labels.vintage, content.vintageYear.toString())
        formatDateTime(content.tastedAt, locale, zone)?.let { lines.addLine(labels.date, it) }
        content.rating?.let { rating ->
            val formatted = String.format(locale, "%.1f", rating)
            lines.addLine(labels.rating, String.format(locale, labels.ratingValueFormat, formatted))
        }
        lines.addLine(labels.occasion, content.occasion)
        lines.addLine(labels.tastingNotes, content.notes)
        return lines.joinToString("\n")
    }

    private fun drinkWindow(
        from: Int?,
        until: Int?,
        labels: ShareLabels,
        locale: Locale,
    ): String? = when {
        from != null && until != null ->
            String.format(locale, labels.drinkWindowFromUntil, from, until)
        from != null -> String.format(locale, labels.drinkWindowFrom, from)
        until != null -> String.format(locale, labels.drinkWindowUntil, until)
        else -> null
    }

    private fun formatDateTime(value: String, locale: Locale, zone: ZoneId): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        Dates.parseDate(trimmed)?.let { date ->
            return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale)
                .format(date)
        }
        val instant = Dates.parseTimestamp(trimmed) ?: return trimmed
        val local = LocalDateTime.ofInstant(instant, zone)
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(local)
    }

    private fun MutableList<String>.addLine(label: String, value: String?) {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isNotEmpty()) add("$label$FIELD_SEPARATOR$trimmed")
    }
}
