package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.ProducerInput
import ch.cluf.vinarium.data.model.PurchaseInput
import ch.cluf.vinarium.data.model.TastingInput
import ch.cluf.vinarium.data.model.VintageInput
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.model.WineInput
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToLong

class ValidationException(message: String) : IllegalArgumentException(message)

class NotFoundException(message: String) : NoSuchElementException(message)

class SlotOccupiedException(message: String) : IllegalStateException(message)

/** Validated, trimmed fields ready to be written. */
data class CleanProducer(
    val name: String,
    val country: String?,
    val region: String?,
    val website: String?,
    val notes: String?,
)

data class CleanWine(
    val name: String,
    val color: WineColor,
    val appellation: String?,
    val notes: String?,
    val barcode: String?,
)

data class CleanVintage(
    val year: Int,
    val sweetness: ch.cluf.vinarium.data.model.Sweetness?,
    val alcoholPercent: Double?,
    val grapeVarieties: String?,
    val drinkFromYear: Int?,
    val drinkUntilYear: Int?,
    val externalRating: Double?,
    val externalRatingSource: String?,
    val description: String?,
    val referenceUrl: String?,
)

data class CleanPurchase(
    val purchasedAt: String?,
    val vendor: String?,
    val unitPrice: Double?,
    val currency: String?,
    val quantity: Int,
    val bottleSizeMl: Int,
    val notes: String?,
)

data class CleanTasting(
    val tastedAt: String?,
    val rating: Double?,
    val notes: String?,
    val occasion: String?,
    val companions: String?,
    val wouldRebuy: Boolean?,
)

/**
 * Field limits and business rules mirrored from the Nextcloud Vinarium server
 * (FieldLimits + service validations), plus the stricter 0.5-step rating rule.
 */
object Validation {
    const val NAME_MAX = 255
    const val TEXT_MAX = 10_000
    const val COUNTRY_MAX = 100
    const val WEBSITE_MAX = 500
    const val REFERENCE_URL_MAX = 500
    const val EXTERNAL_RATING_SOURCE_MAX = 100
    const val BARCODE_MAX = 32
    const val CURRENCY_MAX = 3
    const val COMPANIONS_MAX = 500

    const val RATING_MIN = 0.5
    const val RATING_MAX = 10.0
    const val MIN_YEAR = 1900
    const val MAX_VINTAGE_YEAR_OFFSET = 2
    const val MAX_DRINK_YEAR_OFFSET = 50
    const val MAX_QUANTITY = 500

    val ALLOWED_BOTTLE_SIZES_ML: List<Int> = listOf(375, 500, 750, 1000, 1500, 3000)

    private val URL_PREFIX_REGEX = Regex("""^https?://""", RegexOption.IGNORE_CASE)

    fun trimmedOrNull(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        return trimmed.ifEmpty { null }
    }

