package ch.cluf.vinarium.core

import java.util.Locale

/**
 * ISO-4217-style currency codes used by a cellar. A code is always three
 * uppercase ASCII letters (`^[A-Z]{3}$`); the default is [DEFAULT] (`EUR`).
 */
object Currencies {
    const val DEFAULT = "EUR"
    val SUGGESTED: List<String> = listOf("CHF", "EUR", "USD", "GBP")

    private val CODE_REGEX = Regex("^[A-Z]{3}$")

    /** Trims and uppercases [value], returning null when blank. */
    fun normalize(value: String?): String? =
        value?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    fun isValid(value: String?): Boolean {
        val normalized = normalize(value) ?: return false
        return CODE_REGEX.matches(normalized)
    }

    /** Validates an explicit code after trim/uppercase, or throws [ValidationException]. */
    fun requireValid(value: String?): String {
        val normalized = normalize(value) ?: throw ValidationException("currency is required")
        if (!CODE_REGEX.matches(normalized)) {
            throw ValidationException("currency must be a 3-letter ISO code (e.g. EUR)")
        }
        return normalized
    }

    /** Blank or absent currency means [DEFAULT]; a non-blank invalid code is rejected. */
    fun resolveOrDefault(value: String?): String =
        normalize(value)?.let { requireValid(it) } ?: DEFAULT

    /** Tolerant normalization for server/legacy values: absent or invalid falls back to [DEFAULT]. */
    fun sanitize(value: String?): String =
        normalize(value)?.takeIf { CODE_REGEX.matches(it) } ?: DEFAULT
}
