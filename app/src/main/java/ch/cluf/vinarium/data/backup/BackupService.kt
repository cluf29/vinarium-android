package ch.cluf.vinarium.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import ch.cluf.vinarium.core.Dates
import ch.cluf.vinarium.data.db.VinariumDb
import ch.cluf.vinarium.data.db.putNullable
import ch.cluf.vinarium.data.db.queryList
import ch.cluf.vinarium.data.db.serialPhotoFileIds
import ch.cluf.vinarium.data.db.toBottle
import ch.cluf.vinarium.data.db.toCellar
import ch.cluf.vinarium.data.db.toCompartment
import ch.cluf.vinarium.data.db.toLevel
import ch.cluf.vinarium.data.db.toProducer
import ch.cluf.vinarium.data.db.toPurchase
import ch.cluf.vinarium.data.db.toShelf
import ch.cluf.vinarium.data.db.toSlot
import ch.cluf.vinarium.data.db.toTasting
import ch.cluf.vinarium.data.db.toVintage
import ch.cluf.vinarium.data.db.toWine
import ch.cluf.vinarium.data.model.Bottle
import ch.cluf.vinarium.data.model.Cellar
import ch.cluf.vinarium.data.model.Compartment
import ch.cluf.vinarium.data.model.Level
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.Shelf
import ch.cluf.vinarium.data.model.Slot
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.settings.AppPrefs
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

data class BackupExport(
    val file: File,
    val manifest: BackupManifest,
)

/**
 * Android-facing backup orchestration: reads the local database and photo
 * folder, builds the zip in cache, stages a picked archive for validation,
 * then replaces the database and photos atomically. Blocking calls must run
 * off the main thread.
 */
