package ch.cluf.vinarium.data.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import ch.cluf.vinarium.core.Dates
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_BOTTLE
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_CELLAR
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_COMPARTMENT
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_LEVEL
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_OUTBOX
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_PRODUCER
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_PURCHASE
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_SETTINGS
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_SHELF
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_SLOT
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_TASTING
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_VINTAGE
import ch.cluf.vinarium.data.db.VinariumDb.Companion.TABLE_WINE
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.OutboxEntry
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.WineColor
import org.json.JSONArray
import org.json.JSONObject

/**
 * SQLite helpers intended for the Nextcloud sync layer:
 *  - mirror server entities by UUID (`upsertFromServer`), server wins on conflict
 *  - apply server deletes (cascade handled by foreign keys)
 *  - translate server ids ↔ local ids and update `server_id`
 *  - read/write sync settings and cursor
 *  - read/delete outbox rows
 *  - clear all local data for a full resync
 *
 * The sync agent can also access [database] and [transaction] directly.
 */
class SyncDao(private val helper: VinariumDb) {

    val database: SQLiteDatabase get() = helper.writableDatabase

    fun <T> transaction(block: (SQLiteDatabase) -> T): T = helper.transaction(block)

    // =======================================================================
    // Id mapping
    // =======================================================================

    fun localIdForUuid(entity: String, uuid: String): Long? =
        queryLong(helper.readableDatabase, "SELECT id FROM ${table(entity)} WHERE uuid = ?", arrayOf(uuid))

    fun localIdForServerId(entity: String, serverId: Long): Long? =
        queryLong(
            helper.readableDatabase,
            "SELECT id FROM ${table(entity)} WHERE server_id = ?",
            arrayOf(serverId.toString()),
        )

    fun serverIdForUuid(entity: String, uuid: String): Long? =
        helper.readableDatabase.queryFirst(
            "SELECT server_id FROM ${table(entity)} WHERE uuid = ?",
            arrayOf(uuid),
        ) { it.longOrNull("server_id") }

    /** UUID of the local mirror row with [serverId], or null when unknown. */
    fun uuidForServerId(entity: String, serverId: Long): String? =
        helper.readableDatabase.queryFirst(
            "SELECT uuid FROM ${table(entity)} WHERE server_id = ?",
            arrayOf(serverId.toString()),
        ) { it.stringOrNull("uuid") }

    /** Current server photo file ids of a vintage (front, back), or null if absent. */
    fun vintagePhotoFileIds(uuid: String): Pair<Long?, Long?>? =
        helper.readableDatabase.queryFirst(
            "SELECT photo_front_file_id, photo_back_file_id FROM $TABLE_VINTAGE WHERE uuid = ?",
            arrayOf(uuid),
        ) { Pair(it.longOrNull("photo_front_file_id"), it.longOrNull("photo_back_file_id")) }

    /** Current server photo file ids of a tasting (empty when none). */
    fun tastingPhotoFileIds(uuid: String): List<Long> =
        helper.readableDatabase.queryFirst(
            "SELECT photo_file_ids FROM $TABLE_TASTING WHERE uuid = ?",
            arrayOf(uuid),
        ) { parsePhotoFileIds(it.stringOrNull("photo_file_ids")) } ?: emptyList()

    /** Updates `server_id` for the row with [uuid]; returns true when a row was updated. */
    fun updateServerId(entity: String, uuid: String, serverId: Long?): Boolean {
        val values = ContentValues().apply { putNullable("server_id", serverId) }
        return helper.writableDatabase.update(
            table(entity),
            values,
            "uuid = ?",
            arrayOf(uuid),
        ) > 0
    }

    fun updateVersion(entity: String, uuid: String, version: Long): Boolean {
        val values = ContentValues().apply { put("version", version) }
        return helper.writableDatabase.update(table(entity), values, "uuid = ?", arrayOf(uuid)) > 0
    }

    /** Stores the server photo file id of one label side for a vintage. */
    fun updateVintagePhotoFileId(uuid: String, side: PhotoSide, fileId: Long?): Boolean {
        val column = when (side) {
            PhotoSide.FRONT -> "photo_front_file_id"
            PhotoSide.BACK -> "photo_back_file_id"
        }
        val values = ContentValues().apply { putNullable(column, fileId) }
        return helper.writableDatabase.update(TABLE_VINTAGE, values, "uuid = ?", arrayOf(uuid)) > 0
    }

