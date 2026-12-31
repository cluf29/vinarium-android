package ch.cluf.vinarium.data.net

import ch.cluf.vinarium.BuildConfig
import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.data.model.WineColor
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Fields mapped from an Open Food Facts product; nothing is invented. */
data class OpenFoodFactsProduct(
    val name: String?,
    val producer: String?,
    val color: WineColor?,
    val imageUrl: String?,
)

sealed interface OpenFoodFactsResult {
    data class Found(val product: OpenFoodFactsProduct) : OpenFoodFactsResult
    data object NotFound : OpenFoodFactsResult
    data object InvalidCode : OpenFoodFactsResult
    data object Failed : OpenFoodFactsResult
}

/** Pure JSON mapping, testable on the JVM without network. */
object OpenFoodFactsParser {
    fun parseResponse(httpStatus: Int, body: String?): OpenFoodFactsResult {
        if (httpStatus == 404) return OpenFoodFactsResult.NotFound
        if (httpStatus !in 200..299) return OpenFoodFactsResult.Failed
        val root = try {
            JSONObject(body.orEmpty())
        } catch (_: Exception) {
            return OpenFoodFactsResult.Failed
        }
        if (root.optInt("status", 0) != 1) return OpenFoodFactsResult.NotFound
        val product = root.optJSONObject("product") ?: return OpenFoodFactsResult.Failed
        return OpenFoodFactsResult.Found(mapProduct(product))
    }

    fun mapProduct(product: JSONObject): OpenFoodFactsProduct {
        val name = product.optString("product_name").trim()
            .takeIf { it.isNotEmpty() }
            ?.take(Validation.NAME_MAX)
        val producer = product.optString("brands")
            .split(',')
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(Validation.NAME_MAX)
        val categories = buildList {
            val raw = product.optString("categories").trim()
            if (raw.isNotEmpty()) add(raw)
            val tags: JSONArray? = product.optJSONArray("categories_tags")
            if (tags != null) {
                for (i in 0 until tags.length()) {
                    val tag = tags.optString(i).trim()
                    if (tag.isNotEmpty()) add(tag)
                }
            }
        }
        return OpenFoodFactsProduct(
            name = name,
            producer = producer,
            color = colorFromCategories(categories),
            imageUrl = httpsUrlOrNull(product.optString("image_front_url")),
        )
    }

    internal fun colorFromCategories(categories: List<String>): WineColor? {
        if (categories.isEmpty()) return null
        val text = categories.joinToString(" | ")
            .lowercase()
            .replace('-', ' ')
            .replace('_', ' ')
        fun containsAny(vararg terms: String): Boolean = terms.any { it in text }
        return when {
            containsAny(
                "sparkling", "champagne", "cremant", "crémant", "prosecco", "cava",
                "spumante", "mousseux", "pétillant", "petillant", "sekt",
            ) -> WineColor.SPARKLING
            containsAny(
                "fortified", "port wine", "sherry", "xérès", "xeres", "madeira", "madère",
                "marsala", "vin doux naturel", "vins doux naturels", "banyuls", "maury",
            ) -> WineColor.FORTIFIED
            containsAny(
                "dessert wine", "liquoreux", "sauternes", "monbazillac", "tokaji",
                "vin de liqueur", "vins de liqueur",
            ) -> WineColor.DESSERT
            containsAny(
                "rosé", "rose wine", "rose wines", "vin rosé", "vin rose",
                "vins rosés", "vins roses", "rosado", "rosada", "rosato",
            ) -> WineColor.ROSE
            containsAny(
                "red wine", "red wines", "vin rouge", "vins rouges", "rotwein",
                "vino rosso", "vino tinto",
            ) -> WineColor.RED
            containsAny(
                "white wine", "white wines", "vin blanc", "vins blancs", "weisswein",
                "weißwein", "vino bianco", "vino blanco",
            ) -> WineColor.WHITE
            else -> null
        }
    }
}

private const val MAX_IMAGE_URL_LENGTH = 2048

/** Returns [raw] only when it is an absolute HTTPS URL with a host. */
internal fun httpsUrlOrNull(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.length > MAX_IMAGE_URL_LENGTH) return null
    val uri = try {
        URI(value)
    } catch (_: Exception) {
        return null
    }
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) return null
    return value
}

/**
 * Minimal Open Food Facts client (HTTPS only, [HttpURLConnection] + org.json).
 * The lookup is only called from an explicit user action in the scan flow and
 * sends nothing but the barcode. No data is logged.
 */
class OpenFoodFactsClient(
    private val userAgent: String = defaultUserAgent(),
) {
    fun lookup(ean: String): OpenFoodFactsResult {
        val code = ean.trim()
        if (!Validation.isLookupableBarcode(code)) return OpenFoodFactsResult.InvalidCode
        var conn: HttpURLConnection? = null
        return try {
            conn = openGet(productUrl(code), "application/json")
            val status = conn.responseCode
            val body = if (status in 200..299) {
                conn.inputStream.use { readLimited(it, MAX_JSON_BYTES) }
                    .toString(Charsets.UTF_8)
            } else {
                null
            }
            OpenFoodFactsParser.parseResponse(status, body)
        } catch (_: Exception) {
            OpenFoodFactsResult.Failed
        } finally {
            conn?.disconnect()
        }
    }

    /** Downloads a product photo over HTTPS; returns null on any failure. */
    fun downloadImage(url: String): ByteArray? {
        val safeUrl = httpsUrlOrNull(url) ?: return null
        var conn: HttpURLConnection? = null
        return try {
            conn = openGet(safeUrl, "image/*")
            val status = conn.responseCode
            if (status in 200..299) {
                conn.inputStream.use { readLimited(it, MAX_IMAGE_BYTES) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun openGet(url: String, accept: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.useCaches = false
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", userAgent)
        return conn
    }

    companion object {
        const val BASE_URL = "https://world.openfoodfacts.org"
        const val TIMEOUT_MS = 10_000
        const val MAX_JSON_BYTES = 512 * 1024
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        private const val PRODUCT_FIELDS =
            "product_name,brands,categories,categories_tags,quantity,image_front_url,code"

        fun productUrl(ean: String): String =
            "$BASE_URL/api/v2/product/$ean.json?fields=$PRODUCT_FIELDS"

        fun defaultUserAgent(version: String = BuildConfig.VERSION_NAME): String =
            "Vinarium/$version (Android; https://github.com/cluf29/vinarium-android)"
    }
}

private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) throw java.io.IOException("Response too large")
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
