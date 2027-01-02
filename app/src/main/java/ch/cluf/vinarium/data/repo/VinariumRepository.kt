package ch.cluf.vinarium.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ch.cluf.vinarium.core.BottleFilter
import ch.cluf.vinarium.core.BottleFiltering
import ch.cluf.vinarium.core.BottleSort
import ch.cluf.vinarium.core.CellarCsv
import ch.cluf.vinarium.core.CellarCsvDocument
import ch.cluf.vinarium.core.CellarRules
import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Dates
import ch.cluf.vinarium.core.DefaultLabels
import ch.cluf.vinarium.core.Defaults
import ch.cluf.vinarium.core.InventoryReport
import ch.cluf.vinarium.core.NotFoundException
import ch.cluf.vinarium.core.Search
import ch.cluf.vinarium.core.SlotOccupiedException
import ch.cluf.vinarium.core.Stats
import ch.cluf.vinarium.core.TastingStats
import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.core.ValidationException
import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.db.VinariumDb
import ch.cluf.vinarium.data.db.count
import ch.cluf.vinarium.data.db.putNullable
import ch.cluf.vinarium.data.db.queryFirst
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
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleLocation
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Cellar
import ch.cluf.vinarium.data.model.CellarTree
import ch.cluf.vinarium.data.model.Compartment
import ch.cluf.vinarium.data.model.CompartmentTree
import ch.cluf.vinarium.data.model.ConsumeResult
import ch.cluf.vinarium.data.model.Level
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.LevelTree
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.ProducerInput
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.PurchaseInput
import ch.cluf.vinarium.data.model.PurchaseResult
import ch.cluf.vinarium.data.model.Shelf
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.ShelfTree
import ch.cluf.vinarium.data.model.Slot
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.SlotWithOccupant
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.data.model.TastingInput
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.VintageInput
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.model.WineInput
import ch.cluf.vinarium.data.model.WineWithProducer
import ch.cluf.vinarium.data.outbox.OutboxOps
import ch.cluf.vinarium.data.outbox.OutboxPayloads
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.settings.AppPrefs
import ch.cluf.vinarium.core.DashboardStats
import ch.cluf.vinarium.data.model.SearchResults
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Single entry point for all local data operations. Every method is
 * synchronous and performs blocking SQLite/disk I/O: call it from a
 * background dispatcher (e.g. `withContext(Dispatchers.IO)`).
 *
 * When [AppPrefs.linked] is true, each catalog/bottle/tasting/photo mutation
 * also inserts an outbox row inside the same SQLite transaction. Cellar
 * structure mutations are refused while linked (the structure is owned by
 * the server and applied through [SyncDao]).
 */
