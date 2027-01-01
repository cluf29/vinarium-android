package ch.cluf.vinarium.data.db

import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Validation
import org.json.JSONObject

/** Normalized server `cellar` payload fields. */
data class ServerCellarFields(
    val name: String,
    val currency: String,
    val location: String?,
    val createdAt: String,
)

/**
 * Tolerant mapping of a server `cellar` JSON entity (camelCase) to local
 * columns. Pre-0.10 servers omit `currency` and `location`: currency falls
 * back to `EUR` and location to null so the pull never fails.
 */
object CellarSync {
    fun fromServer(data: JSONObject, now: String): ServerCellarFields = ServerCellarFields(
        name = data.optStringOrNull("name") ?: "",
        currency = Currencies.sanitize(data.optStringOrNull("currency")),
        location = Validation.trimmedOrNull(data.optStringOrNull("location")),
        createdAt = data.optStringOrNull("createdAt") ?: now,
    )

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)
}
