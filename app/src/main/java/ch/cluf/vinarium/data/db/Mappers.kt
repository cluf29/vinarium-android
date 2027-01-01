package ch.cluf.vinarium.data.db

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import ch.cluf.vinarium.core.Currencies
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

internal inline fun <T> SQLiteDatabase.queryList(
    sql: String,
    args: Array<String>? = null,
    map: (Cursor) -> T,
): List<T> {
    val cursor = rawQuery(sql, args)
    cursor.use { c ->
        val result = ArrayList<T>(c.count)
        while (c.moveToNext()) result.add(map(c))
        return result
    }
}

internal inline fun <T> SQLiteDatabase.queryFirst(
    sql: String,
    args: Array<String>? = null,
    map: (Cursor) -> T,
): T? {
    val cursor = rawQuery(sql, args)
    cursor.use { c ->
        return if (c.moveToFirst()) map(c) else null
    }
}

internal fun SQLiteDatabase.count(table: String, selection: String?, args: Array<String>?): Int {
    val cursor = rawQuery("SELECT COUNT(*) FROM $table WHERE $selection", args)
    cursor.use { c ->
        return if (c.moveToFirst()) c.getInt(0) else 0
    }
}

internal fun Cursor.toCellar(): Cellar = Cellar(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    name = getString(getColumnIndexOrThrow("name")),
    currency = Currencies.sanitize(stringOrNull("currency")),
    location = stringOrNull("location"),
    createdAt = getString(getColumnIndexOrThrow("created_at")),
)

internal fun Cursor.toShelf(): Shelf = Shelf(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    cellarId = getLong(getColumnIndexOrThrow("cellar_id")),
    name = getString(getColumnIndexOrThrow("name")),
    kind = ShelfKind.fromWireOrShelf(stringOrNull("kind")),
    sortOrder = getInt(getColumnIndexOrThrow("sort_order")),
)

internal fun Cursor.toCompartment(): Compartment = Compartment(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    shelfId = getLong(getColumnIndexOrThrow("shelf_id")),
    label = getString(getColumnIndexOrThrow("label")),
    sortOrder = getInt(getColumnIndexOrThrow("sort_order")),
)

internal fun Cursor.toLevel(): Level = Level(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    compartmentId = getLong(getColumnIndexOrThrow("compartment_id")),
    levelNumber = getInt(getColumnIndexOrThrow("level_number")),
    columnsFront = getInt(getColumnIndexOrThrow("columns_front")),
    columnsBack = intOrNull("columns_back"),
    sortOrder = getInt(getColumnIndexOrThrow("sort_order")),
)

internal fun Cursor.toSlot(): Slot {
    val rowWire = getString(getColumnIndexOrThrow("row"))
    val row = SlotRow.fromWire(rowWire) ?: error("Invalid slot row '$rowWire'")
    return Slot(
        id = getLong(getColumnIndexOrThrow("id")),
        uuid = getString(getColumnIndexOrThrow("uuid")),
        serverId = longOrNull("server_id"),
        version = getLong(getColumnIndexOrThrow("version")),
        compartmentId = getLong(getColumnIndexOrThrow("compartment_id")),
        level = getInt(getColumnIndexOrThrow("level")),
        row = row,
        column = getInt(getColumnIndexOrThrow("column")),
    )
}

internal fun Cursor.toProducer(): Producer = Producer(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    name = getString(getColumnIndexOrThrow("name")),
    country = stringOrNull("country"),
    region = stringOrNull("region"),
    website = stringOrNull("website"),
    notes = stringOrNull("notes"),
)

internal fun Cursor.toWine(): Wine {
    val colorWire = getString(getColumnIndexOrThrow("color"))
    val color = WineColor.fromWire(colorWire) ?: error("Invalid wine color '$colorWire'")
    return Wine(
        id = getLong(getColumnIndexOrThrow("id")),
        uuid = getString(getColumnIndexOrThrow("uuid")),
        serverId = longOrNull("server_id"),
        version = getLong(getColumnIndexOrThrow("version")),
        producerId = getLong(getColumnIndexOrThrow("producer_id")),
        name = getString(getColumnIndexOrThrow("name")),
        color = color,
        appellation = stringOrNull("appellation"),
        notes = stringOrNull("notes"),
        barcode = stringOrNull("barcode"),
    )
}