class BackupService(
    context: Context,
    private val db: VinariumDb,
    private val prefs: AppPrefs,
    private val photoStore: PhotoStore,
    private val appVersion: String,
) {
    private val appContext = context.applicationContext
    private val cacheBackupDir = File(appContext.cacheDir, "backups")
    private val stagingRoot = File(appContext.filesDir, "backup-staging")

    /** Reads every local entity and lists the stored photos. */
    fun exportSnapshot(): BackupSnapshot {
        val sql = db.readableDatabase
        return BackupSnapshot(
            cellars = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_CELLAR} ORDER BY id") { it.toCellar() },
            shelves = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_SHELF} ORDER BY id") { it.toShelf() },
            compartments = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} ORDER BY id") {
                it.toCompartment()
            },
            levels = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_LEVEL} ORDER BY id") { it.toLevel() },
            slots = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_SLOT} ORDER BY id") { it.toSlot() },
            producers = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_PRODUCER} ORDER BY id") { it.toProducer() },
            wines = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_WINE} ORDER BY id") { it.toWine() },
            vintages = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_VINTAGE} ORDER BY id") { it.toVintage() },
            purchases = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_PURCHASE} ORDER BY id") { it.toPurchase() },
            bottles = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_BOTTLE} ORDER BY id") { it.toBottle() },
            tastings = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_TASTING} ORDER BY id") { it.toTasting() },
            photos = localPhotoPaths(),
        )
    }

    /** Builds a complete zip in private cache and returns the temporary file. */
    fun createExportArchive(): BackupExport {
        val now = Instant.now()
        val snapshot = exportSnapshot()
        val manifest = BackupManifest(
            schemaVersion = BackupJson.SCHEMA_VERSION,
            exportedAt = Dates.formatTimestamp(now),
            appVersion = appVersion,
            counts = snapshot.counts(),
        )
        if (!cacheBackupDir.exists() && !cacheBackupDir.mkdirs()) {
            throw IOException("Cannot create backup cache directory")
        }
        cacheBackupDir.listFiles()?.forEach { if (it.isFile) it.delete() }
        val localTime = LocalDateTime.ofInstant(now, ZoneId.systemDefault())
        val file = File(cacheBackupDir, BackupNaming.fileName(localTime))
        val photoFiles = snapshot.photos.associateWith { path -> photoStore.resolve(path) }
        try {
            file.outputStream().use { out ->
                BackupArchive.write(out, snapshot, manifest, photoFiles)
            }
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
        return BackupExport(file, manifest)
    }

    /** Counts current rows and stored photos for the restore confirmation. */
    fun currentCounts(): BackupCounts {
        val sql = db.readableDatabase
        return BackupCounts(
            cellars = countRows(sql, VinariumDb.TABLE_CELLAR),
            shelves = countRows(sql, VinariumDb.TABLE_SHELF),
            compartments = countRows(sql, VinariumDb.TABLE_COMPARTMENT),
            levels = countRows(sql, VinariumDb.TABLE_LEVEL),
            slots = countRows(sql, VinariumDb.TABLE_SLOT),
            producers = countRows(sql, VinariumDb.TABLE_PRODUCER),
            wines = countRows(sql, VinariumDb.TABLE_WINE),
            vintages = countRows(sql, VinariumDb.TABLE_VINTAGE),
            purchases = countRows(sql, VinariumDb.TABLE_PURCHASE),
            bottles = countRows(sql, VinariumDb.TABLE_BOTTLE),
            tastings = countRows(sql, VinariumDb.TABLE_TASTING),
            photos = localPhotoPaths().size,
        )
    }

    /**
     * Reads, validates and stages [input] without touching live data. Any
     * failure removes the staging directory before rethrowing.
     */
    fun readForRestore(input: InputStream): StagedBackup {
        if (stagingRoot.exists()) stagingRoot.deleteRecursively()
        return try {
            BackupArchive.read(input, stagingRoot)
        } catch (t: Throwable) {
            stagingRoot.deleteRecursively()
            throw t
        }
    }

    fun discardStaged(staged: StagedBackup) {
        staged.stagingDir.deleteRecursively()
    }

    /**
     * Replaces all entity tables, the outbox, sync cursor settings and photos
     * with [staged]. Refused while linked to Nextcloud (the server owns the
     * data and the next sync would overwrite the restore).
     */
    fun restore(staged: StagedBackup): BackupManifest {
        if (prefs.linked) {
            staged.stagingDir.deleteRecursively()
            throw BackupException(BackupErrorReason.LINKED_MODE)
        }
        if (!staged.photoDir.isDirectory) {
            staged.stagingDir.deleteRecursively()
            throw BackupException(BackupErrorReason.INVALID_PHOTO, "staged photos missing")
        }
        var replacement: PhotoStore.Replacement? = null
        try {
            db.transaction { sql ->
                for (table in VinariumDb.CLEAR_ORDER) {
                    sql.delete(table, null, null)
                }
                sql.delete(VinariumDb.TABLE_OUTBOX, null, null)
                sql.delete(VinariumDb.TABLE_SETTINGS, null, null)
                insertSnapshot(sql, staged.snapshot)
                replacement = photoStore.swapIn(staged.photoDir)
            }
            replacement?.commit()
            replacement = null
        } catch (t: Throwable) {
            replacement?.rollback()
            throw t
        } finally {
            staged.stagingDir.deleteRecursively()
        }
        prefs.activeCellarUuid = null
        prefs.syncCursor = 0L
        prefs.lastSyncAt = null
        return staged.manifest
    }

    private fun localPhotoPaths(): List<String> =
        photoStore.listAll().filter { BackupValidator.isValidPhotoPath(it) }

    private fun countRows(sql: SQLiteDatabase, table: String): Int {
        val cursor = sql.rawQuery("SELECT COUNT(*) FROM $table", null)
        cursor.use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    private fun insertSnapshot(sql: SQLiteDatabase, snapshot: BackupSnapshot) {
        for (cellar in snapshot.cellars) insertCellar(sql, cellar)
        for (shelf in snapshot.shelves) insertShelf(sql, shelf)
        for (compartment in snapshot.compartments) insertCompartment(sql, compartment)
        for (level in snapshot.levels) insertLevel(sql, level)
        for (slot in snapshot.slots) insertSlot(sql, slot)
        for (producer in snapshot.producers) insertProducer(sql, producer)
        for (wine in snapshot.wines) insertWine(sql, wine)
        for (vintage in snapshot.vintages) insertVintage(sql, vintage)
        for (purchase in snapshot.purchases) insertPurchase(sql, purchase)
        for (bottle in snapshot.bottles) insertBottle(sql, bottle)
        for (tasting in snapshot.tastings) insertTasting(sql, tasting)
    }

    private fun insertCellar(sql: SQLiteDatabase, cellar: Cellar) {
        val values = metaValues(cellar.id, cellar.uuid).apply {
            put("name", cellar.name)
            put("currency", cellar.currency)
            putNullable("location", cellar.location)
            put("created_at", cellar.createdAt)
        }
        sql.insertOrThrow(VinariumDb.TABLE_CELLAR, null, values)
    }

    private fun insertShelf(sql: SQLiteDatabase, shelf: Shelf) {
        val values = metaValues(shelf.id, shelf.uuid).apply {
            put("cellar_id", shelf.cellarId)
            put("name", shelf.name)
            put("kind", shelf.kind.wire)
            put("sort_order", shelf.sortOrder)
        }
        sql.insertOrThrow(VinariumDb.TABLE_SHELF, null, values)
    }

    private fun insertCompartment(sql: SQLiteDatabase, compartment: Compartment) {
        val values = metaValues(compartment.id, compartment.uuid).apply {
            put("shelf_id", compartment.shelfId)
            put("label", compartment.label)
            put("sort_order", compartment.sortOrder)
        }
        sql.insertOrThrow(VinariumDb.TABLE_COMPARTMENT, null, values)
    }

    private fun insertLevel(sql: SQLiteDatabase, level: Level) {
        val values = metaValues(level.id, level.uuid).apply {
            put("compartment_id", level.compartmentId)
            put("level_number", level.levelNumber)
            put("columns_front", level.columnsFront)
            putNullable("columns_back", level.columnsBack)
            put("sort_order", level.sortOrder)
        }
        sql.insertOrThrow(VinariumDb.TABLE_LEVEL, null, values)
    }

    private fun insertSlot(sql: SQLiteDatabase, slot: Slot) {
        val values = metaValues(slot.id, slot.uuid).apply {
            put("compartment_id", slot.compartmentId)
            put("level", slot.level)
            put("row", slot.row.wire)
            put("column", slot.column)
        }
        sql.insertOrThrow(VinariumDb.TABLE_SLOT, null, values)
    }

    private fun insertProducer(sql: SQLiteDatabase, producer: Producer) {
        val values = metaValues(producer.id, producer.uuid).apply {
            put("name", producer.name)
            putNullable("country", producer.country)
            putNullable("region", producer.region)
            putNullable("website", producer.website)
            putNullable("notes", producer.notes)
        }
        sql.insertOrThrow(VinariumDb.TABLE_PRODUCER, null, values)
    }

    private fun insertWine(sql: SQLiteDatabase, wine: Wine) {
        val values = metaValues(wine.id, wine.uuid).apply {
            put("producer_id", wine.producerId)
            put("name", wine.name)
            put("color", wine.color.wire)
            putNullable("appellation", wine.appellation)
            putNullable("notes", wine.notes)
            putNullable("barcode", wine.barcode)
        }
        sql.insertOrThrow(VinariumDb.TABLE_WINE, null, values)
    }

    private fun insertVintage(sql: SQLiteDatabase, vintage: Vintage) {
        val values = metaValues(vintage.id, vintage.uuid).apply {
            put("wine_id", vintage.wineId)
            put("year", vintage.year)
            putNullable("sweetness", vintage.sweetness?.wire)
            putNullable("photo_front_file_id", vintage.photoFrontFileId)
            putNullable("photo_back_file_id", vintage.photoBackFileId)
            putNullable("drink_from_year", vintage.drinkFromYear)
            putNullable("drink_until_year", vintage.drinkUntilYear)
            putNullable("alcohol_percent", vintage.alcoholPercent)
            putNullable("grape_varieties", vintage.grapeVarieties)
            putNullable("external_rating", vintage.externalRating)
            putNullable("external_rating_source", vintage.externalRatingSource)
            putNullable("description", vintage.description)
            putNullable("reference_url", vintage.referenceUrl)
        }
        sql.insertOrThrow(VinariumDb.TABLE_VINTAGE, null, values)
    }

    private fun insertPurchase(sql: SQLiteDatabase, purchase: Purchase) {
        val values = metaValues(purchase.id, purchase.uuid).apply {
            put("vintage_id", purchase.vintageId)
            put("purchased_at", purchase.purchasedAt)
            putNullable("vendor", purchase.vendor)
            putNullable("unit_price", purchase.unitPrice)
            putNullable("currency", purchase.currency)
            put("quantity", purchase.quantity)
            put("bottle_size_ml", purchase.bottleSizeMl)
            putNullable("notes", purchase.notes)
        }
        sql.insertOrThrow(VinariumDb.TABLE_PURCHASE, null, values)
    }

    private fun insertBottle(sql: SQLiteDatabase, bottle: Bottle) {
        val values = metaValues(bottle.id, bottle.uuid).apply {
            put("purchase_id", bottle.purchaseId)
            putNullable("slot_id", bottle.slotId)
            put("status", bottle.status.wire)
            putNullable("event_date", bottle.eventDate)
            putNullable("event_recipient", bottle.eventRecipient)
            putNullable("event_note", bottle.eventNote)
            putNullable("notes", bottle.notes)
        }
        sql.insertOrThrow(VinariumDb.TABLE_BOTTLE, null, values)
    }

    private fun insertTasting(sql: SQLiteDatabase, tasting: Tasting) {
        val values = metaValues(tasting.id, tasting.uuid).apply {
            put("bottle_id", tasting.bottleId)
            put("tasted_at", tasting.tastedAt)
            putNullable("rating", tasting.rating)
            putNullable("notes", tasting.notes)
            putNullable("occasion", tasting.occasion)
            putNullable("companions", tasting.companions)
            putNullable("would_rebuy", tasting.wouldRebuy)
            putNullable("photo_file_ids", serialPhotoFileIds(tasting.photoFileIds))
        }
        sql.insertOrThrow(VinariumDb.TABLE_TASTING, null, values)
    }

    private fun metaValues(id: Long, uuid: String) = android.content.ContentValues().apply {
        put("id", id)
        put("uuid", uuid)
        putNull("server_id")
        put("version", 0L)
    }
}
