package ch.cluf.vinarium.data.backup

import ch.cluf.vinarium.data.model.Bottle
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Cellar
import ch.cluf.vinarium.data.model.Compartment
import ch.cluf.vinarium.data.model.Level
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.Shelf
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.Slot
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.model.WineColor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Pure JSON codec for the backup schema v1 (`data.json` and `manifest.json`).
 * Only local entity fields are written: no sync metadata, no outbox, no
 * Nextcloud settings or secrets.
 */
object BackupJson {

    const val SCHEMA_VERSION = 1

    // -----------------------------------------------------------------------
    // Encoding
    // -----------------------------------------------------------------------

    fun encode(snapshot: BackupSnapshot): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("cellars", JSONArray().apply { snapshot.cellars.forEach { put(cellarJson(it)) } })
        root.put("shelves", JSONArray().apply { snapshot.shelves.forEach { put(shelfJson(it)) } })
        root.put("compartments", JSONArray().apply { snapshot.compartments.forEach { put(compartmentJson(it)) } })
        root.put("levels", JSONArray().apply { snapshot.levels.forEach { put(levelJson(it)) } })
        root.put("slots", JSONArray().apply { snapshot.slots.forEach { put(slotJson(it)) } })
        root.put("producers", JSONArray().apply { snapshot.producers.forEach { put(producerJson(it)) } })
        root.put("wines", JSONArray().apply { snapshot.wines.forEach { put(wineJson(it)) } })
        root.put("vintages", JSONArray().apply { snapshot.vintages.forEach { put(vintageJson(it)) } })
        root.put("purchases", JSONArray().apply { snapshot.purchases.forEach { put(purchaseJson(it)) } })
        root.put("bottles", JSONArray().apply { snapshot.bottles.forEach { put(bottleJson(it)) } })
        root.put("tastings", JSONArray().apply { snapshot.tastings.forEach { put(tastingJson(it)) } })
        root.put("photos", JSONArray().apply { snapshot.photos.forEach { put(it) } })
        return root.toString()
    }

    fun encodeManifest(manifest: BackupManifest): String {
        val counts = JSONObject().apply {
            put("cellars", manifest.counts.cellars)
            put("shelves", manifest.counts.shelves)
            put("compartments", manifest.counts.compartments)
            put("levels", manifest.counts.levels)
            put("slots", manifest.counts.slots)
            put("producers", manifest.counts.producers)
            put("wines", manifest.counts.wines)
            put("vintages", manifest.counts.vintages)
            put("purchases", manifest.counts.purchases)
            put("bottles", manifest.counts.bottles)
            put("tastings", manifest.counts.tastings)
            put("photos", manifest.counts.photos)
        }
        return JSONObject().apply {
            put("schemaVersion", manifest.schemaVersion)
            put("exportedAt", manifest.exportedAt)
            put("appVersion", manifest.appVersion)
            put("counts", counts)
        }.toString()
    }

    private fun cellarJson(cellar: Cellar): JSONObject = JSONObject().apply {
        put("id", cellar.id)
        put("uuid", cellar.uuid)
        put("name", cellar.name)
        put("currency", cellar.currency)
        putStringOrNull("location", cellar.location)
        put("createdAt", cellar.createdAt)
    }

    private fun shelfJson(shelf: Shelf): JSONObject = JSONObject().apply {
        put("id", shelf.id)
        put("uuid", shelf.uuid)
        put("cellarId", shelf.cellarId)
        put("name", shelf.name)
        put("kind", shelf.kind.wire)
        put("sortOrder", shelf.sortOrder)
    }

    private fun compartmentJson(compartment: Compartment): JSONObject = JSONObject().apply {
        put("id", compartment.id)
        put("uuid", compartment.uuid)
        put("shelfId", compartment.shelfId)
        put("label", compartment.label)
        put("sortOrder", compartment.sortOrder)
    }

    private fun levelJson(level: Level): JSONObject = JSONObject().apply {
        put("id", level.id)
        put("uuid", level.uuid)
        put("compartmentId", level.compartmentId)
        put("levelNumber", level.levelNumber)
        put("columnsFront", level.columnsFront)
        putIntOrNull("columnsBack", level.columnsBack)
        put("sortOrder", level.sortOrder)
    }

    private fun slotJson(slot: Slot): JSONObject = JSONObject().apply {
        put("id", slot.id)
        put("uuid", slot.uuid)
        put("compartmentId", slot.compartmentId)
        put("level", slot.level)
        put("row", slot.row.wire)
        put("column", slot.column)
    }

    private fun producerJson(producer: Producer): JSONObject = JSONObject().apply {
        put("id", producer.id)
        put("uuid", producer.uuid)
        put("name", producer.name)
        putStringOrNull("country", producer.country)
        putStringOrNull("region", producer.region)
        putStringOrNull("website", producer.website)
        putStringOrNull("notes", producer.notes)
    }

    private fun wineJson(wine: Wine): JSONObject = JSONObject().apply {
        put("id", wine.id)
        put("uuid", wine.uuid)
        put("producerId", wine.producerId)
        put("name", wine.name)
        put("color", wine.color.wire)
        putStringOrNull("appellation", wine.appellation)
        putStringOrNull("notes", wine.notes)
        putStringOrNull("barcode", wine.barcode)
    }

    private fun vintageJson(vintage: Vintage): JSONObject = JSONObject().apply {
        put("id", vintage.id)
        put("uuid", vintage.uuid)
        put("wineId", vintage.wineId)
        put("year", vintage.year)
        putStringOrNull("sweetness", vintage.sweetness?.wire)
        putLongOrNull("photoFrontFileId", vintage.photoFrontFileId)
        putLongOrNull("photoBackFileId", vintage.photoBackFileId)
        putIntOrNull("drinkFromYear", vintage.drinkFromYear)
        putIntOrNull("drinkUntilYear", vintage.drinkUntilYear)
        putDoubleOrNull("alcoholPercent", vintage.alcoholPercent)
        putStringOrNull("grapeVarieties", vintage.grapeVarieties)
        putDoubleOrNull("externalRating", vintage.externalRating)
        putStringOrNull("externalRatingSource", vintage.externalRatingSource)
        putStringOrNull("description", vintage.description)
        putStringOrNull("referenceUrl", vintage.referenceUrl)
    }

    private fun purchaseJson(purchase: Purchase): JSONObject = JSONObject().apply {
        put("id", purchase.id)
        put("uuid", purchase.uuid)
        put("vintageId", purchase.vintageId)
        put("purchasedAt", purchase.purchasedAt)
        putStringOrNull("vendor", purchase.vendor)
        putDoubleOrNull("unitPrice", purchase.unitPrice)
        putStringOrNull("currency", purchase.currency)
        put("quantity", purchase.quantity)
        put("bottleSizeMl", purchase.bottleSizeMl)
        putStringOrNull("notes", purchase.notes)
    }

    private fun bottleJson(bottle: Bottle): JSONObject = JSONObject().apply {
        put("id", bottle.id)
        put("uuid", bottle.uuid)
        put("purchaseId", bottle.purchaseId)
        putLongOrNull("slotId", bottle.slotId)
        put("status", bottle.status.wire)
        putStringOrNull("eventDate", bottle.eventDate)
        putStringOrNull("eventRecipient", bottle.eventRecipient)
        putStringOrNull("eventNote", bottle.eventNote)
        putStringOrNull("notes", bottle.notes)
    }

    private fun tastingJson(tasting: Tasting): JSONObject = JSONObject().apply {
        put("id", tasting.id)
        put("uuid", tasting.uuid)
        put("bottleId", tasting.bottleId)
        put("tastedAt", tasting.tastedAt)
        putDoubleOrNull("rating", tasting.rating)
        putStringOrNull("notes", tasting.notes)
        putStringOrNull("occasion", tasting.occasion)
        putStringOrNull("companions", tasting.companions)
        putBooleanOrNull("wouldRebuy", tasting.wouldRebuy)
        put("photoFileIds", JSONArray().apply { tasting.photoFileIds.forEach { put(it) } })
    }

    private fun JSONObject.putStringOrNull(key: String, value: String?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun JSONObject.putLongOrNull(key: String, value: Long?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putIntOrNull(key: String, value: Int?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putDoubleOrNull(key: String, value: Double?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putBooleanOrNull(key: String, value: Boolean?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    // -----------------------------------------------------------------------
    // Decoding
    // -----------------------------------------------------------------------

    fun decode(json: String): BackupSnapshot = try {
        decodeRoot(JSONObject(json))
    } catch (e: BackupException) {
        throw e
    } catch (e: JSONException) {
        throw BackupException(BackupErrorReason.CORRUPT_JSON, e.message)
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupErrorReason.INVALID_DATA, e.message)
    }

    fun decodeManifest(json: String): BackupManifest = try {
        decodeManifestRoot(JSONObject(json))
    } catch (e: BackupException) {
        throw e
    } catch (e: JSONException) {
        throw BackupException(BackupErrorReason.CORRUPT_JSON, e.message)
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupErrorReason.INVALID_DATA, e.message)
    }

    private fun decodeRoot(root: JSONObject): BackupSnapshot {
        checkSchemaVersion(root)
        return BackupSnapshot(
            cellars = root.requireArray("cellars").objects().map(::decodeCellar),
            shelves = root.requireArray("shelves").objects().map(::decodeShelf),
            compartments = root.requireArray("compartments").objects().map(::decodeCompartment),
            levels = root.requireArray("levels").objects().map(::decodeLevel),
            slots = root.requireArray("slots").objects().map(::decodeSlot),
            producers = root.requireArray("producers").objects().map(::decodeProducer),
            wines = root.requireArray("wines").objects().map(::decodeWine),
            vintages = root.requireArray("vintages").objects().map(::decodeVintage),
            purchases = root.requireArray("purchases").objects().map(::decodePurchase),
            bottles = root.requireArray("bottles").objects().map(::decodeBottle),
            tastings = root.requireArray("tastings").objects().map(::decodeTasting),
            photos = root.requireArray("photos").strings(),
        )
    }

    private fun decodeManifestRoot(root: JSONObject): BackupManifest {
        checkSchemaVersion(root)
        val counts = root.requireObject("counts")
        return BackupManifest(
            schemaVersion = root.requireInt("schemaVersion"),
            exportedAt = root.requireString("exportedAt"),
            appVersion = root.requireString("appVersion"),
            counts = BackupCounts(
                cellars = counts.requireNonNegativeInt("cellars"),
                shelves = counts.requireNonNegativeInt("shelves"),
                compartments = counts.requireNonNegativeInt("compartments"),
                levels = counts.requireNonNegativeInt("levels"),
                slots = counts.requireNonNegativeInt("slots"),
                producers = counts.requireNonNegativeInt("producers"),
                wines = counts.requireNonNegativeInt("wines"),
                vintages = counts.requireNonNegativeInt("vintages"),
                purchases = counts.requireNonNegativeInt("purchases"),
                bottles = counts.requireNonNegativeInt("bottles"),
                tastings = counts.requireNonNegativeInt("tastings"),
                photos = counts.requireNonNegativeInt("photos"),
            ),
        )
    }

    private fun checkSchemaVersion(root: JSONObject) {
        if (!root.has("schemaVersion") || root.isNull("schemaVersion")) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing schemaVersion")
        }
        val version = try {
            root.getInt("schemaVersion")
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid schemaVersion")
        }
        if (version != SCHEMA_VERSION) {
            throw BackupException(BackupErrorReason.UNSUPPORTED_SCHEMA, version.toString())
        }
    }

    private fun decodeCellar(obj: JSONObject): Cellar = Cellar(
        id = obj.requireLong("id"),
        uuid = obj.requireString("uuid"),
        serverId = null,
        version = 0,
        name = obj.requireString("name"),
        currency = obj.requireString("currency"),
        location = obj.optNullableString("location"),
        createdAt = obj.requireString("createdAt"),
    )

    private fun decodeShelf(obj: JSONObject): Shelf {
        val kindWire = obj.requireString("kind")
        val kind = ShelfKind.fromWire(kindWire)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid shelf kind '$kindWire'")
        return Shelf(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            cellarId = obj.requireLong("cellarId"),
            name = obj.requireString("name"),
            kind = kind,
            sortOrder = obj.requireInt("sortOrder"),
        )
    }

    private fun decodeCompartment(obj: JSONObject): Compartment = Compartment(
        id = obj.requireLong("id"),
        uuid = obj.requireString("uuid"),
        serverId = null,
        version = 0,
        shelfId = obj.requireLong("shelfId"),
        label = obj.requireString("label"),
        sortOrder = obj.requireInt("sortOrder"),
    )

    private fun decodeLevel(obj: JSONObject): Level = Level(
        id = obj.requireLong("id"),
        uuid = obj.requireString("uuid"),
        serverId = null,
        version = 0,
        compartmentId = obj.requireLong("compartmentId"),
        levelNumber = obj.requireInt("levelNumber"),
        columnsFront = obj.requireInt("columnsFront"),
        columnsBack = obj.optNullableInt("columnsBack"),
        sortOrder = obj.requireInt("sortOrder"),
    )

    private fun decodeSlot(obj: JSONObject): Slot {
        val rowWire = obj.requireString("row")
        val row = SlotRow.fromWire(rowWire)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid slot row '$rowWire'")
        return Slot(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            compartmentId = obj.requireLong("compartmentId"),
            level = obj.requireInt("level"),
            row = row,
            column = obj.requireInt("column"),
        )
    }

    private fun decodeProducer(obj: JSONObject): Producer = Producer(
        id = obj.requireLong("id"),
        uuid = obj.requireString("uuid"),
        serverId = null,
        version = 0,
        name = obj.requireString("name"),
        country = obj.optNullableString("country"),
        region = obj.optNullableString("region"),
        website = obj.optNullableString("website"),
        notes = obj.optNullableString("notes"),
    )

    private fun decodeWine(obj: JSONObject): Wine {
        val colorWire = obj.requireString("color")
        val color = WineColor.fromWire(colorWire)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid wine color '$colorWire'")
        return Wine(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            producerId = obj.requireLong("producerId"),
            name = obj.requireString("name"),
            color = color,
            appellation = obj.optNullableString("appellation"),
            notes = obj.optNullableString("notes"),
            barcode = obj.optNullableString("barcode"),
        )
    }

    private fun decodeVintage(obj: JSONObject): Vintage {
        val sweetnessWire = obj.optNullableString("sweetness")
        val sweetness = sweetnessWire?.let {
            Sweetness.fromWire(it)
                ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid sweetness '$it'")
        }
        return Vintage(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            wineId = obj.requireLong("wineId"),
            year = obj.requireInt("year"),
            sweetness = sweetness,
            photoFrontFileId = obj.optNullableLong("photoFrontFileId"),
            photoBackFileId = obj.optNullableLong("photoBackFileId"),
            drinkFromYear = obj.optNullableInt("drinkFromYear"),
            drinkUntilYear = obj.optNullableInt("drinkUntilYear"),
            alcoholPercent = obj.optNullableDouble("alcoholPercent"),
            grapeVarieties = obj.optNullableString("grapeVarieties"),
            externalRating = obj.optNullableDouble("externalRating"),
            externalRatingSource = obj.optNullableString("externalRatingSource"),
            description = obj.optNullableString("description"),
            referenceUrl = obj.optNullableString("referenceUrl"),
        )
    }

    private fun decodePurchase(obj: JSONObject): Purchase = Purchase(
        id = obj.requireLong("id"),
        uuid = obj.requireString("uuid"),
        serverId = null,
        version = 0,
        vintageId = obj.requireLong("vintageId"),
        purchasedAt = obj.requireString("purchasedAt"),
        vendor = obj.optNullableString("vendor"),
        unitPrice = obj.optNullableDouble("unitPrice"),
        currency = obj.optNullableString("currency"),
        quantity = obj.requireInt("quantity"),
        bottleSizeMl = obj.requireInt("bottleSizeMl"),
        notes = obj.optNullableString("notes"),
    )

    private fun decodeBottle(obj: JSONObject): Bottle {
        val statusWire = obj.requireString("status")
        val status = BottleStatus.fromWire(statusWire)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid bottle status '$statusWire'")
        return Bottle(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            purchaseId = obj.requireLong("purchaseId"),
            slotId = obj.optNullableLong("slotId"),
            status = status,
            eventDate = obj.optNullableString("eventDate"),
            eventRecipient = obj.optNullableString("eventRecipient"),
            eventNote = obj.optNullableString("eventNote"),
            notes = obj.optNullableString("notes"),
        )
    }

    private fun decodeTasting(obj: JSONObject): Tasting {
        val photoIds = obj.requireArray("photoFileIds").values().mapIndexed { index, value ->
            val id = when (value) {
                is Number -> value.toLong()
                else -> throw BackupException(BackupErrorReason.INVALID_DATA, "invalid photoFileIds[$index]")
            }
            if (id <= 0) {
                throw BackupException(BackupErrorReason.INVALID_DATA, "invalid photoFileIds[$index]")
            }
            id
        }
        return Tasting(
            id = obj.requireLong("id"),
            uuid = obj.requireString("uuid"),
            serverId = null,
            version = 0,
            bottleId = obj.requireLong("bottleId"),
            tastedAt = obj.requireString("tastedAt"),
            rating = obj.optNullableDouble("rating"),
            notes = obj.optNullableString("notes"),
            occasion = obj.optNullableString("occasion"),
            companions = obj.optNullableString("companions"),
            wouldRebuy = obj.optNullableBoolean("wouldRebuy"),
            photoFileIds = photoIds,
        )
    }

    // -----------------------------------------------------------------------
    // JSON helpers
    // -----------------------------------------------------------------------

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { index ->
        optJSONObject(index) ?: throw BackupException(
            BackupErrorReason.INVALID_DATA,
            "expected object at index $index",
        )
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { index ->
        val value = opt(index)
        if (value !is String) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "expected string at index $index")
        }
        value
    }

    private fun JSONArray.values(): List<Any?> = (0 until length()).map { opt(it) }

    private fun JSONObject.requireObject(key: String): JSONObject {
        if (!has(key) || isNull(key)) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing $key")
        }
        return optJSONObject(key)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
    }

    private fun JSONObject.requireArray(key: String): JSONArray {
        if (!has(key) || isNull(key)) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing $key")
        }
        return optJSONArray(key)
            ?: throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
    }

    private fun JSONObject.requireString(key: String): String {
        if (!has(key) || isNull(key)) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing $key")
        }
        return try {
            getString(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.requireLong(key: String): Long {
        if (!has(key) || isNull(key)) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing $key")
        }
        return try {
            getLong(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.requireInt(key: String): Int {
        if (!has(key) || isNull(key)) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "missing $key")
        }
        return try {
            getInt(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.requireNonNegativeInt(key: String): Int {
        val value = requireInt(key)
        if (value < 0) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "negative $key")
        }
        return value
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return try {
            getString(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return try {
            getLong(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return try {
            getInt(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return try {
            getDouble(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }

    private fun JSONObject.optNullableBoolean(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return try {
            getBoolean(key)
        } catch (e: JSONException) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid $key")
        }
    }
}
