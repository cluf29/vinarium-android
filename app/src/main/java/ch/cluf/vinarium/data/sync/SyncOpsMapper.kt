package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.outbox.OutboxOps
import org.json.JSONArray
import org.json.JSONObject

/** Resolves a local entity UUID to its server id (null when unknown). */
fun interface ServerIdLookup {
    fun serverId(entity: String, uuid: String): Long?
}

/** A concrete HTTP call produced from an outbox operation. */
sealed class OutboxCall {
    data class Json(
        val method: String,
        val path: String,
        val body: JSONObject? = null,
    ) : OutboxCall()

    data class PhotoUpload(
        val path: String,
        val localPath: String,
    ) : OutboxCall()
}

/** What to extract from the response body after a successful call. */
sealed class PostAction {
    data class EntityServerId(val entity: String, val uuid: String) : PostAction()
    data class PurchaseCreated(val purchaseUuid: String, val bottleUuids: List<String>) : PostAction()
    data class Consumed(val bottleUuid: String, val tastingUuid: String) : PostAction()
    data class TastingCreated(val tastingUuid: String) : PostAction()
    data class VintagePhotoUploaded(val vintageUuid: String, val side: String) : PostAction()
    data class TastingPhotosChanged(val tastingUuid: String, val localPath: String? = null) : PostAction()
    data object None : PostAction()
}

data class MappedOutboxOp(
    val call: OutboxCall,
    val postAction: PostAction = PostAction.None,
)

sealed class MapResult {
    data class Ok(val mapped: MappedOutboxOp) : MapResult()
    data class Rejected(val reason: String) : MapResult()
}

data class EntityServerIdUpdate(
    val entity: String,
    val uuid: String,
    val serverId: Long,
)

data class VintagePhotoFileUpdate(
    val vintageUuid: String,
    val side: String,
    val fileId: Long?,
)

data class TastingPhotoIdsUpdate(
    val tastingUuid: String,
    val fileIds: List<Long>,
    val localPath: String? = null,
)

/** Local updates derived from a successful HTTP response. */
data class ResponseUpdates(
    val serverIds: List<EntityServerIdUpdate> = emptyList(),
    val vintagePhoto: VintagePhotoFileUpdate? = null,
    val tastingPhotos: TastingPhotoIdsUpdate? = null,
)

/**
 * Pure mapping between outbox operations and Nextcloud Vinarium HTTP calls.
 * Request shapes mirror the server PHP controllers exactly.
 */
object SyncOpsMapper {

    private const val PRODUCER = "producer"
    private const val WINE = "wine"
    private const val VINTAGE = "vintage"
    private const val PURCHASE = "purchase"
    private const val BOTTLE = "bottle"
    private const val TASTING = "tasting"
    private const val SLOT = "slot"

