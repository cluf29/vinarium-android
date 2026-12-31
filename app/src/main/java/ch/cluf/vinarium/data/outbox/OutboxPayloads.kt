package ch.cluf.vinarium.data.outbox

import ch.cluf.vinarium.data.model.Bottle
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import org.json.JSONArray
import org.json.JSONObject

/** Outbox operation names (contract with the Nextcloud sync agent). */
object OutboxOps {
    const val PRODUCER_CREATE = "producer_create"
    const val PRODUCER_UPDATE = "producer_update"
    const val PRODUCER_DELETE = "producer_delete"

    const val WINE_CREATE = "wine_create"
    const val WINE_UPDATE = "wine_update"
    const val WINE_DELETE = "wine_delete"

    const val VINTAGE_CREATE = "vintage_create"
    const val VINTAGE_UPDATE = "vintage_update"
    const val VINTAGE_DELETE = "vintage_delete"

    const val PURCHASE_CREATE = "purchase_create"
    const val PURCHASE_UPDATE = "purchase_update"
    const val PURCHASE_DELETE = "purchase_delete"

    const val BOTTLE_MOVE = "bottle_move"
    const val BOTTLE_SWAP = "bottle_swap"
    const val BOTTLE_RESTORE = "bottle_restore"
    const val BOTTLE_GIFT = "bottle_gift"
    const val BOTTLE_LOSE = "bottle_lose"
    const val BOTTLE_CONSUME = "bottle_consume"
    const val BOTTLE_DELETE = "bottle_delete"

    const val TASTING_CREATE = "tasting_create"
    const val TASTING_UPDATE = "tasting_update"
    const val TASTING_DELETE = "tasting_delete"

    const val VINTAGE_PHOTO_UPLOAD = "vintage_photo_upload"
    const val VINTAGE_PHOTO_DELETE = "vintage_photo_delete"
    const val TASTING_PHOTO_UPLOAD = "tasting_photo_upload"
    const val TASTING_PHOTO_DELETE = "tasting_photo_delete"
}

/**
 * JSON payload builders for outbox rows. All references between entities use
 * UUIDs (never server ids).
 */
object OutboxPayloads {
    private fun putNullable(obj: JSONObject, key: String, value: Any?): JSONObject {
        obj.put(key, value ?: JSONObject.NULL)
        return obj
    }

    fun producerCreate(p: Producer): JSONObject = JSONObject().apply {
        put("uuid", p.uuid)
        put("name", p.name)
        putNullable(this, "country", p.country)
        putNullable(this, "region", p.region)
        putNullable(this, "website", p.website)
        putNullable(this, "notes", p.notes)
    }

    /** Full mutable state of the producer (the sync layer applies it as a patch). */
    fun producerUpdate(p: Producer): JSONObject = producerCreate(p)

    fun producerDelete(uuid: String): JSONObject = JSONObject().put("uuid", uuid)

    fun wineCreate(w: Wine, producerUuid: String): JSONObject = JSONObject().apply {
        put("uuid", w.uuid)
        put("producerUuid", producerUuid)
        put("name", w.name)
        put("color", w.color.wire)
        putNullable(this, "appellation", w.appellation)
        putNullable(this, "notes", w.notes)
        putNullable(this, "barcode", w.barcode)
    }

    fun wineUpdate(w: Wine): JSONObject = JSONObject().apply {
        put("uuid", w.uuid)
        put("name", w.name)
        put("color", w.color.wire)
        putNullable(this, "appellation", w.appellation)
        putNullable(this, "notes", w.notes)
        putNullable(this, "barcode", w.barcode)
    }

    fun wineDelete(uuid: String): JSONObject = JSONObject().put("uuid", uuid)

    fun vintageCreate(v: Vintage, wineUuid: String): JSONObject = JSONObject().apply {
        put("uuid", v.uuid)
        put("wineUuid", wineUuid)
        put("year", v.year)
        putNullable(this, "sweetness", v.sweetness?.wire)
        putNullable(this, "alcoholPercent", v.alcoholPercent)
        putNullable(this, "grapeVarieties", v.grapeVarieties)
        putNullable(this, "drinkFromYear", v.drinkFromYear)
        putNullable(this, "drinkUntilYear", v.drinkUntilYear)
        putNullable(this, "externalRating", v.externalRating)
        putNullable(this, "externalRatingSource", v.externalRatingSource)
        putNullable(this, "description", v.description)
        putNullable(this, "referenceUrl", v.referenceUrl)
    }