internal fun Cursor.toVintage(): Vintage {
    val sweetnessWire = stringOrNull("sweetness")
    return Vintage(
        id = getLong(getColumnIndexOrThrow("id")),
        uuid = getString(getColumnIndexOrThrow("uuid")),
        serverId = longOrNull("server_id"),
        version = getLong(getColumnIndexOrThrow("version")),
        wineId = getLong(getColumnIndexOrThrow("wine_id")),
        year = getInt(getColumnIndexOrThrow("year")),
        sweetness = sweetnessWire?.let {
            Sweetness.fromWire(it) ?: error("Invalid sweetness '$it'")
        },
        photoFrontFileId = longOrNull("photo_front_file_id"),
        photoBackFileId = longOrNull("photo_back_file_id"),
        drinkFromYear = intOrNull("drink_from_year"),
        drinkUntilYear = intOrNull("drink_until_year"),
        alcoholPercent = doubleOrNull("alcohol_percent"),
        grapeVarieties = stringOrNull("grape_varieties"),
        externalRating = doubleOrNull("external_rating"),
        externalRatingSource = stringOrNull("external_rating_source"),
        description = stringOrNull("description"),
        referenceUrl = stringOrNull("reference_url"),
    )
}

internal fun Cursor.toPurchase(): Purchase = Purchase(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    vintageId = getLong(getColumnIndexOrThrow("vintage_id")),
    purchasedAt = getString(getColumnIndexOrThrow("purchased_at")),
    vendor = stringOrNull("vendor"),
    unitPrice = doubleOrNull("unit_price"),
    currency = stringOrNull("currency"),
    quantity = getInt(getColumnIndexOrThrow("quantity")),
    bottleSizeMl = getInt(getColumnIndexOrThrow("bottle_size_ml")),
    notes = stringOrNull("notes"),
)

internal fun Cursor.toBottle(): Bottle {
    val statusWire = getString(getColumnIndexOrThrow("status"))
    val status = BottleStatus.fromWire(statusWire) ?: error("Invalid bottle status '$statusWire'")
    return Bottle(
        id = getLong(getColumnIndexOrThrow("id")),
        uuid = getString(getColumnIndexOrThrow("uuid")),
        serverId = longOrNull("server_id"),
        version = getLong(getColumnIndexOrThrow("version")),
        purchaseId = getLong(getColumnIndexOrThrow("purchase_id")),
        slotId = longOrNull("slot_id"),
        status = status,
        eventDate = stringOrNull("event_date"),
        eventRecipient = stringOrNull("event_recipient"),
        eventNote = stringOrNull("event_note"),
        notes = stringOrNull("notes"),
    )
}

internal fun Cursor.toTasting(): Tasting = Tasting(
    id = getLong(getColumnIndexOrThrow("id")),
    uuid = getString(getColumnIndexOrThrow("uuid")),
    serverId = longOrNull("server_id"),
    version = getLong(getColumnIndexOrThrow("version")),
    bottleId = getLong(getColumnIndexOrThrow("bottle_id")),
    tastedAt = getString(getColumnIndexOrThrow("tasted_at")),
    rating = doubleOrNull("rating"),
    notes = stringOrNull("notes"),
    occasion = stringOrNull("occasion"),
    companions = stringOrNull("companions"),
    wouldRebuy = boolOrNull("would_rebuy"),
    photoFileIds = parsePhotoFileIds(stringOrNull("photo_file_ids")),
)

internal fun parsePhotoFileIds(json: String?): List<Long> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val array = JSONArray(json)
        buildList {
            for (i in 0 until array.length()) {
                val value = array.optLong(i, -1L)
                if (value > 0) add(value)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun serialPhotoFileIds(ids: List<Long>): String? {
    if (ids.isEmpty()) return null
    val array = JSONArray()
    ids.forEach(array::put)
    return array.toString()
}
