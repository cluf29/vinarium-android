package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import java.math.BigDecimal
import java.time.ZoneId

/** Result of a CSV export: UTF-8 text starting with a BOM, plus the exported bottle count. */
data class CellarCsvDocument(
    val content: String,
    val rowCount: Int,
)

/**
 * Pure CSV export of cellar bottles, aligned on the Nextcloud Vinarium
 * `ExportService` export. Format: UTF-8 with BOM, `;` separator, LF line
 * endings, RFC 4180 quoting and formula-injection neutralization.
 *
 * Headers are stable English labels, independent of the app locale, so
 * spreadsheets and scripts stay reproducible. First the fifteen Nextcloud
 * columns in the same order, then the Android-only fields:
 *
 *  1. Producer          producer.name
 *  2. Wine              wine.name
 *  3. Color             wine.color wire value (`red`, `white`, …)
 *  4. Vintage           vintage.year
 *  5. Grape Varieties   vintage.grapeVarieties
 *  6. Drink from        vintage.drinkFromYear
 *  7. Drink until       vintage.drinkUntilYear
 *  8. Purchase date     purchase.purchasedAt as `YYYY-MM-DD`
 *  9. Vendor            purchase.vendor
 * 10. Price             purchase.unitPrice (dot decimal)
 * 11. Currency          purchase.currency
 * 12. Bottle size (ml)  purchase.bottleSizeMl
 * 13. Status            bottle.status wire value (`in_storage`, …)
 * 14. Rating            highest tasting rating of the bottle, empty if none
 * 15. Notes             bottle.notes
 * 16. Appellation       wine.appellation
 * 17. Country           producer.country
 * 18. Region            producer.region
 * 19. Location          `shelf · compartment · L<level> <row> C<column>`
 *                       (level and column 1-based, row `front`/`back`)
 *
 * The drink window is exported as `Drink from` / `Drink until`, matching the
 * Nextcloud export. Rows are sorted by producer, wine, then vintage newest
 * first, with the bottle id as final tie-breaker.
 */
object CellarCsv {
    const val BOM: Char = '\uFEFF'
    const val SEPARATOR: Char = ';'
    const val LINE_BREAK: String = "\n"

    val HEADERS: List<String> = listOf(
        "Producer",
        "Wine",
        "Color",
        "Vintage",
        "Grape Varieties",
        "Drink from",
        "Drink until",
        "Purchase date",
        "Vendor",
        "Price",
        "Currency",
        "Bottle size (ml)",
        "Status",
        "Rating",
        "Notes",
        "Appellation",
        "Country",
        "Region",
        "Location",
    )

    /**
     * Builds the CSV document for [bottles]. When [cellarSlotIds] is non-null,
     * only bottles placed in one of those slots are exported (active-cellar
     * scope; parked bottles and bottles from other cellars are excluded). A
     * null [cellarSlotIds] exports every bottle, whatever its status.
     */
    fun build(
        bottles: List<BottleDetail>,
        cellarSlotIds: Set<Long>? = null,
        maxRatingByBottleId: Map<Long, Double> = emptyMap(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): CellarCsvDocument {
        val selected = bottles
            .filter { detail ->
                cellarSlotIds == null || detail.slot?.id?.let { it in cellarSlotIds } == true
            }
            .sortedWith(rowComparator)
        val out = StringBuilder()
        out.append(BOM)
        out.append(HEADERS.joinToString(SEPARATOR.toString()))
        out.append(LINE_BREAK)
        for (detail in selected) {
            out.append(
                row(detail, maxRatingByBottleId[detail.bottle.id], zone)
                    .joinToString(SEPARATOR.toString()),
            )
            out.append(LINE_BREAK)
        }
        return CellarCsvDocument(out.toString(), selected.size)
    }

    private val rowComparator: Comparator<BottleDetail> =
        compareBy<BottleDetail> { Search.normalize(it.producer.name) }
            .thenBy { it.producer.name }
            .thenBy { Search.normalize(it.wine.name) }
            .thenBy { it.wine.name }
            .thenByDescending { it.vintage.year }
            .thenBy { it.bottle.id }

    private fun row(detail: BottleDetail, maxRating: Double?, zone: ZoneId): List<String> = listOf(
        escape(detail.producer.name),
        escape(detail.wine.name),
        escape(detail.wine.color.wire),
        detail.vintage.year.toString(),
        escape(detail.vintage.grapeVarieties),
        detail.vintage.drinkFromYear?.toString().orEmpty(),
        detail.vintage.drinkUntilYear?.toString().orEmpty(),
        escape(formatDate(detail.purchase.purchasedAt, zone)),
        escape(detail.purchase.vendor),
        formatNumber(detail.purchase.unitPrice),
        escape(detail.purchase.currency),
        detail.purchase.bottleSizeMl.toString(),
        escape(detail.bottle.status.wire),
        formatNumber(maxRating),
        escape(detail.bottle.notes),
        escape(detail.wine.appellation),
        escape(detail.producer.country),
        escape(detail.producer.region),
        escape(formatLocation(detail)),
    )

    private fun formatNumber(value: Double?): String {
        if (value == null) return ""
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }

    private fun formatDate(value: String, zone: ZoneId): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        Dates.parseDate(trimmed)?.let { return it.toString() }
        return Dates.parseTimestamp(trimmed)?.atZone(zone)?.toLocalDate()?.toString() ?: trimmed
    }

    private fun formatLocation(detail: BottleDetail): String {
        val location = detail.location ?: return ""
        return "${location.shelfName} · ${location.compartmentLabel} · " +
            "L${location.levelNumber + 1} ${location.row.wire} C${location.column + 1}"
    }

    /**
     * Escapes one CSV cell: doubles quotes and quotes the whole value when it
     * contains the separator, a double quote, LF or CR. Values starting with a
     * spreadsheet formula character are prefixed with an apostrophe, like the
     * Nextcloud export.
     */
    fun escape(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        var text = value
        if (text[0] in FORMULA_PREFIXES) text = "'$text"
        if (text.any { it == SEPARATOR || it == '"' || it == '\n' || it == '\r' }) {
            return "\"" + text.replace("\"", "\"\"") + "\""
        }
        return text
    }

    private const val FORMULA_PREFIXES = "=+-@\t\r"
}