    /** Mutable fields only; photo references travel through vintage_photo_* ops. */
    fun vintageUpdate(v: Vintage): JSONObject = JSONObject().apply {
        put("uuid", v.uuid)
        put("year", v.year)
        putNullable(this, "sweetness", v.sweetness?.wire)
        putNullable(this, "alcoholPercent", v.alcoholPercent)
        putNullable(this, "grapeVarieties", v.grapeVarieties)
        putNullable(this, "drinkFromYear", v.drinkFromYear)
        putNullable(this, "drinkUntilYear", v.drinkUntilYear)
        putNullable(this, "externalRating", v.externalRating)
        putNullable(this, "externalRatingSource", v.externalRatingSource)
        putNullable(this, "description", v.description)
        putNullable(this, "referenceUrl", v.referenceUrl)
    }

    fun vintageDelete(uuid: String): JSONObject = JSONObject().put("uuid", uuid)

    fun purchaseData(p: Purchase): JSONObject = JSONObject().apply {
        put("purchasedAt", p.purchasedAt)
        putNullable(this, "vendor", p.vendor)
        putNullable(this, "unitPrice", p.unitPrice)
        putNullable(this, "currency", p.currency)
        put("quantity", p.quantity)
        put("bottleSizeMl", p.bottleSizeMl)
        putNullable(this, "notes", p.notes)
    }

    fun purchaseCreate(p: Purchase, vintageUuid: String, bottleUuids: List<String>): JSONObject =
        JSONObject().apply {
            put("uuid", p.uuid)
            put("vintageUuid", vintageUuid)
            put("bottleUuids", JSONArray(bottleUuids))
            put("data", purchaseData(p))
        }

    fun purchaseUpdate(p: Purchase): JSONObject = JSONObject().apply {
        put("uuid", p.uuid)
        put("data", purchaseData(p))
    }

    fun purchaseDelete(uuid: String): JSONObject = JSONObject().put("uuid", uuid)

    fun bottleMove(bottleUuid: String, slotUuid: String?): JSONObject = JSONObject().apply {
        put("bottleUuid", bottleUuid)
        putNullable(this, "slotUuid", slotUuid)
    }

    fun bottleSwap(bottleUuid: String, targetBottleUuid: String): JSONObject = JSONObject().apply {
        put("bottleUuid", bottleUuid)
        put("targetBottleUuid", targetBottleUuid)
    }

    fun bottleRestore(bottleUuid: String): JSONObject = JSONObject().put("bottleUuid", bottleUuid)

    fun bottleGift(
        bottleUuid: String,
        recipient: String,
        date: String,
        occasion: String?,
    ): JSONObject = JSONObject().apply {
        put("bottleUuid", bottleUuid)
        put("recipient", recipient)
        put("date", date)
        putNullable(this, "occasion", occasion)
    }

    fun bottleLose(bottleUuid: String, date: String, note: String?): JSONObject =
        JSONObject().apply {
            put("bottleUuid", bottleUuid)
            put("date", date)
            putNullable(this, "note", note)
        }

    fun tastingData(t: Tasting): JSONObject = JSONObject().apply {
        put("tastedAt", t.tastedAt)
        putNullable(this, "rating", t.rating)
        putNullable(this, "notes", t.notes)
        putNullable(this, "occasion", t.occasion)
        putNullable(this, "companions", t.companions)
        putNullable(this, "wouldRebuy", t.wouldRebuy)
    }

    fun bottleConsume(bottleUuid: String, tastingUuid: String, t: Tasting): JSONObject =
        JSONObject().apply {
            put("bottleUuid", bottleUuid)
            put("tastingUuid", tastingUuid)
            put("data", tastingData(t))
        }

    fun bottleDelete(bottleUuid: String): JSONObject =
        JSONObject().put("bottleUuid", bottleUuid)

    fun tastingCreate(t: Tasting, bottleUuid: String): JSONObject = JSONObject().apply {
        put("uuid", t.uuid)
        put("bottleUuid", bottleUuid)
        put("data", tastingData(t))
    }

    fun tastingUpdate(t: Tasting): JSONObject = JSONObject().apply {
        put("uuid", t.uuid)
        put("data", tastingData(t))
    }

    fun tastingDelete(uuid: String): JSONObject = JSONObject().put("uuid", uuid)

    fun vintagePhotoUpload(vintageUuid: String, side: PhotoSide, localPath: String): JSONObject =
        JSONObject().apply {
            put("vintageUuid", vintageUuid)
            put("side", side.wire)
            put("localPath", localPath)
        }

    fun vintagePhotoDelete(vintageUuid: String, side: PhotoSide): JSONObject =
        JSONObject().apply {
            put("vintageUuid", vintageUuid)
            put("side", side.wire)
        }

    fun tastingPhotoUpload(tastingUuid: String, localPath: String): JSONObject =
        JSONObject().apply {
            put("tastingUuid", tastingUuid)
            put("localPath", localPath)
        }

    fun tastingPhotoDelete(tastingUuid: String, fileId: Long): JSONObject =
        JSONObject().apply {
            put("tastingUuid", tastingUuid)
            put("fileId", fileId)
        }
}
