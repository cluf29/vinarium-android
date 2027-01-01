package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.ShelfKind
import org.json.JSONArray
import org.json.JSONObject

/** One server cellar entity (`GET/POST/PATCH /cellars`). */
internal data class RemoteCellar(
    val id: Long?,
    val uuid: String?,
    val name: String,
    val currency: String,
    val location: String?,
    val createdAt: String?,
)

/**
 * Pure mapping of the multi-cellar API (Vinarium 0.10.0). Kept free of
 * Android dependencies so request bodies and tolerant response parsing are
 * unit-tested on the JVM.
 */
internal object CellarApi {
    const val CELLARS_PATH = "/cellars"

    fun cellarPath(serverId: Long): String = "/cellars/$serverId"

    fun shelvesPath(serverId: Long): String = "/cellars/$serverId/shelves"

    /**
     * Body of `POST /cellars/{id}/shelves` (Vinarium 0.11.0+). Older servers
     * ignore `kind` without error; the next pull then falls back to `shelf`.
     */
    fun shelfCreateBody(
        name: String,
        compartmentCount: Int,
        levelsConfig: List<LevelConfig>,
        kind: ShelfKind = ShelfKind.SHELF,
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("compartmentCount", compartmentCount)
        put("levelsConfig", JSONArray().apply {
            levelsConfig.forEach { level ->
                put(JSONObject().apply {
                    put("columnsFront", level.columnsFront)
                    put("columnsBack", level.columnsBack ?: JSONObject.NULL)
                })
            }
        })
        put("kind", kind.wire)
    }

    /** Kind from a server shelf payload; pre-0.11 and invalid values fall back to `shelf`. */
    fun shelfKind(json: JSONObject): ShelfKind =
        ShelfKind.fromWireOrShelf(json.optStringOrNull("kind"))

    fun createBody(
        name: String,
        currency: String,
        uuid: String? = null,
        location: String? = null,
    ): JSONObject = JSONObject().apply {
        if (!uuid.isNullOrBlank()) put("uuid", uuid)
        put("name", name)
        put("currency", currency)
        if (location != null) put("location", location)
    }

    fun updateBody(
        name: String? = null,
        currency: String? = null,
        location: String? = null,
        updateLocation: Boolean = location != null,
    ): JSONObject = JSONObject().apply {
        if (name != null) put("name", name)
        if (currency != null) put("currency", currency)
        if (updateLocation) put("location", location ?: JSONObject.NULL)
    }

    /** Tolerant parse of a server cellar entity (pre-0.10 payload lacks currency/location). */
    fun parse(json: JSONObject): RemoteCellar = RemoteCellar(
        id = json.optLong("id", -1L).takeIf { it > 0L },
        uuid = json.optStringOrNull("uuid")?.trim()?.takeIf { it.isNotEmpty() },
        name = json.optStringOrNull("name") ?: "",
        currency = Currencies.sanitize(json.optStringOrNull("currency")),
        location = Validation.trimmedOrNull(json.optStringOrNull("location")),
        createdAt = json.optStringOrNull("createdAt")?.trim()?.takeIf { it.isNotEmpty() },
    )

    fun parseList(json: JSONObject): List<RemoteCellar> {
        val array = json.optJSONArray("cellars") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val cellar = parse(obj)
                if (cellar.id != null) add(cellar)
            }
        }
    }

    /** Normalized payload applied to the local mirror after an API write. */
    fun toServerJson(cellar: RemoteCellar): JSONObject = JSONObject().apply {
        cellar.id?.let { put("id", it) }
        cellar.uuid?.let { put("uuid", it) }
        put("name", cellar.name)
        put("currency", cellar.currency)
        if (cellar.location != null) put("location", cellar.location) else put("location", JSONObject.NULL)
        cellar.createdAt?.let { put("createdAt", it) }
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)
}