    fun requireName(value: String, field: String = "name", max: Int = NAME_MAX): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) throw ValidationException("$field is required")
        checkLength(trimmed, field, max)
        return trimmed
    }

    fun checkLength(value: String?, field: String, max: Int) {
        if (value != null && value.length > max) {
            throw ValidationException("$field must be at most $max characters")
        }
    }

    fun checkOptionalUrl(value: String?, field: String, max: Int = WEBSITE_MAX) {
        if (value.isNullOrEmpty()) return
        checkLength(value, field, max)
        if (!URL_PREFIX_REGEX.containsMatchIn(value)) {
            throw ValidationException("$field must start with http:// or https://")
        }
    }

    private val LOOKUP_BARCODE_LENGTHS = setOf(8, 12, 13, 14)

    /**
     * Whether [value] looks like an EAN-8, UPC-A, EAN-13 or ITF-14 barcode
     * accepted by online lookups (digits only; no checksum check).
     */
    fun isLookupableBarcode(value: String?): Boolean {
        val code = value?.trim().orEmpty()
        return code.length in LOOKUP_BARCODE_LENGTHS && code.all { it in '0'..'9' }
    }

    fun checkRating(rating: Double?, field: String = "rating") {
        if (rating == null) return
        if (rating.isNaN() || rating.isInfinite()) {
            throw ValidationException("$field must be a finite number")
        }
        if (rating < RATING_MIN || rating > RATING_MAX) {
            throw ValidationException("$field must be between 0.5 and 10.0")
        }
        val doubled = rating * 2.0
        if (abs(doubled - doubled.roundToLong()) > 1e-9) {
            throw ValidationException("$field must be a multiple of 0.5")
        }
    }

    fun checkVintageYear(year: Int, currentYear: Int) {
        val maxYear = currentYear + MAX_VINTAGE_YEAR_OFFSET
        if (year < MIN_YEAR || year > maxYear) {
            throw ValidationException("Invalid vintage year: $year (expected $MIN_YEAR..$maxYear)")
        }
    }

    fun checkDrinkYear(year: Int, currentYear: Int, field: String) {
        val maxYear = currentYear + MAX_DRINK_YEAR_OFFSET
        if (year < MIN_YEAR || year > maxYear) {
            throw ValidationException("Invalid $field: $year (expected $MIN_YEAR..$maxYear)")
        }
    }

    fun checkDrinkWindow(drinkFromYear: Int?, drinkUntilYear: Int?) {
        if (drinkFromYear != null && drinkUntilYear != null && drinkFromYear > drinkUntilYear) {
            throw ValidationException("drinkFromYear must not be greater than drinkUntilYear")
        }
    }

    fun checkAlcoholPercent(percent: Double?) {
        if (percent == null) return
        if (percent.isNaN() || percent.isInfinite() || percent < 0.0 || percent > 100.0) {
            throw ValidationException("alcoholPercent must be between 0 and 100")
        }
    }

    fun checkExternalRating(rating: Double?) {
        if (rating == null) return
        if (rating.isNaN() || rating.isInfinite() || rating < 0.0 || rating > 100.0) {
            throw ValidationException("externalRating must be between 0 and 100")
        }
    }

    fun checkQuantity(quantity: Int) {
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw ValidationException("quantity must be between 1 and $MAX_QUANTITY")
        }
    }

    fun checkBottleSize(sizeMl: Int) {
        if (sizeMl !in ALLOWED_BOTTLE_SIZES_ML) {
            throw ValidationException("bottleSizeMl must be one of $ALLOWED_BOTTLE_SIZES_ML")
        }
    }

    fun checkCurrency(currency: String?) {
        checkLength(currency, "currency", CURRENCY_MAX)
    }

    fun checkDate(value: String, field: String) {
        if (!Dates.isDate(value)) {
            throw ValidationException("$field must be a YYYY-MM-DD date")
        }
    }

    fun checkTimestamp(value: String, field: String) {
        if (!Dates.isTimestamp(value)) {
            throw ValidationException("$field must be an ISO-8601 timestamp")
        }
    }

    fun checkNotFutureTasting(timestamp: String, now: Instant) {
        if (!Dates.isNotInFuture(timestamp, now)) {
            throw ValidationException("Tasting date cannot be in the future")
        }
    }

    fun cleanProducer(input: ProducerInput): CleanProducer {
        val name = requireName(input.name, "name")
        val country = trimmedOrNull(input.country)
        checkLength(country, "country", COUNTRY_MAX)
        val region = trimmedOrNull(input.region)
        checkLength(region, "region", NAME_MAX)
        val website = trimmedOrNull(input.website)
        checkOptionalUrl(website, "website", WEBSITE_MAX)
        val notes = input.notes
        checkLength(notes, "notes", TEXT_MAX)
        return CleanProducer(name, country, region, website, notes)
    }

    fun cleanWine(input: WineInput): CleanWine {
        val name = requireName(input.name, "name")
        val appellation = trimmedOrNull(input.appellation)
        checkLength(appellation, "appellation", NAME_MAX)
        checkLength(input.notes, "notes", TEXT_MAX)
        val barcode = trimmedOrNull(input.barcode)
        checkLength(barcode, "barcode", BARCODE_MAX)
        return CleanWine(name, input.color, appellation, input.notes, barcode)
    }

    fun cleanVintage(input: VintageInput, currentYear: Int): CleanVintage {
        checkVintageYear(input.year, currentYear)
        checkAlcoholPercent(input.alcoholPercent)
        val grapeVarieties = input.grapeVarieties
        checkLength(grapeVarieties, "grapeVarieties", TEXT_MAX)
        input.drinkFromYear?.let { checkDrinkYear(it, currentYear, "drinkFromYear") }
        input.drinkUntilYear?.let { checkDrinkYear(it, currentYear, "drinkUntilYear") }
        checkDrinkWindow(input.drinkFromYear, input.drinkUntilYear)
        checkExternalRating(input.externalRating)
        val source = trimmedOrNull(input.externalRatingSource)
        checkLength(source, "externalRatingSource", EXTERNAL_RATING_SOURCE_MAX)
        checkLength(input.description, "description", TEXT_MAX)
        val referenceUrl = trimmedOrNull(input.referenceUrl)
        checkOptionalUrl(referenceUrl, "referenceUrl", REFERENCE_URL_MAX)
        return CleanVintage(
            year = input.year,
            sweetness = input.sweetness,
            alcoholPercent = input.alcoholPercent,
            grapeVarieties = grapeVarieties,
            drinkFromYear = input.drinkFromYear,
            drinkUntilYear = input.drinkUntilYear,
            externalRating = input.externalRating,
            externalRatingSource = source,
            description = input.description,
            referenceUrl = referenceUrl,
        )
    }

    /**
     * Validates purchase business fields. [resolvePurchasedAt] turns the raw
     * input into a normalized UTC timestamp (or null when absent). Dates must
     * be `YYYY-MM-DD` or ISO-8601 timestamps.
     */
    fun cleanPurchase(
        input: PurchaseInput,
        normalizeTimestamp: (String) -> String?,
    ): CleanPurchase {
        checkQuantity(input.quantity)
        checkBottleSize(input.bottleSizeMl)
        val rawDate = input.purchasedAt?.trim()
        val purchasedAt = if (rawDate.isNullOrEmpty()) null else {
            normalizeTimestamp(rawDate)
                ?: throw ValidationException("purchasedAt must be a YYYY-MM-DD date or ISO-8601 timestamp")
        }
        if (input.unitPrice != null) {
            if (input.unitPrice.isNaN() || input.unitPrice.isInfinite() || input.unitPrice < 0.0) {
                throw ValidationException("unitPrice must be a non-negative number")
            }
        }
        val vendor = trimmedOrNull(input.vendor)
        checkLength(vendor, "vendor", NAME_MAX)
        val currency = trimmedOrNull(input.currency)
        checkCurrency(currency)
        checkLength(input.notes, "notes", TEXT_MAX)
        return CleanPurchase(
            purchasedAt = purchasedAt,
            vendor = vendor,
            unitPrice = input.unitPrice,
            currency = currency,
            quantity = input.quantity,
            bottleSizeMl = input.bottleSizeMl,
            notes = input.notes,
        )
    }

    /**
     * Validates tasting fields. [normalizeTimestamp] normalizes the raw tastedAt
     * (or null when blank); [now] guards against future dates.
     */
    fun cleanTasting(
        input: TastingInput,
        normalizeTimestamp: (String) -> String?,
        now: Instant,
    ): CleanTasting {
        val rawDate = input.tastedAt?.trim()
        val tastedAt = if (rawDate.isNullOrEmpty()) null else {
            normalizeTimestamp(rawDate)
                ?: throw ValidationException("tastedAt must be a YYYY-MM-DD date or ISO-8601 timestamp")
        }
        tastedAt?.let { checkNotFutureTasting(it, now) }
        checkRating(input.rating, "rating")
        checkLength(input.notes, "notes", TEXT_MAX)
        val occasion = trimmedOrNull(input.occasion)
        checkLength(occasion, "occasion", NAME_MAX)
        val companions = trimmedOrNull(input.companions)
        checkLength(companions, "companions", COMPANIONS_MAX)
        return CleanTasting(
            tastedAt = tastedAt,
            rating = input.rating,
            notes = input.notes,
            occasion = occasion,
            companions = companions,
            wouldRebuy = input.wouldRebuy,
        )
    }
}