class VinariumRepository(
    private val helper: VinariumDb,
    private val prefs: AppPrefs,
    private val photoStore: PhotoStore,
    private val defaultLabels: DefaultLabels,
) {

    private val syncDao = SyncDao(helper)

    // =======================================================================
    // Cellar structure (standalone-only writes)
    // =======================================================================

    /** All cellars, oldest first. */
    fun listCellars(): List<Cellar> = loadCellars(helper.readableDatabase)

    /** Active cellar (matching [AppPrefs.activeCellarUuid], default: oldest), or null. */
    fun activeCellar(): Cellar? = resolveActiveCellar(helper.readableDatabase)

    /** Remembers [uuid] as the active cellar; throws when the cellar does not exist. */
    fun setActiveCellar(uuid: String) {
        val exists = helper.readableDatabase.queryFirst(
            "SELECT 1 FROM ${VinariumDb.TABLE_CELLAR} WHERE uuid = ?",
            arrayOf(uuid),
        ) { true }
        if (exists != true) throw NotFoundException("Cellar $uuid not found")
        prefs.activeCellarUuid = uuid
    }

    /** Standalone-only legacy accessor: returns the active cellar. */
    fun getCellar(): Cellar? = activeCellar()

    /**
     * Creates a cellar with the default standalone structure (one shelf, four
     * compartments, three levels, 6 front / 7 back columns). Does not change
     * the active cellar; call [setActiveCellar] separately when needed.
     */
    fun createCellar(
        name: String,
        currency: String = Currencies.DEFAULT,
        location: String? = null,
    ): Cellar {
        requireStandalone()
        val clean = CellarRules.cleanNewCellar(name, currency, location)
        return helper.transaction { sql ->
            createCellarWithDefaultShelf(sql, clean.name, clean.currency, clean.location)
        }
    }

    /**
     * Updates the name, currency and/or location of [uuid]. Pass
     * [updateLocation] = true with a blank [location] to clear it.
     */
    fun updateCellar(
        uuid: String,
        name: String? = null,
        currency: String? = null,
        location: String? = null,
        updateLocation: Boolean = location != null,
    ): Cellar {
        requireStandalone()
        val clean = CellarRules.cleanUpdateCellar(name, currency, location, updateLocation)
        return helper.transaction { sql ->
            val existing = loadCellarByUuid(sql, uuid) ?: throw NotFoundException("Cellar $uuid not found")
            val values = ContentValues()
            if (clean.name != null) values.put("name", clean.name)
            if (clean.currency != null) values.put("currency", clean.currency)
            if (clean.updateLocation) values.putNullable("location", clean.location)
            sql.update(VinariumDb.TABLE_CELLAR, values, "id = ?", arrayOf(existing.id.toString()))
            existing.copy(
                name = clean.name ?: existing.name,
                currency = clean.currency ?: existing.currency,
                location = if (clean.updateLocation) clean.location else existing.location,
            )
        }
    }

    /** Renames the active cellar (legacy helper). */
    fun renameCellar(name: String): Cellar {
        requireStandalone()
        val active = activeCellar() ?: throw NotFoundException("Cellar not found")
        return updateCellar(active.uuid, name = name)
    }

    /**
     * Deletes [uuid] and its whole structure (shelves, compartments, slots);
     * refuses the last cellar. Bottles in its slots are parked. Returns the
     * number of parked bottles.
     */
    fun deleteCellar(uuid: String): Int = helper.transaction { sql ->
        requireStandalone()
        val target = CellarRules.requireDeletable(loadCellars(sql), uuid)
        val moved = parkBottlesInCellar(sql, target.id)
        sql.delete(VinariumDb.TABLE_CELLAR, "id = ?", arrayOf(target.id.toString()))
        if (prefs.activeCellarUuid == uuid) prefs.activeCellarUuid = null
        moved
    }

    /** Full cellar tree of the active cellar: shelf → compartment → level → slots with occupants. */
    fun getCellarTree(): CellarTree? {
        val sql = helper.readableDatabase
        val cellar = resolveActiveCellar(sql) ?: return null
        val occupantBySlot = loadAllBottleDetails(sql)
            .mapNotNull { detail -> detail.slot?.let { it.id to detail } }
            .toMap()
        val shelves = sql.queryList(
            "SELECT * FROM ${VinariumDb.TABLE_SHELF} WHERE cellar_id = ? ORDER BY sort_order, id",
            arrayOf(cellar.id.toString()),
        ) { it.toShelf() }
        return CellarTree(
            cellar = cellar,
            shelves = shelves.map { shelf ->
                val compartments = sql.queryList(
                    "SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} WHERE shelf_id = ? ORDER BY sort_order, id",
                    arrayOf(shelf.id.toString()),
                ) { it.toCompartment() }
                ShelfTree(
                    shelf = shelf,
                    compartments = compartments.map { compartment ->
                        val levels = sql.queryList(
                            "SELECT * FROM ${VinariumDb.TABLE_LEVEL} WHERE compartment_id = ? " +
                                "ORDER BY sort_order, level_number, id",
                            arrayOf(compartment.id.toString()),
                        ) { it.toLevel() }
                        val slots = loadSlotsForCompartment(sql, compartment.id)
                        val byLevel = slots.groupBy { it.level }
                        CompartmentTree(
                            compartment = compartment,
                            levels = levels.map { level ->
                                LevelTree(
                                    level = level,
                                    slots = byLevel[level.levelNumber].orEmpty().map { slot ->
                                        SlotWithOccupant(slot, occupantBySlot[slot.id])
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    /**
     * Creates a shelf with [compartmentCount] compartments laid out by
     * [levelsConfig] (one entry per level) and storage [kind]. Creates the
     * default cellar when none exists. Returns the new shelf.
     */
    fun createShelf(
        name: String,
        compartmentCount: Int,
        levelsConfig: List<LevelConfig> = Defaults.DEFAULT_LEVELS_CONFIG,
        kind: ShelfKind = ShelfKind.SHELF,
    ): Shelf {
        requireStandalone()
        val cleanName = Validation.requireName(name, "name")
        if (compartmentCount !in 1..Defaults.MAX_COMPARTMENTS) {
            throw ValidationException("compartmentCount must be 1..${Defaults.MAX_COMPARTMENTS}")
        }
        val levels = Defaults.validateLevelsConfig(levelsConfig)
        val slotsPerCompartment = Defaults.slotsPerCompartment(levels)
        if (compartmentCount * slotsPerCompartment > Defaults.MAX_SLOTS_PER_SHELF_CALL) {
            throw ValidationException(
                "A shelf call may insert at most ${Defaults.MAX_SLOTS_PER_SHELF_CALL} slots",
            )
        }
        return helper.transaction { sql ->
            val cellar = ensureActiveCellar(sql)
            val existingCount = sql.count(VinariumDb.TABLE_SHELF, "cellar_id = ?", arrayOf(cellar.id.toString()))
            if (existingCount + 1 > Defaults.MAX_SHELVES_PER_CELLAR) {
                throw ValidationException("A cellar may contain at most ${Defaults.MAX_SHELVES_PER_CELLAR} shelves")
            }
            insertShelfInternal(sql, cellar.id, cleanName, existingCount, compartmentCount, levels, kind)
        }
    }

    fun updateShelf(shelfId: Long, name: String, kind: ShelfKind? = null): Shelf {
        requireStandalone()
        val cleanName = Validation.requireName(name, "name")
        return helper.transaction { sql ->
            val shelf = loadShelf(sql, shelfId) ?: throw NotFoundException("Shelf $shelfId not found")
            val values = ContentValues().apply {
                put("name", cleanName)
                if (kind != null) put("kind", kind.wire)
            }
            sql.update(VinariumDb.TABLE_SHELF, values, "id = ?", arrayOf(shelfId.toString()))
            shelf.copy(name = cleanName, kind = kind ?: shelf.kind)
        }
    }

    /** Sets shelf order from [shelfIds] in the active cellar; must list every shelf exactly once. */
    fun reorderShelves(shelfIds: List<Long>) {
        requireStandalone()
        helper.transaction { sql ->
            val cellar = resolveActiveCellar(sql) ?: throw NotFoundException("Cellar not found")
            val existing = sql.queryList(
                "SELECT * FROM ${VinariumDb.TABLE_SHELF} WHERE cellar_id = ? ORDER BY sort_order, id",
                arrayOf(cellar.id.toString()),
            ) { it.toShelf() }
            if (shelfIds.size != existing.size || shelfIds.toSet() != existing.map { it.id }.toSet()) {
                throw ValidationException("shelfIds must contain every shelf id exactly once")
            }
            shelfIds.forEachIndexed { index, id ->
                val values = ContentValues().apply { put("sort_order", index) }
                sql.update(VinariumDb.TABLE_SHELF, values, "id = ?", arrayOf(id.toString()))
            }
        }
    }

    /** Deletes a shelf; bottles in its slots are parked. Returns moved bottle count. */
    fun deleteShelf(shelfId: Long): Int = helper.transaction { sql ->
        requireStandalone()
        val shelf = loadShelf(sql, shelfId) ?: throw NotFoundException("Shelf $shelfId not found")
        val moved = parkBottlesInShelf(sql, shelfId)
        sql.delete(VinariumDb.TABLE_SHELF, "id = ?", arrayOf(shelfId.toString()))
        renumberShelves(sql, shelf.cellarId)
        moved
    }

    fun addCompartment(shelfId: Long, label: String? = null): Compartment {
        requireStandalone()
        return helper.transaction { sql ->
            val shelf = loadShelf(sql, shelfId) ?: throw NotFoundException("Shelf $shelfId not found")
            val existing = sql.queryList(
                "SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} WHERE shelf_id = ? ORDER BY sort_order, id",
                arrayOf(shelf.id.toString()),
            ) { it.toCompartment() }
            if (existing.size + 1 > Defaults.MAX_COMPARTMENTS_PER_SHELF) {
                throw ValidationException(
                    "A shelf may contain at most ${Defaults.MAX_COMPARTMENTS_PER_SHELF} compartments",
                )
            }
            val resolvedLabel = if (label.isNullOrBlank()) {
                nextDefaultCompartmentLabel(existing.map { it.label })
            } else {
                Validation.requireName(label, "label")
            }
            val uuid = newUuid()
            val values = ContentValues().apply {
                put("shelf_id", shelf.id)
                put("label", resolvedLabel)
                put("sort_order", existing.size)
            }
            val id = insertWithMeta(sql, VinariumDb.TABLE_COMPARTMENT, uuid, values)
            loadCompartment(sql, id)!!
        }
    }

    fun updateCompartment(compartmentId: Long, label: String): Compartment {
        requireStandalone()
        val cleanLabel = Validation.requireName(label, "label")
        return helper.transaction { sql ->
            val compartment = loadCompartment(sql, compartmentId)
                ?: throw NotFoundException("Compartment $compartmentId not found")
            val values = ContentValues().apply { put("label", cleanLabel) }
            sql.update(VinariumDb.TABLE_COMPARTMENT, values, "id = ?", arrayOf(compartmentId.toString()))
            compartment.copy(label = cleanLabel)
        }
    }

    /**
     * Rebuilds all levels and slots of a compartment. Bottles occupying old
     * slots are parked. Returns the number of moved bottles.
     */
    fun reconfigureCompartment(compartmentId: Long, levelsConfig: List<LevelConfig>): Int {
        requireStandalone()
        val levels = Defaults.validateLevelsConfig(levelsConfig)
        return helper.transaction { sql ->
            loadCompartment(sql, compartmentId)
                ?: throw NotFoundException("Compartment $compartmentId not found")
            val moved = parkBottlesInCompartment(sql, compartmentId)
            sql.delete(VinariumDb.TABLE_SLOT, "compartment_id = ?", arrayOf(compartmentId.toString()))
            sql.delete(VinariumDb.TABLE_LEVEL, "compartment_id = ?", arrayOf(compartmentId.toString()))
            insertLevelsAndSlots(sql, compartmentId, levels)
            moved
        }
    }

    /** Deletes a compartment; bottles in its slots are parked. Returns moved count. */
    fun deleteCompartment(compartmentId: Long): Int = helper.transaction { sql ->
        requireStandalone()
        val compartment = loadCompartment(sql, compartmentId)
            ?: throw NotFoundException("Compartment $compartmentId not found")
        val moved = parkBottlesInCompartment(sql, compartmentId)
        sql.delete(VinariumDb.TABLE_COMPARTMENT, "id = ?", arrayOf(compartmentId.toString()))
        renumberDefaultCompartmentLabels(sql, compartment.shelfId)
        moved
    }

    fun listSlots(compartmentId: Long): List<SlotWithOccupant> {
        val sql = helper.readableDatabase
        val occupants = loadAllBottleDetails(sql)
            .mapNotNull { detail -> detail.slot?.let { it.id to detail } }
            .toMap()
        return loadSlotsForCompartment(sql, compartmentId).map { slot ->
            SlotWithOccupant(slot, occupants[slot.id])
        }
    }

    fun listFreeSlots(compartmentId: Long? = null): List<Slot> {
        val sql = helper.readableDatabase
        val where = StringBuilder("NOT EXISTS (SELECT 1 FROM ${VinariumDb.TABLE_BOTTLE} b WHERE b.slot_id = s.id)")
        val args = mutableListOf<String>()
        if (compartmentId != null) {
            where.append(" AND s.compartment_id = ?")
            args += compartmentId.toString()
        }
        return sql.queryList(
            "SELECT s.* FROM ${VinariumDb.TABLE_SLOT} s WHERE $where " +
                "ORDER BY s.compartment_id, s.level, CASE s.row WHEN 'front' THEN 0 ELSE 1 END, s.column",
            args.toTypedArray(),
        ) { it.toSlot() }
    }

    fun listOccupiedSlots(compartmentId: Long? = null): List<SlotWithOccupant> {
        val items = loadAllBottleDetails(helper.readableDatabase)
            .filter { it.slot != null && (compartmentId == null || it.slot.compartmentId == compartmentId) }
            .map { SlotWithOccupant(it.slot!!, it) }
        return items.sortedWith(slotOccupantComparator)
    }

    fun getSlotOccupant(slotId: Long): BottleDetail? {
        val sql = helper.readableDatabase
        val bottleId = sql.queryFirst(
            "SELECT id FROM ${VinariumDb.TABLE_BOTTLE} WHERE slot_id = ? LIMIT 1",
            arrayOf(slotId.toString()),
        ) { it.getLong(0) } ?: return null
        return loadBottleDetailById(sql, bottleId)
    }

    // =======================================================================
    // Catalog: producers
    // =======================================================================

    fun listProducers(): List<Producer> = helper.readableDatabase.queryList(
        "SELECT * FROM ${VinariumDb.TABLE_PRODUCER} ORDER BY name COLLATE NOCASE, id",
    ) { it.toProducer() }

    fun getProducer(producerId: Long): Producer? = loadProducer(helper.readableDatabase, producerId)

    fun createProducer(input: ProducerInput): Producer {
        val clean = Validation.cleanProducer(input)
        return helper.transaction { sql ->
            val uuid = newUuid()
            val values = ContentValues().apply {
                put("name", clean.name)
                putNullable("country", clean.country)
                putNullable("region", clean.region)
                putNullable("website", clean.website)
                putNullable("notes", clean.notes)
            }
            val id = insertWithMeta(sql, VinariumDb.TABLE_PRODUCER, uuid, values)
            val producer = loadProducer(sql, id)!!
            enqueueOutbox(sql, OutboxOps.PRODUCER_CREATE, producer.uuid, OutboxPayloads.producerCreate(producer))
            producer
        }
    }

    fun updateProducer(producerId: Long, input: ProducerInput): Producer {
        val clean = Validation.cleanProducer(input)
        return helper.transaction { sql ->
            val existing = loadProducer(sql, producerId)
                ?: throw NotFoundException("Producer $producerId not found")
            val values = ContentValues().apply {
                put("name", clean.name)
                putNullable("country", clean.country)
                putNullable("region", clean.region)
                putNullable("website", clean.website)
                putNullable("notes", clean.notes)
            }
            sql.update(VinariumDb.TABLE_PRODUCER, values, "id = ?", arrayOf(producerId.toString()))
            val updated = existing.copy(
                name = clean.name,
                country = clean.country,
                region = clean.region,
                website = clean.website,
                notes = clean.notes,
            )
            enqueueOutbox(sql, OutboxOps.PRODUCER_UPDATE, updated.uuid, OutboxPayloads.producerUpdate(updated))
            updated
        }
    }

    /** Deletes a producer and cascades to its wines, vintages, purchases and bottles. */
    fun deleteProducer(producerId: Long) {
        var vintageUuids = emptyList<String>()
        var tastingUuids = emptyList<String>()
        helper.transaction { sql ->
            val producer = loadProducer(sql, producerId)
                ?: throw NotFoundException("Producer $producerId not found")
            vintageUuids = sql.queryList(
                "SELECT v.uuid FROM ${VinariumDb.TABLE_VINTAGE} v " +
                    "JOIN ${VinariumDb.TABLE_WINE} w ON v.wine_id = w.id WHERE w.producer_id = ?",
                arrayOf(producerId.toString()),
            ) { it.getString(0) }
            tastingUuids = sql.queryList(
                "SELECT t.uuid FROM ${VinariumDb.TABLE_TASTING} t " +
                    "JOIN ${VinariumDb.TABLE_BOTTLE} b ON t.bottle_id = b.id " +
                    "JOIN ${VinariumDb.TABLE_PURCHASE} pu ON b.purchase_id = pu.id " +
                    "JOIN ${VinariumDb.TABLE_VINTAGE} v ON pu.vintage_id = v.id " +
                    "JOIN ${VinariumDb.TABLE_WINE} w ON v.wine_id = w.id WHERE w.producer_id = ?",
                arrayOf(producerId.toString()),
            ) { it.getString(0) }
            sql.delete(VinariumDb.TABLE_PRODUCER, "id = ?", arrayOf(producerId.toString()))
            enqueueOutbox(sql, OutboxOps.PRODUCER_DELETE, producer.uuid, OutboxPayloads.producerDelete(producer.uuid))
        }
        cleanupPhotos(vintageUuids, tastingUuids)
    }

    // =======================================================================
    // Catalog: wines
    // =======================================================================

    fun listWines(producerId: Long? = null): List<Wine> {
        val sql = helper.readableDatabase
        return if (producerId == null) {
            sql.queryList("SELECT * FROM ${VinariumDb.TABLE_WINE} ORDER BY name COLLATE NOCASE, id") { it.toWine() }
        } else {
            sql.queryList(
                "SELECT * FROM ${VinariumDb.TABLE_WINE} WHERE producer_id = ? ORDER BY name COLLATE NOCASE, id",
                arrayOf(producerId.toString()),
            ) { it.toWine() }
        }
    }

    fun listWinesWithProducer(): List<WineWithProducer> = buildWineWithProducer(helper.readableDatabase)

    fun getWine(wineId: Long): Wine? = loadWine(helper.readableDatabase, wineId)

    fun createWine(producerId: Long, input: WineInput): Wine {
        val clean = Validation.cleanWine(input)
        return helper.transaction { sql ->
            val producer = loadProducer(sql, producerId)
                ?: throw NotFoundException("Producer $producerId not found")
            val uuid = newUuid()
            val values = ContentValues().apply {
                put("producer_id", producer.id)
                put("name", clean.name)
                put("color", clean.color.wire)
                putNullable("appellation", clean.appellation)
                putNullable("notes", clean.notes)
                putNullable("barcode", clean.barcode)
            }
            val id = insertWithMeta(sql, VinariumDb.TABLE_WINE, uuid, values)
            val wine = loadWine(sql, id)!!
            enqueueOutbox(sql, OutboxOps.WINE_CREATE, wine.uuid, OutboxPayloads.wineCreate(wine, producer.uuid))
            wine
        }
    }

    fun updateWine(wineId: Long, input: WineInput): Wine {
        val clean = Validation.cleanWine(input)
        return helper.transaction { sql ->
            val existing = loadWine(sql, wineId) ?: throw NotFoundException("Wine $wineId not found")
            val values = ContentValues().apply {
                put("name", clean.name)
                put("color", clean.color.wire)
                putNullable("appellation", clean.appellation)
                putNullable("notes", clean.notes)
                putNullable("barcode", clean.barcode)
            }
            sql.update(VinariumDb.TABLE_WINE, values, "id = ?", arrayOf(wineId.toString()))
            val updated = existing.copy(
                name = clean.name,
                color = clean.color,
                appellation = clean.appellation,
                notes = clean.notes,
                barcode = clean.barcode,
            )
            enqueueOutbox(sql, OutboxOps.WINE_UPDATE, updated.uuid, OutboxPayloads.wineUpdate(updated))
            updated
        }
    }

    /** Deletes a wine and cascades to its vintages, purchases, bottles and tastings. */
    fun deleteWine(wineId: Long) {
        var vintageUuids = emptyList<String>()
        var tastingUuids = emptyList<String>()
        helper.transaction { sql ->
            val wine = loadWine(sql, wineId) ?: throw NotFoundException("Wine $wineId not found")
            vintageUuids = sql.queryList(
                "SELECT uuid FROM ${VinariumDb.TABLE_VINTAGE} WHERE wine_id = ?",
                arrayOf(wineId.toString()),
            ) { it.getString(0) }
            tastingUuids = sql.queryList(
                "SELECT t.uuid FROM ${VinariumDb.TABLE_TASTING} t " +
                    "JOIN ${VinariumDb.TABLE_BOTTLE} b ON t.bottle_id = b.id " +
                    "JOIN ${VinariumDb.TABLE_PURCHASE} pu ON b.purchase_id = pu.id " +
                    "JOIN ${VinariumDb.TABLE_VINTAGE} v ON pu.vintage_id = v.id WHERE v.wine_id = ?",
                arrayOf(wineId.toString()),
            ) { it.getString(0) }
            sql.delete(VinariumDb.TABLE_WINE, "id = ?", arrayOf(wineId.toString()))
            enqueueOutbox(sql, OutboxOps.WINE_DELETE, wine.uuid, OutboxPayloads.wineDelete(wine.uuid))
        }
        cleanupPhotos(vintageUuids, tastingUuids)
    }

    fun findWinesByBarcode(barcode: String): List<Wine> {
        val clean = barcode.trim()
        if (clean.isEmpty()) return emptyList()
        return helper.readableDatabase.queryList(
            "SELECT * FROM ${VinariumDb.TABLE_WINE} WHERE barcode = ? ORDER BY name COLLATE NOCASE, id",
            arrayOf(clean),
        ) { it.toWine() }
    }

    // =======================================================================
    // Catalog: vintages
    // =======================================================================

    fun listVintages(wineId: Long? = null): List<Vintage> {
        val sql = helper.readableDatabase
        return if (wineId == null) {
            sql.queryList("SELECT * FROM ${VinariumDb.TABLE_VINTAGE} ORDER BY year DESC, id") { it.toVintage() }
        } else {
            sql.queryList(
                "SELECT * FROM ${VinariumDb.TABLE_VINTAGE} WHERE wine_id = ? ORDER BY year DESC, id",
                arrayOf(wineId.toString()),
            ) { it.toVintage() }
        }
    }

    fun getVintage(vintageId: Long): Vintage? = loadVintage(helper.readableDatabase, vintageId)

    fun createVintage(wineId: Long, input: VintageInput): Vintage {
        val clean = Validation.cleanVintage(input, LocalDate.now().year)
        return helper.transaction { sql ->
            val wine = loadWine(sql, wineId) ?: throw NotFoundException("Wine $wineId not found")
            val uuid = newUuid()
            val values = ContentValues().apply {
                put("wine_id", wine.id)
                putVintageFields(this, clean)
            }
            val id = insertWithMeta(sql, VinariumDb.TABLE_VINTAGE, uuid, values)
            val vintage = loadVintage(sql, id)!!
            enqueueOutbox(
                sql,
                OutboxOps.VINTAGE_CREATE,
                vintage.uuid,
                OutboxPayloads.vintageCreate(vintage, wine.uuid),
            )
            vintage
        }
    }

    fun updateVintage(vintageId: Long, input: VintageInput): Vintage {
        val clean = Validation.cleanVintage(input, LocalDate.now().year)
        return helper.transaction { sql ->
            val existing = loadVintage(sql, vintageId)
                ?: throw NotFoundException("Vintage $vintageId not found")
            val values = ContentValues().apply { putVintageFields(this, clean) }
            sql.update(VinariumDb.TABLE_VINTAGE, values, "id = ?", arrayOf(vintageId.toString()))
            val updated = existing.copy(
                year = clean.year,
                sweetness = clean.sweetness,
                alcoholPercent = clean.alcoholPercent,
                grapeVarieties = clean.grapeVarieties,
                drinkFromYear = clean.drinkFromYear,
                drinkUntilYear = clean.drinkUntilYear,
                externalRating = clean.externalRating,
                externalRatingSource = clean.externalRatingSource,
                description = clean.description,
                referenceUrl = clean.referenceUrl,
            )
            enqueueOutbox(
                sql,
                OutboxOps.VINTAGE_UPDATE,
                updated.uuid,
                OutboxPayloads.vintageUpdate(updated),
            )
            updated
        }
    }

    /** Deletes a vintage and cascades to purchases, bottles, tastings and local photos. */
    fun deleteVintage(vintageId: Long) {
        var vintageUuid = ""
        var tastingUuids = emptyList<String>()
        helper.transaction { sql ->
            val vintage = loadVintage(sql, vintageId)
                ?: throw NotFoundException("Vintage $vintageId not found")
            vintageUuid = vintage.uuid
            tastingUuids = sql.queryList(
                "SELECT t.uuid FROM ${VinariumDb.TABLE_TASTING} t " +
                    "JOIN ${VinariumDb.TABLE_BOTTLE} b ON t.bottle_id = b.id " +
                    "JOIN ${VinariumDb.TABLE_PURCHASE} pu ON b.purchase_id = pu.id WHERE pu.vintage_id = ?",
                arrayOf(vintageId.toString()),
            ) { it.getString(0) }
            sql.delete(VinariumDb.TABLE_VINTAGE, "id = ?", arrayOf(vintageId.toString()))
            enqueueOutbox(
                sql,
                OutboxOps.VINTAGE_DELETE,
                vintage.uuid,
                OutboxPayloads.vintageDelete(vintage.uuid),
            )
        }
        cleanupPhotos(listOf(vintageUuid), tastingUuids)
    }

    // =======================================================================
    // Search
    // =======================================================================

    /**
     * Accent- and case-insensitive full-text search over producers, wines
     * (with producer name) and bottles (producer/wine/year/barcode).
     * An empty query returns empty results.
     */
    fun search(query: String): SearchResults {
        if (query.isBlank()) return SearchResults(emptyList(), emptyList(), emptyList())
        val sql = helper.readableDatabase
        val producers = loadProducers(sql).filter { Search.matchesProducer(it, query) }
        val wines = buildWineWithProducer(sql).filter { Search.matchesWine(it, query) }
        val bottles = loadAllBottleDetails(sql).filter { Search.matchesBottle(it, query) }
        return SearchResults(producers, wines, bottles)
    }

    fun searchBottles(query: String): List<BottleDetail> {
        if (query.isBlank()) return emptyList()
        return loadAllBottleDetails(helper.readableDatabase).filter { Search.matchesBottle(it, query) }
    }

    // =======================================================================
    // Purchases and bottles
    // =======================================================================

    /**
     * Creates a purchase and [PurchaseInput.quantity] bottles, all parked by
     * default. When [placement] is given, entry `i` is the optional slot id
     * for bottle `i` (null = parked); each target slot must be free.
     */
    fun createPurchase(
        vintageId: Long,
        input: PurchaseInput,
        placement: List<Long?>? = null,
    ): PurchaseResult {
        val clean = Validation.cleanPurchase(input) { Dates.normalizeTimestampOrDate(it) }
        val purchasedAt = clean.purchasedAt ?: Dates.formatTimestamp()
        if (placement != null) {
            if (placement.size > clean.quantity) {
                throw ValidationException("placement cannot list more entries than quantity")
            }
            val nonNull = placement.filterNotNull()
            if (nonNull.size != nonNull.toSet().size) {
                throw ValidationException("placement contains the same slot twice")
            }
        }
        return helper.transaction { sql ->
            val vintage = loadVintage(sql, vintageId)
                ?: throw NotFoundException("Vintage $vintageId not found")
            val slotByIndex = mutableMapOf<Int, Slot>()
            placement?.forEachIndexed { index, slotId ->
                if (slotId != null) {
                    slotByIndex[index] = requireFreeSlot(sql, slotId)
                }
            }
            val purchaseUuid = newUuid()
            val purchaseValues = ContentValues().apply {
                put("vintage_id", vintage.id)
                put("purchased_at", purchasedAt)
                putNullable("vendor", clean.vendor)
                putNullable("unit_price", clean.unitPrice)
                putNullable("currency", clean.currency)
                put("quantity", clean.quantity)
                put("bottle_size_ml", clean.bottleSizeMl)
                putNullable("notes", clean.notes)
            }
            val purchaseId = insertWithMeta(sql, VinariumDb.TABLE_PURCHASE, purchaseUuid, purchaseValues)
            val bottles = ArrayList<Bottle>(clean.quantity)
            for (index in 0 until clean.quantity) {
                val bottleUuid = newUuid()
                val slot = slotByIndex[index]
                val values = ContentValues().apply {
                    put("purchase_id", purchaseId)
                    putNullable("slot_id", slot?.id)
                    put("status", BottleStatus.IN_STORAGE.wire)
                    putNull("event_date")
                    putNull("event_recipient")
                    putNull("event_note")
                    putNull("notes")
                }
                val bottleId = insertWithMeta(sql, VinariumDb.TABLE_BOTTLE, bottleUuid, values)
                bottles += loadBottle(sql, bottleId)!!
            }
            val purchase = loadPurchase(sql, purchaseId)!!
            enqueueOutbox(
                sql,
                OutboxOps.PURCHASE_CREATE,
                purchase.uuid,
                OutboxPayloads.purchaseCreate(purchase, vintage.uuid, bottles.map { it.uuid }),
            )
            for (bottle in bottles) {
                val slot = bottle.slotId?.let { loadSlot(sql, it) }
                if (slot != null) {
                    enqueueOutbox(
                        sql,
                        OutboxOps.BOTTLE_MOVE,
                        bottle.uuid,
                        OutboxPayloads.bottleMove(bottle.uuid, slot.uuid),
                    )
                }
            }
            PurchaseResult(purchase, bottles)
        }
    }

    /**
     * Updates purchase metadata. Changing [PurchaseInput.quantity] does not
     * add or remove bottles (use bottle operations for that).
     */
    fun updatePurchase(purchaseId: Long, input: PurchaseInput): Purchase {
        val clean = Validation.cleanPurchase(input) { Dates.normalizeTimestampOrDate(it) }
        return helper.transaction { sql ->
            val existing = loadPurchase(sql, purchaseId)
                ?: throw NotFoundException("Purchase $purchaseId not found")
            val purchasedAt = clean.purchasedAt ?: existing.purchasedAt
            val values = ContentValues().apply {
                put("purchased_at", purchasedAt)
                putNullable("vendor", clean.vendor)
                putNullable("unit_price", clean.unitPrice)
                putNullable("currency", clean.currency)
                put("quantity", clean.quantity)
                put("bottle_size_ml", clean.bottleSizeMl)
                putNullable("notes", clean.notes)
            }
            sql.update(VinariumDb.TABLE_PURCHASE, values, "id = ?", arrayOf(purchaseId.toString()))
            val updated = existing.copy(
                purchasedAt = purchasedAt,
                vendor = clean.vendor,
                unitPrice = clean.unitPrice,
                currency = clean.currency,
                quantity = clean.quantity,
                bottleSizeMl = clean.bottleSizeMl,
                notes = clean.notes,
            )
            enqueueOutbox(
                sql,
                OutboxOps.PURCHASE_UPDATE,
                updated.uuid,
                OutboxPayloads.purchaseUpdate(updated),
            )
            updated
        }
    }

    /** Deletes a purchase; refused while bottles are still attached. */
    fun deletePurchase(purchaseId: Long) = helper.transaction { sql ->
        val purchase = loadPurchase(sql, purchaseId)
            ?: throw NotFoundException("Purchase $purchaseId not found")
        val bottleCount = sql.count(VinariumDb.TABLE_BOTTLE, "purchase_id = ?", arrayOf(purchaseId.toString()))
        if (bottleCount > 0) {
            throw ValidationException(
                "Cannot delete purchase: $bottleCount bottle(s) attached; remove them first",
            )
        }
        sql.delete(VinariumDb.TABLE_PURCHASE, "id = ?", arrayOf(purchaseId.toString()))
        enqueueOutbox(
            sql,
            OutboxOps.PURCHASE_DELETE,
            purchase.uuid,
            OutboxPayloads.purchaseDelete(purchase.uuid),
        )
    }

    fun listBottles(
        filter: BottleFilter = BottleFilter(),
        sort: BottleSort = BottleSort.RECENT_PURCHASE,
    ): List<BottleDetail> =
        BottleFiltering.filterAndSort(loadAllBottleDetails(helper.readableDatabase), filter, sort)

    fun getBottleDetail(bottleId: Long): BottleDetail? =
        loadBottleDetailById(helper.readableDatabase, bottleId)

    fun getParkedBottles(): List<BottleDetail> = listBottles(
        BottleFilter(status = BottleStatus.IN_STORAGE, parkedOnly = true),
        BottleSort.RECENT_PURCHASE,
    )

    /** Moves a bottle to [slotId], or parks it when null. */
    fun moveBottle(bottleId: Long, slotId: Long?): Bottle = helper.transaction { sql ->
        val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
        if (bottle.status != BottleStatus.IN_STORAGE) {
            throw ValidationException("Bottle is not in storage")
        }
        if (bottle.slotId == slotId) return@transaction bottle
        val slotUuid: String? = if (slotId != null) {
            val slot = requireFreeSlot(sql, slotId, ignoreBottleId = bottle.id)
            slot.uuid
        } else {
            null
        }
        val values = ContentValues().apply { putNullable("slot_id", slotId) }
        sql.update(VinariumDb.TABLE_BOTTLE, values, "id = ?", arrayOf(bottleId.toString()))
        val updated = bottle.copy(slotId = slotId)
        enqueueOutbox(
            sql,
            OutboxOps.BOTTLE_MOVE,
            updated.uuid,
            OutboxPayloads.bottleMove(updated.uuid, slotUuid),
        )
        updated
    }

    /** Swaps the slots of two in-storage bottles (either slot may be null). */
    fun swapBottles(bottleId: Long, targetBottleId: Long): Pair<Bottle, Bottle> {
        if (bottleId == targetBottleId) throw ValidationException("Cannot swap a bottle with itself")
        return helper.transaction { sql ->
            val first = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            val second = loadBottle(sql, targetBottleId)
                ?: throw NotFoundException("Bottle $targetBottleId not found")
            if (first.status != BottleStatus.IN_STORAGE || second.status != BottleStatus.IN_STORAGE) {
                throw ValidationException("Both bottles must be in storage to swap")
            }
            if (first.slotId == second.slotId) return@transaction first to second
            sql.update(
                VinariumDb.TABLE_BOTTLE,
                ContentValues().apply { putNullable("slot_id", second.slotId) },
                "id = ?",
                arrayOf(first.id.toString()),
            )
            sql.update(
                VinariumDb.TABLE_BOTTLE,
                ContentValues().apply { putNullable("slot_id", first.slotId) },
                "id = ?",
                arrayOf(second.id.toString()),
            )
            enqueueOutbox(
                sql,
                OutboxOps.BOTTLE_SWAP,
                first.uuid,
                OutboxPayloads.bottleSwap(first.uuid, second.uuid),
            )
            first.copy(slotId = second.slotId) to second.copy(slotId = first.slotId)
        }
    }

    /**
     * Consumes an in-storage bottle and records its tasting atomically.
     * Sends a single `bottle_consume` outbox operation carrying the tasting.
     */
    fun consumeBottle(bottleId: Long, tasting: TastingInput = TastingInput()): ConsumeResult {
        val now = Instant.now()
        val clean = Validation.cleanTasting(tasting, { Dates.normalizeTimestampOrDate(it) }, now)
        val tastedAt = clean.tastedAt ?: Dates.formatTimestamp(now)
        return helper.transaction { sql ->
            val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            if (bottle.status != BottleStatus.IN_STORAGE) {
                throw ValidationException("Bottle is not in storage")
            }
            val tastingUuid = newUuid()
            val tastingValues = ContentValues().apply {
                put("bottle_id", bottle.id)
                put("tasted_at", tastedAt)
                putNullable("rating", clean.rating)
                putNullable("notes", clean.notes)
                putNullable("occasion", clean.occasion)
                putNullable("companions", clean.companions)
                putNullable("would_rebuy", clean.wouldRebuy)
                putNull("photo_file_ids")
            }
            val tastingId = insertWithMeta(sql, VinariumDb.TABLE_TASTING, tastingUuid, tastingValues)
            val bottleValues = ContentValues().apply {
                put("status", BottleStatus.CONSUMED.wire)
                putNull("slot_id")
            }
            sql.update(VinariumDb.TABLE_BOTTLE, bottleValues, "id = ?", arrayOf(bottleId.toString()))
            val updatedBottle = bottle.copy(status = BottleStatus.CONSUMED, slotId = null)
            val newTasting = loadTasting(sql, tastingId)!!
            enqueueOutbox(
                sql,
                OutboxOps.BOTTLE_CONSUME,
                updatedBottle.uuid,
                OutboxPayloads.bottleConsume(updatedBottle.uuid, newTasting.uuid, newTasting),
            )
            ConsumeResult(updatedBottle, newTasting)
        }
    }

    /** Restores a bottle to storage as parked and clears gift/loss events. */
    fun restoreBottle(bottleId: Long): Bottle = helper.transaction { sql ->
        val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
        val changed = bottle.status != BottleStatus.IN_STORAGE ||
            bottle.slotId != null ||
            bottle.eventDate != null ||
            bottle.eventRecipient != null ||
            bottle.eventNote != null
        if (!changed) return@transaction bottle
        val values = ContentValues().apply {
            put("status", BottleStatus.IN_STORAGE.wire)
            putNull("slot_id")
            putNull("event_date")
            putNull("event_recipient")
            putNull("event_note")
        }
        sql.update(VinariumDb.TABLE_BOTTLE, values, "id = ?", arrayOf(bottleId.toString()))
        val updated = bottle.copy(
            status = BottleStatus.IN_STORAGE,
            slotId = null,
            eventDate = null,
            eventRecipient = null,
            eventNote = null,
        )
        enqueueOutbox(
            sql,
            OutboxOps.BOTTLE_RESTORE,
            updated.uuid,
            OutboxPayloads.bottleRestore(updated.uuid),
        )
        updated
    }

    fun giftBottle(
        bottleId: Long,
        recipient: String,
        date: String? = null,
        occasion: String? = null,
    ): Bottle {
        val cleanRecipient = Validation.requireName(recipient, "recipient")
        val eventDate = resolveEventDate(date)
        val note = Validation.trimmedOrNull(occasion)
        Validation.checkLength(note, "occasion", Validation.TEXT_MAX)
        return helper.transaction { sql ->
            val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            if (bottle.status != BottleStatus.IN_STORAGE) {
                throw ValidationException("Bottle is not in storage")
            }
            val values = ContentValues().apply {
                put("status", BottleStatus.GIFTED.wire)
                putNull("slot_id")
                put("event_date", eventDate)
                put("event_recipient", cleanRecipient)
                putNullable("event_note", note)
            }
            sql.update(VinariumDb.TABLE_BOTTLE, values, "id = ?", arrayOf(bottleId.toString()))
            val updated = bottle.copy(
                status = BottleStatus.GIFTED,
                slotId = null,
                eventDate = eventDate,
                eventRecipient = cleanRecipient,
                eventNote = note,
            )
            enqueueOutbox(
                sql,
                OutboxOps.BOTTLE_GIFT,
                updated.uuid,
                OutboxPayloads.bottleGift(updated.uuid, cleanRecipient, eventDate, note),
            )
            updated
        }
    }

    fun loseBottle(bottleId: Long, date: String? = null, note: String? = null): Bottle {
        val eventDate = resolveEventDate(date)
        val cleanNote = Validation.trimmedOrNull(note)
        Validation.checkLength(cleanNote, "note", Validation.TEXT_MAX)
        return helper.transaction { sql ->
            val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            if (bottle.status != BottleStatus.IN_STORAGE) {
                throw ValidationException("Bottle is not in storage")
            }
            val values = ContentValues().apply {
                put("status", BottleStatus.LOST.wire)
                putNull("slot_id")
                put("event_date", eventDate)
                putNull("event_recipient")
                putNullable("event_note", cleanNote)
            }
            sql.update(VinariumDb.TABLE_BOTTLE, values, "id = ?", arrayOf(bottleId.toString()))
            val updated = bottle.copy(
                status = BottleStatus.LOST,
                slotId = null,
                eventDate = eventDate,
                eventRecipient = null,
                eventNote = cleanNote,
            )
            enqueueOutbox(
                sql,
                OutboxOps.BOTTLE_LOSE,
                updated.uuid,
                OutboxPayloads.bottleLose(updated.uuid, eventDate, cleanNote),
            )
            updated
        }
    }

    /** Deletes a bottle; its tastings (and their local photos) are removed too. */
    fun deleteBottle(bottleId: Long) {
        var tastingUuids = emptyList<String>()
        helper.transaction { sql ->
            val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            tastingUuids = sql.queryList(
                "SELECT uuid FROM ${VinariumDb.TABLE_TASTING} WHERE bottle_id = ?",
                arrayOf(bottleId.toString()),
            ) { it.getString(0) }
            sql.delete(VinariumDb.TABLE_BOTTLE, "id = ?", arrayOf(bottleId.toString()))
            enqueueOutbox(
                sql,
                OutboxOps.BOTTLE_DELETE,
                bottle.uuid,
                OutboxPayloads.bottleDelete(bottle.uuid),
            )
        }
        tastingUuids.forEach { photoStore.deleteDir("tastings/${safeSegment(it)}") }
    }

    // =======================================================================
    // Tastings
    // =======================================================================

    /** Records a tasting on a bottle that is still in storage. Does not change its status. */
    fun createTasting(bottleId: Long, input: TastingInput = TastingInput()): Tasting {
        val now = Instant.now()
        val clean = Validation.cleanTasting(input, { Dates.normalizeTimestampOrDate(it) }, now)
        val tastedAt = clean.tastedAt ?: Dates.formatTimestamp(now)
        return helper.transaction { sql ->
            val bottle = loadBottle(sql, bottleId) ?: throw NotFoundException("Bottle $bottleId not found")
            if (bottle.status != BottleStatus.IN_STORAGE) {
                throw ValidationException("Tastings can only be created for bottles in storage")
            }
            val uuid = newUuid()
            val values = ContentValues().apply {
                put("bottle_id", bottle.id)
                put("tasted_at", tastedAt)
                putNullable("rating", clean.rating)
                putNullable("notes", clean.notes)
                putNullable("occasion", clean.occasion)
                putNullable("companions", clean.companions)
                putNullable("would_rebuy", clean.wouldRebuy)
                putNull("photo_file_ids")
            }
            val id = insertWithMeta(sql, VinariumDb.TABLE_TASTING, uuid, values)
            val tasting = loadTasting(sql, id)!!
            enqueueOutbox(
                sql,
                OutboxOps.TASTING_CREATE,
                tasting.uuid,
                OutboxPayloads.tastingCreate(tasting, bottle.uuid),
            )
            tasting
        }
    }

    fun updateTasting(tastingId: Long, input: TastingInput): Tasting {
        val now = Instant.now()
        val clean = Validation.cleanTasting(input, { Dates.normalizeTimestampOrDate(it) }, now)
        return helper.transaction { sql ->
            val existing = loadTasting(sql, tastingId)
                ?: throw NotFoundException("Tasting $tastingId not found")
            val tastedAt = clean.tastedAt ?: existing.tastedAt
            val values = ContentValues().apply {
                put("tasted_at", tastedAt)
                putNullable("rating", clean.rating)
                putNullable("notes", clean.notes)
                putNullable("occasion", clean.occasion)
                putNullable("companions", clean.companions)
                putNullable("would_rebuy", clean.wouldRebuy)
            }
            sql.update(VinariumDb.TABLE_TASTING, values, "id = ?", arrayOf(tastingId.toString()))
            val updated = existing.copy(
                tastedAt = tastedAt,
                rating = clean.rating,
                notes = clean.notes,
                occasion = clean.occasion,
                companions = clean.companions,
                wouldRebuy = clean.wouldRebuy,
            )
            enqueueOutbox(
                sql,
                OutboxOps.TASTING_UPDATE,
                updated.uuid,
                OutboxPayloads.tastingUpdate(updated),
            )
            updated
        }
    }

    fun deleteTasting(tastingId: Long) {
        var uuid = ""
        helper.transaction { sql ->
            val tasting = loadTasting(sql, tastingId)
                ?: throw NotFoundException("Tasting $tastingId not found")
            uuid = tasting.uuid
            sql.delete(VinariumDb.TABLE_TASTING, "id = ?", arrayOf(tastingId.toString()))
            enqueueOutbox(
                sql,
                OutboxOps.TASTING_DELETE,
                tasting.uuid,
                OutboxPayloads.tastingDelete(tasting.uuid),
            )
        }
        photoStore.deleteDir("tastings/${safeSegment(uuid)}")
    }

    fun listTastings(bottleId: Long? = null): List<TastingDetail> {
        val sql = helper.readableDatabase
        val bottleDetails = loadAllBottleDetails(sql).associateBy { it.bottle.id }
        val tastings = if (bottleId == null) {
            loadAllTastings(sql)
        } else {
            sql.queryList(
                "SELECT * FROM ${VinariumDb.TABLE_TASTING} WHERE bottle_id = ?",
                arrayOf(bottleId.toString()),
            ) { it.toTasting() }
        }
        return tastings.mapNotNull { tasting ->
            val detail = bottleDetails[tasting.bottleId] ?: return@mapNotNull null
            TastingDetail(tasting, detail.bottle, detail.vintage, detail.wine, detail.producer)
        }.sortedWith(
            compareByDescending<TastingDetail> { Dates.parseTimestamp(it.tasting.tastedAt)?.toEpochMilli() ?: Long.MIN_VALUE }
                .thenByDescending { it.tasting.id },
        )
    }

    fun getTasting(tastingId: Long): TastingDetail? =
        listTastings().firstOrNull { it.tasting.id == tastingId }

    fun tastingStats(
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): TastingStats = Stats.tastingStats(listTastings(), now, zone)

    // =======================================================================
    // Dashboard statistics
    // =======================================================================

    fun dashboardStats(
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): DashboardStats {
        val sql = helper.readableDatabase
        val currentYear = now.atZone(zone).toLocalDate().year
        return Stats.dashboard(
            bottles = loadAllBottleDetails(sql),
            producers = loadProducers(sql),
            wines = loadWines(sql),
            vintages = loadVintages(sql),
            purchases = loadPurchases(sql),
            tastings = loadAllTastings(sql),
            currentYear = currentYear,
        )
    }

    /**
     * Cellar inventory report (in-storage bottles placed in the active cellar)
     * for the insurance PDF export. Parked bottles belong to no cellar and are
     * excluded.
     */
    fun inventoryReport(date: LocalDate = LocalDate.now()): InventoryReport {
        val sql = helper.readableDatabase
        val cellar = resolveActiveCellar(sql) ?: return InventoryReport.build(emptyList(), date)
        val slotIds = sql.queryList(
            "SELECT s.id FROM ${VinariumDb.TABLE_SLOT} s " +
                "JOIN ${VinariumDb.TABLE_COMPARTMENT} c ON s.compartment_id = c.id " +
                "JOIN ${VinariumDb.TABLE_SHELF} sh ON c.shelf_id = sh.id " +
                "WHERE sh.cellar_id = ?",
            arrayOf(cellar.id.toString()),
        ) { it.getLong(0) }.toSet()
        return InventoryReport.buildForCellar(loadAllBottleDetails(sql), date, slotIds)
    }

    /**
     * Builds the CSV export of bottles (see [CellarCsv] for the stable column
     * schema). With [activeCellarOnly] true, only bottles placed in slots of
     * the active cellar are exported; otherwise every local bottle is exported
     * (all statuses, parked bottles included). Works in standalone and
     * Nextcloud-linked modes alike.
     */
    fun exportCsv(
        activeCellarOnly: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): CellarCsvDocument {
        val sql = helper.readableDatabase
        val slotIds: Set<Long>? = if (!activeCellarOnly) {
            null
        } else {
            val cellar = resolveActiveCellar(sql)
            if (cellar == null) {
                emptySet()
            } else {
                sql.queryList(
                    "SELECT s.id FROM ${VinariumDb.TABLE_SLOT} s " +
                        "JOIN ${VinariumDb.TABLE_COMPARTMENT} c ON s.compartment_id = c.id " +
                        "JOIN ${VinariumDb.TABLE_SHELF} sh ON c.shelf_id = sh.id " +
                        "WHERE sh.cellar_id = ?",
                    arrayOf(cellar.id.toString()),
                ) { it.getLong(0) }.toSet()
            }
        }
        val maxRatings = loadMaxRatingByBottle(sql)
        return CellarCsv.build(loadAllBottleDetails(sql), slotIds, maxRatings, zone)
    }

    // =======================================================================
    // Local photos (vintage labels and tasting photos)
    // =======================================================================

    /**
     * Imports a label photo from a content [uri], stores it under
     * `photos/vintages/<vintageUuid>_<side>.jpg`, clears the server file id
     * (the sync layer fills it after upload) and enqueues
     * `vintage_photo_upload`. Returns the relative local path.
     */
    fun saveVintagePhoto(vintageId: Long, side: PhotoSide, uri: Uri): String {
        val vintage = loadVintage(helper.readableDatabase, vintageId)
            ?: throw NotFoundException("Vintage $vintageId not found")
        val path = photoStore.vintagePhotoPath(vintage.uuid, side)
        photoStore.importFromUri(uri, path)
        recordVintagePhoto(vintage.id, side, path)
        return path
    }

    /** Same as [saveVintagePhoto] from raw image bytes (e.g. camera capture). */
    fun saveVintagePhotoBytes(vintageId: Long, side: PhotoSide, bytes: ByteArray): String {
        val vintage = loadVintage(helper.readableDatabase, vintageId)
            ?: throw NotFoundException("Vintage $vintageId not found")
        val path = photoStore.vintagePhotoPath(vintage.uuid, side)
        photoStore.importFromBytes(bytes, path)
        recordVintagePhoto(vintage.id, side, path)
        return path
    }

    private fun recordVintagePhoto(vintageId: Long, side: PhotoSide, path: String) {
        helper.transaction { sql ->
            val vintage = loadVintage(sql, vintageId)
                ?: throw NotFoundException("Vintage $vintageId not found")
            val values = ContentValues().apply {
                when (side) {
                    PhotoSide.FRONT -> putNull("photo_front_file_id")
                    PhotoSide.BACK -> putNull("photo_back_file_id")
                }
            }
            sql.update(VinariumDb.TABLE_VINTAGE, values, "id = ?", arrayOf(vintageId.toString()))
            enqueueOutbox(
                sql,
                OutboxOps.VINTAGE_PHOTO_UPLOAD,
                vintage.uuid,
                OutboxPayloads.vintagePhotoUpload(vintage.uuid, side, path),
            )
        }
    }

    /** Deletes a local label photo and enqueues `vintage_photo_delete`. */
    fun deleteVintagePhoto(vintageId: Long, side: PhotoSide) {
        var path = ""
        helper.transaction { sql ->
            val vintage = loadVintage(sql, vintageId)
                ?: throw NotFoundException("Vintage $vintageId not found")
            path = photoStore.vintagePhotoPath(vintage.uuid, side)
            val values = ContentValues().apply {
                when (side) {
                    PhotoSide.FRONT -> putNull("photo_front_file_id")
                    PhotoSide.BACK -> putNull("photo_back_file_id")
                }
            }
            sql.update(VinariumDb.TABLE_VINTAGE, values, "id = ?", arrayOf(vintageId.toString()))
            enqueueOutbox(
                sql,
                OutboxOps.VINTAGE_PHOTO_DELETE,
                vintage.uuid,
                OutboxPayloads.vintagePhotoDelete(vintage.uuid, side),
            )
        }
        if (path.isNotEmpty()) photoStore.delete(path)
    }

    /** Relative path of a stored label photo, or null when absent. */
    fun vintagePhotoPath(vintageId: Long, side: PhotoSide): String? {
        val vintage = loadVintage(helper.readableDatabase, vintageId) ?: return null
        val path = photoStore.vintagePhotoPath(vintage.uuid, side)
        return path.takeIf { photoStore.exists(it) }
    }

    /** Absolute [File] of a stored label photo, or null when absent. */
    fun vintagePhotoFile(vintageId: Long, side: PhotoSide): File? =
        vintagePhotoPath(vintageId, side)?.let { photoStore.resolve(it) }

    /**
     * Imports a tasting photo, stores it under `photos/tastings/<tastingUuid>/`
     * and enqueues `tasting_photo_upload`. Returns the relative local path.
     */
    fun addTastingPhoto(tastingId: Long, uri: Uri): String {
        val tasting = loadTasting(helper.readableDatabase, tastingId)
            ?: throw NotFoundException("Tasting $tastingId not found")
        val path = photoStore.newTastingPhotoPath(tasting.uuid)
        photoStore.importFromUri(uri, path)
        enqueueTastingPhotoUpload(tasting, path)
        return path
    }

    fun addTastingPhotoBytes(tastingId: Long, bytes: ByteArray): String {
        val tasting = loadTasting(helper.readableDatabase, tastingId)
            ?: throw NotFoundException("Tasting $tastingId not found")
        val path = photoStore.newTastingPhotoPath(tasting.uuid)
        photoStore.importFromBytes(bytes, path)
        enqueueTastingPhotoUpload(tasting, path)
        return path
    }

    private fun enqueueTastingPhotoUpload(tasting: Tasting, path: String) {
        helper.transaction { sql ->
            enqueueOutbox(
                sql,
                OutboxOps.TASTING_PHOTO_UPLOAD,
                tasting.uuid,
                OutboxPayloads.tastingPhotoUpload(tasting.uuid, path),
            )
        }
    }

    /** Relative local paths of all stored tasting photos for [tastingId]. */
    fun tastingPhotoPaths(tastingId: Long): List<String> {
        val tasting = loadTasting(helper.readableDatabase, tastingId) ?: return emptyList()
        return photoStore.list("tastings/${safeSegment(tasting.uuid)}")
    }

    /** Deletes a local tasting photo file without an outbox operation. */
    fun deleteLocalTastingPhoto(tastingId: Long, relativePath: String): Boolean {
        val tasting = loadTasting(helper.readableDatabase, tastingId) ?: return false
        val expectedPrefix = "tastings/${safeSegment(tasting.uuid)}/"
        if (!relativePath.startsWith(expectedPrefix)) return false
        return photoStore.delete(relativePath)
    }

    /**
     * Removes a server-side tasting photo reference from `photoFileIds` and
     * enqueues `tasting_photo_delete`.
     */
    fun deleteTastingPhoto(tastingId: Long, fileId: Long): Tasting = helper.transaction { sql ->
        val tasting = loadTasting(sql, tastingId) ?: throw NotFoundException("Tasting $tastingId not found")
        val newIds = tasting.photoFileIds.filter { it != fileId }
        val values = ContentValues().apply { putNullable("photo_file_ids", serialPhotoFileIds(newIds)) }
        sql.update(VinariumDb.TABLE_TASTING, values, "id = ?", arrayOf(tastingId.toString()))
        enqueueOutbox(
            sql,
            OutboxOps.TASTING_PHOTO_DELETE,
            tasting.uuid,
            OutboxPayloads.tastingPhotoDelete(tasting.uuid, fileId),
        )
        tasting.copy(photoFileIds = newIds)
    }

    // =======================================================================
    // First-link helpers and sync cursor
    // =======================================================================

    /** True when at least one catalog, bottle or tasting row exists locally. */
    fun hasLocalData(): Boolean {
        val sql = helper.readableDatabase
        for (table in listOf(
            VinariumDb.TABLE_PRODUCER,
            VinariumDb.TABLE_WINE,
            VinariumDb.TABLE_VINTAGE,
            VinariumDb.TABLE_PURCHASE,
            VinariumDb.TABLE_BOTTLE,
            VinariumDb.TABLE_TASTING,
        )) {
            val exists = sql.queryFirst("SELECT EXISTS(SELECT 1 FROM $table LIMIT 1)") { it.getInt(0) } ?: 0
            if (exists != 0) return true
        }
        return false
    }

    /**
     * Creates the default standalone cellar (1 shelf, 4 compartments, 3 levels,
     * 6 front / 7 back columns, currency EUR, no location) when none exists,
     * and returns the active cellar. Idempotent.
     */
    fun seedDefaultCellar(): Cellar = helper.transaction { sql ->
        val existing = resolveActiveCellar(sql)
        if (existing != null) return@transaction existing
        requireStandalone()
        createCellarWithDefaultShelf(sql, defaultLabels.cellarName, Currencies.DEFAULT, null)
    }

    /**
     * Clears all entity tables, outbox, settings and local photos, resets the
     * sync cursor and last-sync timestamp. Link credentials and [AppPrefs.linked]
     * are kept. Used before a full server resync of the initial link.
     */
    fun resetLocalData() {
        helper.transaction { sql ->
            for (table in VinariumDb.CLEAR_ORDER) {
                sql.delete(table, null, null)
            }
            sql.delete(VinariumDb.TABLE_OUTBOX, null, null)
            sql.delete(VinariumDb.TABLE_SETTINGS, null, null)
        }
        prefs.syncCursor = 0L
        prefs.lastSyncAt = null
        prefs.activeCellarUuid = null
        photoStore.clearAll()
    }

    /** Sync cursor stored in SQLite `settings` and mirrored in [AppPrefs]. */
    fun getSyncCursor(): Long = syncDao.getCursor()

    fun setSyncCursor(cursor: Long) {
        if (cursor < 0) throw ValidationException("cursor must be non-negative")
        syncDao.setCursor(cursor)
        prefs.syncCursor = cursor
    }

    // =======================================================================
    // Private loaders
    // =======================================================================

    private fun requireStandalone() {
        if (prefs.linked) {
            throw ValidationException("Cellar structure is read-only while linked to Nextcloud")
        }
    }

    private fun newUuid(): String = UUID.randomUUID().toString()

    private fun insertWithMeta(
        sql: SQLiteDatabase,
        table: String,
        uuid: String,
        values: ContentValues,
    ): Long {
        values.put("uuid", uuid)
        values.putNull("server_id")
        values.put("version", 0L)
        return sql.insertOrThrow(table, null, values)
    }

    private fun enqueueOutbox(
        sql: SQLiteDatabase,
        op: String,
        entityUuid: String,
        payload: JSONObject,
    ) {
        if (!prefs.linked) return
        val values = ContentValues().apply {
            put("op", op)
            put("entity_uuid", entityUuid)
            put("payload_json", payload.toString())
            put("created_at", Dates.formatTimestamp())
        }
        sql.insertOrThrow(VinariumDb.TABLE_OUTBOX, null, values)
    }

    private fun loadCellars(sql: SQLiteDatabase): List<Cellar> = sql.queryList(
        "SELECT * FROM ${VinariumDb.TABLE_CELLAR} ORDER BY id",
    ) { it.toCellar() }

    private fun loadCellarById(sql: SQLiteDatabase, id: Long): Cellar? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_CELLAR} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toCellar() }

    private fun loadCellarByUuid(sql: SQLiteDatabase, uuid: String): Cellar? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_CELLAR} WHERE uuid = ?",
        arrayOf(uuid),
    ) { it.toCellar() }

    private fun resolveActiveCellar(sql: SQLiteDatabase): Cellar? =
        CellarRules.activeCellar(loadCellars(sql), prefs.activeCellarUuid) { it.uuid }

    private fun createCellarWithDefaultShelf(
        sql: SQLiteDatabase,
        name: String,
        currency: String,
        location: String?,
    ): Cellar {
        val uuid = newUuid()
        val values = ContentValues().apply {
            put("name", name)
            put("currency", currency)
            putNullable("location", location)
            put("created_at", Dates.formatTimestamp())
        }
        val cellarId = insertWithMeta(sql, VinariumDb.TABLE_CELLAR, uuid, values)
        insertShelfInternal(
            sql,
            cellarId,
            defaultLabels.shelfName(ShelfKind.SHELF, 1),
            0,
            Defaults.DEFAULT_COMPARTMENTS,
            Defaults.DEFAULT_LEVELS_CONFIG,
            ShelfKind.SHELF,
        )
        return loadCellarById(sql, cellarId) ?: error("Cellar $cellarId was not inserted")
    }

    private fun ensureActiveCellar(sql: SQLiteDatabase): Cellar {
        resolveActiveCellar(sql)?.let { return it }
        val uuid = newUuid()
        val values = ContentValues().apply {
            put("name", defaultLabels.cellarName)
            put("currency", Currencies.DEFAULT)
            putNull("location")
            put("created_at", Dates.formatTimestamp())
        }
        val id = insertWithMeta(sql, VinariumDb.TABLE_CELLAR, uuid, values)
        return loadCellarById(sql, id) ?: error("Cellar $id was not inserted")
    }

    private fun loadShelf(sql: SQLiteDatabase, id: Long): Shelf? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_SHELF} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toShelf() }

    private fun loadCompartment(sql: SQLiteDatabase, id: Long): Compartment? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toCompartment() }

    private fun loadSlot(sql: SQLiteDatabase, id: Long): Slot? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_SLOT} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toSlot() }

    private fun loadProducer(sql: SQLiteDatabase, id: Long): Producer? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_PRODUCER} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toProducer() }

    private fun loadWine(sql: SQLiteDatabase, id: Long): Wine? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_WINE} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toWine() }

    private fun loadVintage(sql: SQLiteDatabase, id: Long): Vintage? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_VINTAGE} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toVintage() }

    private fun loadPurchase(sql: SQLiteDatabase, id: Long): Purchase? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_PURCHASE} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toPurchase() }

    private fun loadBottle(sql: SQLiteDatabase, id: Long): Bottle? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_BOTTLE} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toBottle() }

    private fun loadTasting(sql: SQLiteDatabase, id: Long): Tasting? = sql.queryFirst(
        "SELECT * FROM ${VinariumDb.TABLE_TASTING} WHERE id = ?",
        arrayOf(id.toString()),
    ) { it.toTasting() }

    private fun loadProducers(sql: SQLiteDatabase): List<Producer> =
        sql.queryList("SELECT * FROM ${VinariumDb.TABLE_PRODUCER} ORDER BY name COLLATE NOCASE, id") { it.toProducer() }

    private fun loadWines(sql: SQLiteDatabase): List<Wine> =
        sql.queryList("SELECT * FROM ${VinariumDb.TABLE_WINE} ORDER BY name COLLATE NOCASE, id") { it.toWine() }

    private fun loadVintages(sql: SQLiteDatabase): List<Vintage> =
        sql.queryList("SELECT * FROM ${VinariumDb.TABLE_VINTAGE} ORDER BY year DESC, id") { it.toVintage() }

    private fun loadPurchases(sql: SQLiteDatabase): List<Purchase> =
        sql.queryList("SELECT * FROM ${VinariumDb.TABLE_PURCHASE} ORDER BY purchased_at DESC, id") { it.toPurchase() }

    private fun loadAllTastings(sql: SQLiteDatabase): List<Tasting> =
        sql.queryList("SELECT * FROM ${VinariumDb.TABLE_TASTING} ORDER BY tasted_at DESC, id DESC") { it.toTasting() }

    private fun loadSlotsForCompartment(sql: SQLiteDatabase, compartmentId: Long): List<Slot> = sql.queryList(
        "SELECT * FROM ${VinariumDb.TABLE_SLOT} WHERE compartment_id = ? " +
            "ORDER BY level, CASE row WHEN 'front' THEN 0 ELSE 1 END, column, id",
        arrayOf(compartmentId.toString()),
    ) { it.toSlot() }

    private fun buildWineWithProducer(sql: SQLiteDatabase): List<WineWithProducer> {
        val producers = loadProducers(sql).associateBy { it.id }
        return loadWines(sql).mapNotNull { wine ->
            val producer = producers[wine.producerId] ?: return@mapNotNull null
            WineWithProducer(wine, producer.name)
        }
    }

    private fun loadAllBottleDetails(sql: SQLiteDatabase): List<BottleDetail> {
        val bottles = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_BOTTLE} ORDER BY id") { it.toBottle() }
        if (bottles.isEmpty()) return emptyList()
        val purchases = loadPurchases(sql).associateBy { it.id }
        val vintages = loadVintages(sql).associateBy { it.id }
        val wines = loadWines(sql).associateBy { it.id }
        val producers = loadProducers(sql).associateBy { it.id }
        val slots = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_SLOT} ORDER BY id") { it.toSlot() }
            .associateBy { it.id }
        val compartments = sql.queryList(
            "SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} ORDER BY id",
        ) { it.toCompartment() }.associateBy { it.id }
        val shelves = sql.queryList("SELECT * FROM ${VinariumDb.TABLE_SHELF} ORDER BY id") { it.toShelf() }
            .associateBy { it.id }
        val avgRatings = loadAvgRatingByVintage(sql)
        return bottles.mapNotNull { bottle ->
            val purchase = purchases[bottle.purchaseId] ?: return@mapNotNull null
            val vintage = vintages[purchase.vintageId] ?: return@mapNotNull null
            val wine = wines[vintage.wineId] ?: return@mapNotNull null
            val producer = producers[wine.producerId] ?: return@mapNotNull null
            val slot = bottle.slotId?.let { slots[it] }
            val location = slot?.let { s ->
                val compartment = compartments[s.compartmentId] ?: return@let null
                val shelf = shelves[compartment.shelfId] ?: return@let null
                BottleLocation(
                    shelfId = shelf.id,
                    shelfName = shelf.name,
                    compartmentId = compartment.id,
                    compartmentLabel = compartment.label,
                    levelNumber = s.level,
                    row = s.row,
                    column = s.column,
                )
            }
            BottleDetail(
                bottle = bottle,
                purchase = purchase,
                vintage = vintage,
                wine = wine,
                producer = producer,
                slot = slot,
                location = location,
                avgRating = avgRatings[vintage.id],
            )
        }
    }

    private fun loadBottleDetailById(sql: SQLiteDatabase, bottleId: Long): BottleDetail? =
        loadAllBottleDetails(sql).firstOrNull { it.bottle.id == bottleId }

    private fun loadAvgRatingByVintage(sql: SQLiteDatabase): Map<Long, Double> = sql.queryList(
        "SELECT pu.vintage_id AS vintage_id, AVG(t.rating) AS avg_rating " +
            "FROM ${VinariumDb.TABLE_TASTING} t " +
            "JOIN ${VinariumDb.TABLE_BOTTLE} b ON t.bottle_id = b.id " +
            "JOIN ${VinariumDb.TABLE_PURCHASE} pu ON b.purchase_id = pu.id " +
            "WHERE t.rating IS NOT NULL GROUP BY pu.vintage_id",
    ) { it.getLong(0) to it.getDouble(1) }.toMap()

    private fun loadMaxRatingByBottle(sql: SQLiteDatabase): Map<Long, Double> = sql.queryList(
        "SELECT bottle_id, MAX(rating) FROM ${VinariumDb.TABLE_TASTING} " +
            "WHERE rating IS NOT NULL GROUP BY bottle_id",
    ) { it.getLong(0) to it.getDouble(1) }.toMap()

    // =======================================================================
    // Structure helpers
    // =======================================================================

    private fun insertShelfInternal(
        sql: SQLiteDatabase,
        cellarId: Long,
        name: String,
        sortOrder: Int,
        compartmentCount: Int,
        levelsConfig: List<LevelConfig>,
        kind: ShelfKind,
    ): Shelf {
        val shelfUuid = newUuid()
        val shelfValues = ContentValues().apply {
            put("cellar_id", cellarId)
            put("name", name)
            put("kind", kind.wire)
            put("sort_order", sortOrder)
        }
        val shelfId = insertWithMeta(sql, VinariumDb.TABLE_SHELF, shelfUuid, shelfValues)
        for (index in 0 until compartmentCount) {
            val compartmentUuid = newUuid()
            val compartmentValues = ContentValues().apply {
                put("shelf_id", shelfId)
                put("label", defaultLabels.compartmentLabel(index + 1))
                put("sort_order", index)
            }
            val compartmentId = insertWithMeta(
                sql,
                VinariumDb.TABLE_COMPARTMENT,
                compartmentUuid,
                compartmentValues,
            )
            insertLevelsAndSlots(sql, compartmentId, levelsConfig)
        }
        return loadShelf(sql, shelfId)!!
    }

    private fun insertLevelsAndSlots(
        sql: SQLiteDatabase,
        compartmentId: Long,
        levelsConfig: List<LevelConfig>,
    ) {
        levelsConfig.forEachIndexed { levelNumber, config ->
            val levelUuid = newUuid()
            val levelValues = ContentValues().apply {
                put("compartment_id", compartmentId)
                put("level_number", levelNumber)
                put("columns_front", config.columnsFront)
                putNullable("columns_back", config.columnsBack)
                put("sort_order", levelNumber)
            }
            insertWithMeta(sql, VinariumDb.TABLE_LEVEL, levelUuid, levelValues)
            for (column in 0 until config.columnsFront) {
                insertSlotInternal(sql, compartmentId, levelNumber, SlotRow.FRONT, column)
            }
            val back = config.columnsBack
            if (back != null) {
                for (column in 0 until back) {
                    insertSlotInternal(sql, compartmentId, levelNumber, SlotRow.BACK, column)
                }
            }
        }
    }

    private fun insertSlotInternal(
        sql: SQLiteDatabase,
        compartmentId: Long,
        level: Int,
        row: SlotRow,
        column: Int,
    ) {
        val uuid = newUuid()
        val values = ContentValues().apply {
            put("compartment_id", compartmentId)
            put("level", level)
            put("row", row.wire)
            put("column", column)
        }
        insertWithMeta(sql, VinariumDb.TABLE_SLOT, uuid, values)
    }

    private fun parkBottlesInShelf(sql: SQLiteDatabase, shelfId: Long): Int {
        val values = ContentValues().apply { putNull("slot_id") }
        return sql.update(
            VinariumDb.TABLE_BOTTLE,
            values,
            "slot_id IN (SELECT s.id FROM ${VinariumDb.TABLE_SLOT} s " +
                "JOIN ${VinariumDb.TABLE_COMPARTMENT} c ON s.compartment_id = c.id WHERE c.shelf_id = ?)",
            arrayOf(shelfId.toString()),
        )
    }

    private fun parkBottlesInCompartment(sql: SQLiteDatabase, compartmentId: Long): Int {
        val values = ContentValues().apply { putNull("slot_id") }
        return sql.update(
            VinariumDb.TABLE_BOTTLE,
            values,
            "slot_id IN (SELECT id FROM ${VinariumDb.TABLE_SLOT} WHERE compartment_id = ?)",
            arrayOf(compartmentId.toString()),
        )
    }

    private fun parkBottlesInCellar(sql: SQLiteDatabase, cellarId: Long): Int {
        val values = ContentValues().apply { putNull("slot_id") }
        return sql.update(
            VinariumDb.TABLE_BOTTLE,
            values,
            "slot_id IN (SELECT s.id FROM ${VinariumDb.TABLE_SLOT} s " +
                "JOIN ${VinariumDb.TABLE_COMPARTMENT} c ON s.compartment_id = c.id " +
                "JOIN ${VinariumDb.TABLE_SHELF} sh ON c.shelf_id = sh.id WHERE sh.cellar_id = ?)",
            arrayOf(cellarId.toString()),
        )
    }

    private fun renumberShelves(sql: SQLiteDatabase, cellarId: Long) {
        val shelves = sql.queryList(
            "SELECT id FROM ${VinariumDb.TABLE_SHELF} WHERE cellar_id = ? ORDER BY sort_order, id",
            arrayOf(cellarId.toString()),
        ) { it.getLong(0) }
        shelves.forEachIndexed { index, id ->
            val values = ContentValues().apply { put("sort_order", index) }
            sql.update(VinariumDb.TABLE_SHELF, values, "id = ?", arrayOf(id.toString()))
        }
    }

    private fun nextDefaultCompartmentLabel(existingLabels: List<String>): String {
        val numbers = existingLabels.mapNotNull { Defaults.defaultCompartmentNumber(it) }
        val next = if (numbers.isEmpty()) existingLabels.size + 1 else (numbers.max() + 1)
        return defaultLabels.compartmentLabel(next)
    }

    private fun renumberDefaultCompartmentLabels(sql: SQLiteDatabase, shelfId: Long) {
        val compartments = sql.queryList(
            "SELECT * FROM ${VinariumDb.TABLE_COMPARTMENT} WHERE shelf_id = ? ORDER BY sort_order, id",
            arrayOf(shelfId.toString()),
        ) { it.toCompartment() }
        compartments.forEachIndexed { index, compartment ->
            if (Defaults.isDefaultCompartmentLabel(compartment.label)) {
                val desired = defaultLabels.compartmentLabel(index + 1)
                if (desired != compartment.label) {
                    val values = ContentValues().apply { put("label", desired) }
                    sql.update(
                        VinariumDb.TABLE_COMPARTMENT,
                        values,
                        "id = ?",
                        arrayOf(compartment.id.toString()),
                    )
                }
            }
        }
    }

    private fun requireFreeSlot(
        sql: SQLiteDatabase,
        slotId: Long,
        ignoreBottleId: Long? = null,
    ): Slot {
        val slot = loadSlot(sql, slotId) ?: throw NotFoundException("Slot $slotId not found")
        val occupyingBottleId = sql.queryFirst(
            "SELECT id FROM ${VinariumDb.TABLE_BOTTLE} WHERE slot_id = ? LIMIT 1",
            arrayOf(slotId.toString()),
        ) { it.getLong(0) }
        if (occupyingBottleId != null && occupyingBottleId != ignoreBottleId) {
            throw SlotOccupiedException("Slot $slotId is already occupied")
        }
        return slot
    }

    private fun resolveEventDate(date: String?): String {
        val trimmed = date?.trim()
        if (trimmed.isNullOrEmpty()) return Dates.today()
        Validation.checkDate(trimmed, "date")
        return trimmed
    }

    private fun putVintageFields(values: ContentValues, clean: ch.cluf.vinarium.core.CleanVintage) {
        values.put("year", clean.year)
        values.putNullable("sweetness", clean.sweetness?.wire)
        values.putNullable("alcohol_percent", clean.alcoholPercent)
        values.putNullable("grape_varieties", clean.grapeVarieties)
        values.putNullable("drink_from_year", clean.drinkFromYear)
        values.putNullable("drink_until_year", clean.drinkUntilYear)
        values.putNullable("external_rating", clean.externalRating)
        values.putNullable("external_rating_source", clean.externalRatingSource)
        values.putNullable("description", clean.description)
        values.putNullable("reference_url", clean.referenceUrl)
    }

    private fun cleanupPhotos(vintageUuids: List<String>, tastingUuids: List<String>) {
        for (uuid in vintageUuids) {
            photoStore.delete(photoStore.vintagePhotoPath(uuid, PhotoSide.FRONT))
            photoStore.delete(photoStore.vintagePhotoPath(uuid, PhotoSide.BACK))
        }
        for (uuid in tastingUuids) {
            photoStore.deleteDir("tastings/${safeSegment(uuid)}")
        }
    }

    private fun safeSegment(value: String): String =
        value.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "x" }

    private val slotOccupantComparator: Comparator<SlotWithOccupant> =
        compareBy<SlotWithOccupant> { it.slot.compartmentId }
            .thenBy { it.slot.level }
            .thenBy { if (it.slot.row == SlotRow.FRONT) 0 else 1 }
            .thenBy { it.slot.column }
}