    /** Replaces the server photo file id list of a tasting. */
    fun updateTastingPhotoFileIds(uuid: String, fileIds: Collection<Long>): Boolean {
        val values = ContentValues().apply {
            putNullable("photo_file_ids", serialPhotoFileIds(fileIds.toList()))
        }
        return helper.writableDatabase.update(TABLE_TASTING, values, "uuid = ?", arrayOf(uuid)) > 0
    }

    // =======================================================================
    // Server mirroring (server wins)
    // =======================================================================

    /**
     * Inserts or updates a local mirror row from a server entity JSON object
     * (camelCase, must carry `uuid` and preferably `id`). Sets `server_id` when
     * `id` is present and `version = seq`. Parent references are resolved by
     * `*Uuid` when present, otherwise by the server numeric id (`producerId`,
     * `wineId`, `vintageId`, `purchaseId`, `bottleId`, `slotId`, `cellarId`,
     * `shelfId`, `compartmentId`). Parents must already exist locally: apply
     * changes in ascending `seq` order.
     *
     * Returns the local row id.
     */
    fun upsertFromServer(entity: String, data: JSONObject, seq: Long): Long {
        val tableName = table(entity)
        val uuid = data.stringOrNull("uuid")?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Server $entity payload is missing uuid")
        return helper.transaction { sql ->
            val existingId = queryLong(sql, "SELECT id FROM $tableName WHERE uuid = ?", arrayOf(uuid))
            val values = buildServerValues(sql, entity, data, seq)
            values.put("uuid", uuid)
            values.put("version", seq)
            val serverId = data.longOrNull("id")
            if (serverId != null) values.put("server_id", serverId)
            if (existingId != null) {
                sql.update(tableName, values, "id = ?", arrayOf(existingId.toString()))
                existingId
            } else {
                sql.insertOrThrow(tableName, null, values)
            }
        }
    }

