package ch.cluf.vinarium.data.db

import ch.cluf.vinarium.data.model.ShelfKind
import org.json.JSONObject

/**
 * Tolerant mapping of a server `shelf` JSON entity (camelCase) to local
 * columns. Pre-0.11 servers omit `kind` and unknown values are rejected:
 * both fall back to [ShelfKind.SHELF].
 */
object ShelfSync {
    fun kindFromServer(data: JSONObject): ShelfKind =
        ShelfKind.fromWireOrShelf(data.optStringOrNull("kind"))

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)
}