    fun map(op: String, payload: JSONObject, lookup: ServerIdLookup): MapResult {
        return try {
            when (op) {
                OutboxOps.PRODUCER_CREATE -> {
                    val uuid = requireUuid(payload, "uuid")
                        ?: return MapResult.Rejected("uuid manquant")
                    val body = copyFields(payload, "uuid", "name", "country", "region", "website", "notes")
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/producers", body),
                            PostAction.EntityServerId(PRODUCER, uuid),
                        )
                    )
                }

                OutboxOps.PRODUCER_UPDATE ->
                    withServerId(payload, lookup, PRODUCER, "uuid") { _, id ->
                        val data = copyFields(payload, "name", "country", "region", "website", "notes")
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.Json("PATCH", "/producers/$id", JSONObject().put("data", data))
                            )
                        )
                    }

                OutboxOps.PRODUCER_DELETE ->
                    withServerId(payload, lookup, PRODUCER, "uuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/producers/$id")))
                    }

                OutboxOps.WINE_CREATE -> {
                    val uuid = requireUuid(payload, "uuid")
                        ?: return MapResult.Rejected("uuid manquant")
                    val producerUuid = requireUuid(payload, "producerUuid")
                        ?: return MapResult.Rejected("producerUuid manquant")
                    val producerId = lookup.serverId(PRODUCER, producerUuid)
                        ?: return MapResult.Rejected("producer introuvable côté serveur (uuid=$producerUuid)")
                    val body = JSONObject().apply {
                        put("uuid", uuid)
                        put("producerId", producerId)
                        put("name", payload.optString("name", ""))
                        put("color", payload.optString("color", ""))
                        put("data", copyFields(payload, "appellation", "notes", "barcode"))
                    }
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/wines", body),
                            PostAction.EntityServerId(WINE, uuid),
                        )
                    )
                }

                OutboxOps.WINE_UPDATE ->
                    withServerId(payload, lookup, WINE, "uuid") { _, id ->
                        val data = copyFields(payload, "name", "color", "appellation", "notes", "barcode")
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.Json("PATCH", "/wines/$id", JSONObject().put("data", data))
                            )
                        )
                    }

                OutboxOps.WINE_DELETE ->
                    withServerId(payload, lookup, WINE, "uuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/wines/$id")))
                    }

                OutboxOps.VINTAGE_CREATE -> {
                    val uuid = requireUuid(payload, "uuid")
                        ?: return MapResult.Rejected("uuid manquant")
                    val wineUuid = requireUuid(payload, "wineUuid")
                        ?: return MapResult.Rejected("wineUuid manquant")
                    val wineId = lookup.serverId(WINE, wineUuid)
                        ?: return MapResult.Rejected("wine introuvable côté serveur (uuid=$wineUuid)")
                    val data = copyFields(
                        payload,
                        "alcoholPercent", "grapeVarieties", "drinkFromYear", "drinkUntilYear",
                        "externalRating", "externalRatingSource", "description", "referenceUrl", "sweetness",
                    )
                    val body = JSONObject().apply {
                        put("uuid", uuid)
                        put("wineId", wineId)
                        put("year", payload.optInt("year", 0))
                        put("data", data)
                    }
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/vintages", body),
                            PostAction.EntityServerId(VINTAGE, uuid),
                        )
                    )
                }

                OutboxOps.VINTAGE_UPDATE ->
                    withServerId(payload, lookup, VINTAGE, "uuid") { _, id ->
                        val data = copyFields(
                            payload,
                            "year", "sweetness", "alcoholPercent", "grapeVarieties",
                            "drinkFromYear", "drinkUntilYear", "externalRating",
                            "externalRatingSource", "description", "referenceUrl",
                        )
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.Json("PATCH", "/vintages/$id", JSONObject().put("data", data))
                            )
                        )
                    }

                OutboxOps.VINTAGE_DELETE ->
                    withServerId(payload, lookup, VINTAGE, "uuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/vintages/$id")))
                    }

                OutboxOps.PURCHASE_CREATE -> {
                    val uuid = requireUuid(payload, "uuid")
                        ?: return MapResult.Rejected("uuid manquant")
                    val vintageUuid = requireUuid(payload, "vintageUuid")
                        ?: return MapResult.Rejected("vintageUuid manquant")
                    val vintageId = lookup.serverId(VINTAGE, vintageUuid)
                        ?: return MapResult.Rejected("vintage introuvable côté serveur (uuid=$vintageUuid)")
                    val bottleUuids = payload.optJSONArray("bottleUuids")?.let { array ->
                        buildList {
                            for (i in 0 until array.length()) {
                                array.optString(i, "").takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    } ?: emptyList()
                    val data = copyFields(
                        payload.optJSONObject("data") ?: JSONObject(),
                        "purchasedAt", "vendor", "unitPrice", "currency",
                        "quantity", "bottleSizeMl", "notes",
                    )
                    val body = JSONObject().apply {
                        put("uuid", uuid)
                        put("vintageId", vintageId)
                        put("bottleUuids", JSONArray(bottleUuids))
                        put("data", data)
                    }
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/purchases", body),
                            PostAction.PurchaseCreated(uuid, bottleUuids),
                        )
                    )
                }

                OutboxOps.PURCHASE_UPDATE ->
                    withServerId(payload, lookup, PURCHASE, "uuid") { _, id ->
                        val data = copyFields(
                            payload.optJSONObject("data") ?: JSONObject(),
                            "purchasedAt", "vendor", "unitPrice", "currency",
                            "quantity", "bottleSizeMl", "notes",
                        )
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.Json("PATCH", "/purchases/$id", JSONObject().put("data", data))
                            )
                        )
                    }

                OutboxOps.PURCHASE_DELETE ->
                    withServerId(payload, lookup, PURCHASE, "uuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/purchases/$id")))
                    }

                OutboxOps.BOTTLE_MOVE -> {
                    val bottleUuid = requireUuid(payload, "bottleUuid")
                        ?: return MapResult.Rejected("bottleUuid manquant")
                    val bottleId = lookup.serverId(BOTTLE, bottleUuid)
                        ?: return MapResult.Rejected("bottle introuvable côté serveur (uuid=$bottleUuid)")
                    val slotUuid = if (!payload.has("slotUuid") || payload.isNull("slotUuid")) {
                        null
                    } else {
                        payload.optString("slotUuid", "").trim().takeIf { it.isNotEmpty() }
                            ?: return MapResult.Rejected("slotUuid invalide")
                    }
                    val slotId: Long? = if (slotUuid == null) {
                        null
                    } else {
                        lookup.serverId(SLOT, slotUuid)
                            ?: return MapResult.Rejected("slot introuvable côté serveur (uuid=$slotUuid)")
                    }
                    val body = JSONObject().put("slotId", slotId ?: JSONObject.NULL)
                    MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/bottles/$bottleId/move", body)))
                }

                OutboxOps.BOTTLE_SWAP -> {
                    val bottleUuid = requireUuid(payload, "bottleUuid")
                        ?: return MapResult.Rejected("bottleUuid manquant")
                    val targetUuid = requireUuid(payload, "targetBottleUuid")
                        ?: return MapResult.Rejected("targetBottleUuid manquant")
                    val bottleId = lookup.serverId(BOTTLE, bottleUuid)
                        ?: return MapResult.Rejected("bottle introuvable côté serveur (uuid=$bottleUuid)")
                    val targetId = lookup.serverId(BOTTLE, targetUuid)
                        ?: return MapResult.Rejected("bottle cible introuvable côté serveur (uuid=$targetUuid)")
                    val body = JSONObject().put("targetBottleId", targetId)
                    MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/bottles/$bottleId/swap", body)))
                }

                OutboxOps.BOTTLE_RESTORE ->
                    withServerId(payload, lookup, BOTTLE, "bottleUuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/bottles/$id/restore", JSONObject())))
                    }

                OutboxOps.BOTTLE_GIFT ->
                    withServerId(payload, lookup, BOTTLE, "bottleUuid") { _, id ->
                        val body = copyFields(payload, "recipient", "date", "occasion")
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/bottles/$id/gift", body)))
                    }

                OutboxOps.BOTTLE_LOSE ->
                    withServerId(payload, lookup, BOTTLE, "bottleUuid") { _, id ->
                        val body = JSONObject()
                        copyField(body, payload, "date")
                        copyField(body, payload, "note", "reason")
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/bottles/$id/lose", body)))
                    }

                OutboxOps.BOTTLE_CONSUME -> {
                    val bottleUuid = requireUuid(payload, "bottleUuid")
                        ?: return MapResult.Rejected("bottleUuid manquant")
                    val tastingUuid = requireUuid(payload, "tastingUuid")
                        ?: return MapResult.Rejected("tastingUuid manquant")
                    val bottleId = lookup.serverId(BOTTLE, bottleUuid)
                        ?: return MapResult.Rejected("bottle introuvable côté serveur (uuid=$bottleUuid)")
                    val body = JSONObject().apply {
                        put("uuid", tastingUuid)
                        put("bottleId", bottleId)
                        put("data", tastingData(payload.optJSONObject("data") ?: JSONObject()))
                    }
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/bottles/$bottleId/consume", body),
                            PostAction.Consumed(bottleUuid, tastingUuid),
                        )
                    )
                }

                OutboxOps.BOTTLE_DELETE ->
                    withServerId(payload, lookup, BOTTLE, "bottleUuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/bottles/$id")))
                    }

                OutboxOps.TASTING_CREATE -> {
                    val uuid = requireUuid(payload, "uuid")
                        ?: return MapResult.Rejected("uuid manquant")
                    val bottleUuid = requireUuid(payload, "bottleUuid")
                        ?: return MapResult.Rejected("bottleUuid manquant")
                    val bottleId = lookup.serverId(BOTTLE, bottleUuid)
                        ?: return MapResult.Rejected("bottle introuvable côté serveur (uuid=$bottleUuid)")
                    val body = JSONObject().apply {
                        put("uuid", uuid)
                        put("bottleId", bottleId)
                        put("data", tastingData(payload.optJSONObject("data") ?: JSONObject()))
                    }
                    MapResult.Ok(
                        MappedOutboxOp(
                            OutboxCall.Json("POST", "/bottles/$bottleId/tastings", body),
                            PostAction.TastingCreated(uuid),
                        )
                    )
                }

                OutboxOps.TASTING_UPDATE ->
                    withServerId(payload, lookup, TASTING, "uuid") { _, id ->
                        val body = JSONObject().put(
                            "data",
                            tastingData(payload.optJSONObject("data") ?: JSONObject()),
                        )
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("PATCH", "/tastings/$id", body)))
                    }

                OutboxOps.TASTING_DELETE ->
                    withServerId(payload, lookup, TASTING, "uuid") { _, id ->
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/tastings/$id")))
                    }

                OutboxOps.VINTAGE_PHOTO_UPLOAD ->
                    withServerId(payload, lookup, VINTAGE, "vintageUuid") { uuid, id ->
                        val side = payload.optString("side", "").trim()
                        if (side != "front" && side != "back") {
                            return MapResult.Rejected("side invalide (attendu front|back)")
                        }
                        val localPath = payload.optString("localPath", "").trim()
                        if (localPath.isEmpty()) return MapResult.Rejected("localPath manquant")
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.PhotoUpload("/vintages/$id/photo/$side", localPath),
                                PostAction.VintagePhotoUploaded(uuid, side),
                            )
                        )
                    }

                OutboxOps.VINTAGE_PHOTO_DELETE ->
                    withServerId(payload, lookup, VINTAGE, "vintageUuid") { _, id ->
                        val side = payload.optString("side", "").trim()
                        if (side != "front" && side != "back") {
                            return MapResult.Rejected("side invalide (attendu front|back)")
                        }
                        MapResult.Ok(MappedOutboxOp(OutboxCall.Json("DELETE", "/vintages/$id/photo/$side")))
                    }

                OutboxOps.TASTING_PHOTO_UPLOAD ->
                    withServerId(payload, lookup, TASTING, "tastingUuid") { uuid, id ->
                        val localPath = payload.optString("localPath", "").trim()
                        if (localPath.isEmpty()) return MapResult.Rejected("localPath manquant")
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.PhotoUpload("/tastings/$id/photo", localPath),
                                PostAction.TastingPhotosChanged(uuid, localPath),
                            )
                        )
                    }

                OutboxOps.TASTING_PHOTO_DELETE ->
                    withServerId(payload, lookup, TASTING, "tastingUuid") { uuid, id ->
                        val fileId = payload.optLong("fileId", -1L)
                        if (fileId <= 0L) return MapResult.Rejected("fileId manquant")
                        MapResult.Ok(
                            MappedOutboxOp(
                                OutboxCall.Json("DELETE", "/tastings/$id/photo/$fileId"),
                                PostAction.TastingPhotosChanged(uuid, null),
                            )
                        )
                    }

                else -> MapResult.Rejected("opération inconnue: $op")
            }
        } catch (e: Exception) {
            MapResult.Rejected("payload invalide: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Extracts local updates from a successful response body (tolerant). */
    fun parseResponse(action: PostAction, response: JSONObject?): ResponseUpdates {
        if (action is PostAction.None || response == null) return ResponseUpdates()
        return when (action) {
            is PostAction.EntityServerId -> {
                val id = response.optLong("id", -1L)
                if (id <= 0L) ResponseUpdates()
                else ResponseUpdates(
                    serverIds = listOf(EntityServerIdUpdate(action.entity, action.uuid, id))
                )
            }

            is PostAction.PurchaseCreated -> {
                val updates = mutableListOf<EntityServerIdUpdate>()
                val purchase = response.optJSONObject("purchase")
                val purchaseId = purchase?.optLong("id", -1L) ?: -1L
                if (purchaseId > 0L) {
                    updates.add(EntityServerIdUpdate(PURCHASE, action.purchaseUuid, purchaseId))
                }
                val bottles = response.optJSONArray("bottles") ?: JSONArray()
                for (i in 0 until bottles.length()) {
                    val bottle = bottles.optJSONObject(i) ?: continue
                    val bottleId = bottle.optLong("id", -1L)
                    if (bottleId <= 0L) continue
                    val uuid = bottle.optString("uuid", "").trim()
                        .takeIf { it.isNotEmpty() }
                        ?: action.bottleUuids.getOrNull(i)
                        ?: continue
                    updates.add(EntityServerIdUpdate(BOTTLE, uuid, bottleId))
                }
                ResponseUpdates(serverIds = updates)
            }

            is PostAction.Consumed -> {
                val updates = mutableListOf<EntityServerIdUpdate>()
                val bottle = response.optJSONObject("bottle")
                val bottleId = bottle?.optLong("id", -1L) ?: -1L
                if (bottleId > 0L && action.bottleUuid.isNotBlank()) {
                    updates.add(EntityServerIdUpdate(BOTTLE, action.bottleUuid, bottleId))
                }
                val tasting = response.optJSONObject("tasting")
                val tastingId = tasting?.optLong("id", -1L) ?: -1L
                if (tastingId > 0L) {
                    updates.add(EntityServerIdUpdate(TASTING, action.tastingUuid, tastingId))
                }
                ResponseUpdates(serverIds = updates)
            }

            is PostAction.TastingCreated -> {
                val tasting = response.optJSONObject("tasting") ?: response
                val id = tasting.optLong("id", -1L)
                if (id <= 0L) ResponseUpdates()
                else ResponseUpdates(
                    serverIds = listOf(EntityServerIdUpdate(TASTING, action.tastingUuid, id))
                )
            }

            is PostAction.VintagePhotoUploaded -> {
                val fileId = response.optLong("fileId", -1L)
                if (fileId <= 0L) {
                    ResponseUpdates()
                } else {
                    val side = response.optString("side", "").trim()
                        .takeIf { it.isNotEmpty() }
                        ?: action.side
                    ResponseUpdates(
                        vintagePhoto = VintagePhotoFileUpdate(action.vintageUuid, side, fileId)
                    )
                }
            }

            is PostAction.TastingPhotosChanged -> {
                val array = response.optJSONArray("photo_file_ids")
                    ?: response.optJSONArray("photoFileIds")
                    ?: return ResponseUpdates()
                val ids = buildList {
                    for (i in 0 until array.length()) {
                        val id = array.optLong(i, -1L)
                        if (id > 0L) add(id)
                    }
                }
                ResponseUpdates(
                    tastingPhotos = TastingPhotoIdsUpdate(
                        tastingUuid = action.tastingUuid,
                        fileIds = ids,
                        localPath = action.localPath,
                    )
                )
            }

            PostAction.None -> ResponseUpdates()
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private inline fun withServerId(
        payload: JSONObject,
        lookup: ServerIdLookup,
        entity: String,
        uuidKey: String,
        block: (uuid: String, serverId: Long) -> MapResult,
    ): MapResult {
        val uuid = requireUuid(payload, uuidKey)
            ?: return MapResult.Rejected("$uuidKey manquant")
        val serverId = lookup.serverId(entity, uuid)
            ?: return MapResult.Rejected("$entity introuvable côté serveur (uuid=$uuid)")
        return block(uuid, serverId)
    }

    private fun requireUuid(payload: JSONObject, key: String): String? {
        if (!payload.has(key) || payload.isNull(key)) return null
        val value = payload.optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() }
    }

    private fun tastingData(source: JSONObject): JSONObject = copyFields(
        source,
        "tastedAt", "rating", "notes", "occasion", "companions", "wouldRebuy",
    )

    private fun copyFields(source: JSONObject, vararg keys: String): JSONObject =
        JSONObject().also { target ->
            for (key in keys) copyField(target, source, key)
        }

    private fun copyField(
        target: JSONObject,
        source: JSONObject,
        key: String,
        targetKey: String = key,
    ) {
        if (!source.has(key) || source.isNull(key)) {
            target.put(targetKey, JSONObject.NULL)
        } else {
            target.put(targetKey, source.get(key))
        }
    }
}