    private fun buildServerValues(
        sql: SQLiteDatabase,
        entity: String,
        data: JSONObject,
        seq: Long,
    ): ContentValues {
        val values = ContentValues()
        when (entity) {
            TABLE_CELLAR -> {
                val fields = CellarSync.fromServer(data, Dates.formatTimestamp())
                values.put("name", fields.name)
                values.put("currency", fields.currency)
                values.putNullable("location", fields.location)
                values.put("created_at", fields.createdAt)
            }

            TABLE_SHELF -> {
                values.put("cellar_id", requireParent(sql, TABLE_CELLAR, data, "cellarUuid", "cellarId"))
                values.put("name", data.stringOrNull("name") ?: "")
                values.put("kind", ShelfSync.kindFromServer(data).wire)
                values.put("sort_order", data.intOrNull("sortOrder") ?: 0)
            }

            TABLE_COMPARTMENT -> {
                values.put("shelf_id", requireParent(sql, TABLE_SHELF, data, "shelfUuid", "shelfId"))
                values.put("label", data.stringOrNull("label") ?: "")
                values.put("sort_order", data.intOrNull("sortOrder") ?: 0)
            }

            TABLE_LEVEL -> {
                val levelNumber = data.intOrNull("levelNumber") ?: 0
                values.put(
                    "compartment_id",
                    requireParent(sql, TABLE_COMPARTMENT, data, "compartmentUuid", "compartmentId"),
                )
                values.put("level_number", levelNumber)
                values.put("columns_front", data.intOrNull("columnsFront") ?: 0)
                values.putNullable("columns_back", data.intOrNull("columnsBack"))
                values.put("sort_order", data.intOrNull("sortOrder") ?: levelNumber)
            }

            TABLE_SLOT -> {
                val rowWire = data.stringOrNull("row") ?: SlotRow.FRONT.wire
                val row = SlotRow.fromWire(rowWire)
                    ?: throw IllegalArgumentException("Invalid slot row '$rowWire'")
                values.put(
                    "compartment_id",
                    requireParent(sql, TABLE_COMPARTMENT, data, "compartmentUuid", "compartmentId"),
                )
                values.put("level", data.intOrNull("level") ?: 0)
                values.put("row", row.wire)
                values.put("column", data.intOrNull("column") ?: 0)
            }

            TABLE_PRODUCER -> {
                values.put("name", data.stringOrNull("name") ?: "")
                values.putNullable("country", data.stringOrNull("country"))
                values.putNullable("region", data.stringOrNull("region"))
                values.putNullable("website", data.stringOrNull("website"))
                values.putNullable("notes", data.stringOrNull("notes"))
            }

            TABLE_WINE -> {
                val colorWire = data.stringOrNull("color")
                val color = WineColor.fromWire(colorWire)
                    ?: throw IllegalArgumentException("Invalid wine color '$colorWire'")
                values.put("producer_id", requireParent(sql, TABLE_PRODUCER, data, "producerUuid", "producerId"))
                values.put("name", data.stringOrNull("name") ?: "")
                values.put("color", color.wire)
                values.putNullable("appellation", data.stringOrNull("appellation"))
                values.putNullable("notes", data.stringOrNull("notes"))
                values.putNullable("barcode", data.stringOrNull("barcode"))
            }

            TABLE_VINTAGE -> {
                val sweetnessWire = data.stringOrNull("sweetness")
                val sweetness = if (sweetnessWire.isNullOrBlank()) null else {
                    Sweetness.fromWire(sweetnessWire)
                        ?: throw IllegalArgumentException("Invalid sweetness '$sweetnessWire'")
                }
                values.put("wine_id", requireParent(sql, TABLE_WINE, data, "wineUuid", "wineId"))
                values.put("year", data.intOrNull("year") ?: 0)
                values.putNullable("sweetness", sweetness?.wire)
                values.putNullable("photo_front_file_id", data.longOrNull("photoFrontFileId"))
                values.putNullable("photo_back_file_id", data.longOrNull("photoBackFileId"))
                values.putNullable("drink_from_year", data.intOrNull("drinkFromYear"))
                values.putNullable("drink_until_year", data.intOrNull("drinkUntilYear"))
                values.putNullable("alcohol_percent", data.doubleOrNull("alcoholPercent"))
                values.putNullable("grape_varieties", data.stringOrNull("grapeVarieties"))
                values.putNullable("external_rating", data.doubleOrNull("externalRating"))
                values.putNullable("external_rating_source", data.stringOrNull("externalRatingSource"))
                values.putNullable("description", data.stringOrNull("description"))
                values.putNullable("reference_url", data.stringOrNull("referenceUrl"))
            }

            TABLE_PURCHASE -> {
                values.put("vintage_id", requireParent(sql, TABLE_VINTAGE, data, "vintageUuid", "vintageId"))
                values.put("purchased_at", data.stringOrNull("purchasedAt") ?: Dates.formatTimestamp())
                values.putNullable("vendor", data.stringOrNull("vendor"))
                values.putNullable("unit_price", data.doubleOrNull("unitPrice"))
                values.putNullable("currency", data.stringOrNull("currency"))
                values.put("quantity", data.intOrNull("quantity") ?: 1)
                values.put("bottle_size_ml", data.intOrNull("bottleSizeMl") ?: 750)
                values.putNullable("notes", data.stringOrNull("notes"))
            }

            TABLE_BOTTLE -> {
                val statusWire = data.stringOrNull("status") ?: BottleStatus.IN_STORAGE.wire
                val status = BottleStatus.fromWire(statusWire)
                    ?: throw IllegalArgumentException("Invalid bottle status '$statusWire'")
                values.put("purchase_id", requireParent(sql, TABLE_PURCHASE, data, "purchaseUuid", "purchaseId"))
                val slotUuid = data.stringOrNull("slotUuid")
                val slotLocalId = when {
                    slotUuid != null -> queryLong(
                        sql,
                        "SELECT id FROM $TABLE_SLOT WHERE uuid = ?",
                        arrayOf(slotUuid),
                    ) ?: throw IllegalStateException("Unknown slot uuid $slotUuid for bottle")
                    else -> {
                        val serverSlotId = data.longOrNull("slotId")
                        if (serverSlotId != null) {
                            queryLong(
                                sql,
                                "SELECT id FROM $TABLE_SLOT WHERE server_id = ?",
                                arrayOf(serverSlotId.toString()),
                            ) ?: throw IllegalStateException("Unknown server slot id $serverSlotId for bottle")
                        } else {
                            null
                        }
                    }
                }
                values.putNullable("slot_id", slotLocalId)
                values.put("status", status.wire)
                values.putNullable("event_date", data.stringOrNull("eventDate"))
                values.putNullable("event_recipient", data.stringOrNull("eventRecipient"))
                values.putNullable("event_note", data.stringOrNull("eventNote"))
                values.putNullable("notes", data.stringOrNull("notes"))
            }

            TABLE_TASTING -> {
                values.put("bottle_id", requireParent(sql, TABLE_BOTTLE, data, "bottleUuid", "bottleId"))
                values.put("tasted_at", data.stringOrNull("tastedAt") ?: Dates.formatTimestamp())
                values.putNullable("rating", data.doubleOrNull("rating"))
                values.putNullable("notes", data.stringOrNull("notes"))
                values.putNullable("occasion", data.stringOrNull("occasion"))
                values.putNullable("companions", data.stringOrNull("companions"))
                values.putNullable("would_rebuy", data.boolOrNull("wouldRebuy"))
                values.putNullable("photo_file_ids", parseServerPhotoIds(data))
            }

            else -> throw IllegalArgumentException("Unsupported entity '$entity'")
        }
        return values
    }

    private fun requireParent(
        sql: SQLiteDatabase,
        parentEntity: String,
        data: JSONObject,
        uuidKey: String,
        serverIdKey: String,
    ): Long {
        val parentUuid = data.stringOrNull(uuidKey)
        if (!parentUuid.isNullOrBlank()) {
            return queryLong(
                sql,
                "SELECT id FROM ${table(parentEntity)} WHERE uuid = ?",
                arrayOf(parentUuid),
            ) ?: throw IllegalStateException("Missing parent $parentEntity uuid=$parentUuid")
        }
        val serverId = data.longOrNull(serverIdKey)
            ?: throw IllegalArgumentException("Missing parent reference $uuidKey/$serverIdKey")
        return queryLong(
            sql,
            "SELECT id FROM ${table(parentEntity)} WHERE server_id = ?",
            arrayOf(serverId.toString()),
        ) ?: throw IllegalStateException("Missing parent $parentEntity server_id=$serverId")
    }

    private fun parseServerPhotoIds(data: JSONObject): String? {
        if (!data.has("photoFileIds") || data.isNull("photoFileIds")) return null
        val raw = data.opt("photoFileIds")
        val ids = mutableListOf<Long>()
        when (raw) {
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val id = raw.optLong(i, -1L)
                    if (id > 0) ids += id
                }
            }
            is String -> return parsePhotoFileIds(raw).let { serialPhotoFileIds(it) }
            else -> return null
        }
        return serialPhotoFileIds(ids)
    }

    /** Deletes a mirrored row by UUID (children cascade through foreign keys). */
    fun deleteFromServer(entity: String, uuid: String): Boolean =
        helper.writableDatabase.delete(table(entity), "uuid = ?", arrayOf(uuid)) > 0

    /** Deletes a mirrored row by server id (children cascade through foreign keys). */
    fun deleteFromServerById(entity: String, serverId: Long): Boolean =
        helper.writableDatabase.delete(table(entity), "server_id = ?", arrayOf(serverId.toString())) > 0

    // =======================================================================
    // Settings and sync cursor
    // =======================================================================

    fun getSetting(key: String): String? = helper.readableDatabase.queryFirst(
        "SELECT value FROM $TABLE_SETTINGS WHERE key = ?",
        arrayOf(key),
    ) { it.stringOrNull("value") }

    fun setSetting(key: String, value: String?) {
        val sql = helper.writableDatabase
        if (value == null) {
            sql.delete(TABLE_SETTINGS, "key = ?", arrayOf(key))
        } else {
            val values = ContentValues().apply {
                put("key", key)
                put("value", value)
            }
            sql.insertWithOnConflict(TABLE_SETTINGS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun deleteSetting(key: String) {
        helper.writableDatabase.delete(TABLE_SETTINGS, "key = ?", arrayOf(key))
    }

    fun getCursor(): Long = getSetting(KEY_CURSOR)?.toLongOrNull() ?: 0L

    fun setCursor(cursor: Long) {
        require(cursor >= 0) { "cursor must be non-negative" }
        setSetting(KEY_CURSOR, cursor.toString())
    }

    // =======================================================================
    // Outbox access
    // =======================================================================

    /** Lists outbox rows in insertion order (`id ASC`), optionally paged. */
    fun listOutbox(limit: Int? = null, afterId: Long = 0L): List<OutboxEntry> {
        val args = mutableListOf(afterId.toString())
        var sql = "SELECT * FROM $TABLE_OUTBOX WHERE id > ? ORDER BY id ASC"
        if (limit != null) {
            require(limit > 0) { "limit must be positive" }
            sql += " LIMIT $limit"
        }
        return helper.readableDatabase.queryList(sql, args.toTypedArray()) { it.toOutboxEntry() }
    }

    fun findOutboxByEntityUuid(entityUuid: String): List<OutboxEntry> =
        helper.readableDatabase.queryList(
            "SELECT * FROM $TABLE_OUTBOX WHERE entity_uuid = ? ORDER BY id ASC",
            arrayOf(entityUuid),
        ) { it.toOutboxEntry() }

    fun countOutbox(): Int {
        val cursor = helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_OUTBOX", null)
        cursor.use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    fun deleteOutbox(id: Long): Boolean =
        helper.writableDatabase.delete(TABLE_OUTBOX, "id = ?", arrayOf(id.toString())) > 0

    fun deleteOutboxEntries(ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        return helper.transaction { sql ->
            var deleted = 0
            for (id in ids) {
                deleted += sql.delete(TABLE_OUTBOX, "id = ?", arrayOf(id.toString()))
            }
            deleted
        }
    }

    fun clearOutbox() {
        helper.writableDatabase.delete(TABLE_OUTBOX, null, null)
    }

    // =======================================================================
    // Full wipe for initial resync
    // =======================================================================

    /**
     * Deletes every entity row (child tables first), optionally the outbox and
     * the settings table (including the sync cursor). Photos are not touched:
     * the repository's `resetLocalData()` also clears local photos and prefs.
     */
    fun clearAllData(clearOutbox: Boolean = true, clearSettings: Boolean = true) {
        helper.transaction { sql ->
            for (table in VinariumDb.CLEAR_ORDER) {
                sql.delete(table, null, null)
            }
            if (clearOutbox) sql.delete(TABLE_OUTBOX, null, null)
            if (clearSettings) sql.delete(TABLE_SETTINGS, null, null)
        }
    }

    // =======================================================================
    // Internal helpers
    // =======================================================================

    private fun table(entity: String): String {
        if (entity !in VinariumDb.ENTITY_TABLES) {
            throw IllegalArgumentException("Unknown entity '$entity'")
        }
        return entity
    }

    private fun queryLong(sql: SQLiteDatabase, query: String, args: Array<String>): Long? =
        sql.queryFirst(query, args) { it.getLong(0) }

    companion object {
        const val KEY_CURSOR = "sync_cursor"
    }
}

internal fun Cursor.toOutboxEntry(): OutboxEntry = OutboxEntry(
    id = getLong(getColumnIndexOrThrow("id")),
    op = getString(getColumnIndexOrThrow("op")),
    entityUuid = getString(getColumnIndexOrThrow("entity_uuid")),
    payloadJson = getString(getColumnIndexOrThrow("payload_json")),
    createdAt = getString(getColumnIndexOrThrow("created_at")),
)

private fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key)

private fun JSONObject.longOrNull(key: String): Long? =
    if (!has(key) || isNull(key)) null else optLong(key)

private fun JSONObject.intOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun JSONObject.doubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key)

private fun JSONObject.boolOrNull(key: String): Boolean? =
    if (!has(key) || isNull(key)) null else optBoolean(key)
