package ch.cluf.vinarium.data.backup

/**
 * Referential and structural validation of a decoded backup. Pure JVM logic,
 * run before any database or photo mutation.
 */
object BackupValidator {

    const val MAX_CELLARS = 100
    const val MAX_SHELVES = 5_000
    const val MAX_COMPARTMENTS = 50_000
    const val MAX_LEVELS = 100_000
    const val MAX_SLOTS = 500_000
    const val MAX_PRODUCERS = 50_000
    const val MAX_WINES = 100_000
    const val MAX_VINTAGES = 200_000
    const val MAX_PURCHASES = 200_000
    const val MAX_BOTTLES = 500_000
    const val MAX_TASTINGS = 200_000
    const val MAX_PHOTOS = 5_000
    const val MAX_PHOTO_PATH_LENGTH = 240

    fun validate(
        snapshot: BackupSnapshot,
        manifest: BackupManifest,
        actualPhotoPaths: List<String>? = null,
    ) {
        if (manifest.schemaVersion != BackupJson.SCHEMA_VERSION) {
            throw BackupException(
                BackupErrorReason.UNSUPPORTED_SCHEMA,
                manifest.schemaVersion.toString(),
            )
        }
        checkLimits(snapshot)
        if (snapshot.cellars.isEmpty()) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "backup contains no cellar")
        }
        checkIdsAndUuids(snapshot)
        checkReferences(snapshot)
        checkSlots(snapshot)
        val expected = snapshot.counts()
        if (expected != manifest.counts) {
            throw BackupException(
                BackupErrorReason.COUNTS_MISMATCH,
                "manifest ${manifest.counts} != data $expected",
            )
        }
        checkPhotos(snapshot.photos, actualPhotoPaths)
    }

    private fun checkLimits(snapshot: BackupSnapshot) {
        checkLimit("cellars", snapshot.cellars.size, MAX_CELLARS)
        checkLimit("shelves", snapshot.shelves.size, MAX_SHELVES)
        checkLimit("compartments", snapshot.compartments.size, MAX_COMPARTMENTS)
        checkLimit("levels", snapshot.levels.size, MAX_LEVELS)
        checkLimit("slots", snapshot.slots.size, MAX_SLOTS)
        checkLimit("producers", snapshot.producers.size, MAX_PRODUCERS)
        checkLimit("wines", snapshot.wines.size, MAX_WINES)
        checkLimit("vintages", snapshot.vintages.size, MAX_VINTAGES)
        checkLimit("purchases", snapshot.purchases.size, MAX_PURCHASES)
        checkLimit("bottles", snapshot.bottles.size, MAX_BOTTLES)
        checkLimit("tastings", snapshot.tastings.size, MAX_TASTINGS)
        checkLimit("photos", snapshot.photos.size, MAX_PHOTOS)
    }

    private fun checkLimit(label: String, count: Int, max: Int) {
        if (count > max) {
            throw BackupException(BackupErrorReason.TOO_LARGE, "$label: $count > $max")
        }
    }

    private fun checkIdsAndUuids(snapshot: BackupSnapshot) {
        checkRows("cellar", snapshot.cellars, { it.id }, { it.uuid })
        checkRows("shelf", snapshot.shelves, { it.id }, { it.uuid })
        checkRows("compartment", snapshot.compartments, { it.id }, { it.uuid })
        checkRows("level", snapshot.levels, { it.id }, { it.uuid })
        checkRows("slot", snapshot.slots, { it.id }, { it.uuid })
        checkRows("producer", snapshot.producers, { it.id }, { it.uuid })
        checkRows("wine", snapshot.wines, { it.id }, { it.uuid })
        checkRows("vintage", snapshot.vintages, { it.id }, { it.uuid })
        checkRows("purchase", snapshot.purchases, { it.id }, { it.uuid })
        checkRows("bottle", snapshot.bottles, { it.id }, { it.uuid })
        checkRows("tasting", snapshot.tastings, { it.id }, { it.uuid })
    }

    private fun <T> checkRows(
        label: String,
        rows: List<T>,
        id: (T) -> Long,
        uuid: (T) -> String,
    ) {
        val ids = HashSet<Long>()
        val uuids = HashSet<String>()
        for (row in rows) {
            val rowId = id(row)
            if (rowId <= 0) {
                throw BackupException(BackupErrorReason.INVALID_DATA, "$label id must be positive")
            }
            if (!ids.add(rowId)) {
                throw BackupException(BackupErrorReason.INVALID_DATA, "duplicate $label id $rowId")
            }
            val rowUuid = uuid(row)
            if (rowUuid.isBlank()) {
                throw BackupException(BackupErrorReason.INVALID_DATA, "blank $label uuid")
            }
            if (!uuids.add(rowUuid)) {
                throw BackupException(BackupErrorReason.INVALID_DATA, "duplicate $label uuid $rowUuid")
            }
        }
    }

    private fun checkReferences(snapshot: BackupSnapshot) {
        val cellarIds = snapshot.cellars.mapTo(HashSet()) { it.id }
        val shelfIds = snapshot.shelves.mapTo(HashSet()) { it.id }
        val compartmentIds = snapshot.compartments.mapTo(HashSet()) { it.id }
        val slotIds = snapshot.slots.mapTo(HashSet()) { it.id }
        val producerIds = snapshot.producers.mapTo(HashSet()) { it.id }
        val wineIds = snapshot.wines.mapTo(HashSet()) { it.id }
        val vintageIds = snapshot.vintages.mapTo(HashSet()) { it.id }
        val purchaseIds = snapshot.purchases.mapTo(HashSet()) { it.id }
        val bottleIds = snapshot.bottles.mapTo(HashSet()) { it.id }

        for (shelf in snapshot.shelves) {
            if (shelf.cellarId !in cellarIds) broken("shelf ${shelf.uuid} -> cellar ${shelf.cellarId}")
        }
        for (compartment in snapshot.compartments) {
            if (compartment.shelfId !in shelfIds) {
                broken("compartment ${compartment.uuid} -> shelf ${compartment.shelfId}")
            }
        }
        for (level in snapshot.levels) {
            if (level.compartmentId !in compartmentIds) {
                broken("level ${level.uuid} -> compartment ${level.compartmentId}")
            }
        }
        for (slot in snapshot.slots) {
            if (slot.compartmentId !in compartmentIds) {
                broken("slot ${slot.uuid} -> compartment ${slot.compartmentId}")
            }
        }
        for (wine in snapshot.wines) {
            if (wine.producerId !in producerIds) {
                broken("wine ${wine.uuid} -> producer ${wine.producerId}")
            }
        }
        for (vintage in snapshot.vintages) {
            if (vintage.wineId !in wineIds) {
                broken("vintage ${vintage.uuid} -> wine ${vintage.wineId}")
            }
        }
        for (purchase in snapshot.purchases) {
            if (purchase.vintageId !in vintageIds) {
                broken("purchase ${purchase.uuid} -> vintage ${purchase.vintageId}")
            }
        }
        for (bottle in snapshot.bottles) {
            if (bottle.purchaseId !in purchaseIds) {
                broken("bottle ${bottle.uuid} -> purchase ${bottle.purchaseId}")
            }
            val slotId = bottle.slotId
            if (slotId != null && slotId !in slotIds) {
                broken("bottle ${bottle.uuid} -> slot $slotId")
            }
        }
        for (tasting in snapshot.tastings) {
            if (tasting.bottleId !in bottleIds) {
                broken("tasting ${tasting.uuid} -> bottle ${tasting.bottleId}")
            }
        }
    }

    private fun checkSlots(snapshot: BackupSnapshot) {
        val slotKeys = HashSet<SlotKey>()
        for (slot in snapshot.slots) {
            val key = SlotKey(slot.compartmentId, slot.level, slot.row.wire, slot.column)
            if (!slotKeys.add(key)) {
                throw BackupException(
                    BackupErrorReason.INVALID_DATA,
                    "duplicate slot position in compartment ${slot.compartmentId}",
                )
            }
        }
        val occupied = HashSet<Long>()
        for (bottle in snapshot.bottles) {
            val slotId = bottle.slotId ?: continue
            if (!occupied.add(slotId)) {
                throw BackupException(
                    BackupErrorReason.INVALID_DATA,
                    "several bottles occupy slot $slotId",
                )
            }
        }
    }

    private fun checkPhotos(declared: List<String>, actual: List<String>?) {
        val declaredSet = HashSet<String>()
        for (path in declared) {
            if (!isValidPhotoPath(path)) {
                throw BackupException(BackupErrorReason.INVALID_PHOTO, "invalid photo path '$path'")
            }
            if (!declaredSet.add(path)) {
                throw BackupException(BackupErrorReason.INVALID_PHOTO, "duplicate photo '$path'")
            }
        }
        if (actual != null) {
            val actualSet = HashSet<String>()
            for (path in actual) {
                if (!isValidPhotoPath(path)) {
                    throw BackupException(BackupErrorReason.INVALID_PHOTO, "invalid photo path '$path'")
                }
                if (!actualSet.add(path)) {
                    throw BackupException(BackupErrorReason.INVALID_PHOTO, "duplicate photo '$path'")
                }
            }
            if (actualSet != declaredSet) {
                val missing = declaredSet - actualSet
                val extra = actualSet - declaredSet
                throw BackupException(
                    BackupErrorReason.INVALID_PHOTO,
                    "photos mismatch (missing=$missing, extra=$extra)",
                )
            }
        }
    }

    /** A photo path is a safe relative JPEG path under `vintages/` or `tastings/`. */
    fun isValidPhotoPath(path: String): Boolean {
        if (path.isBlank() || path.length > MAX_PHOTO_PATH_LENGTH) return false
        if (path.startsWith("/") || path.contains('\\') || path.contains('\u0000')) return false
        if (!path.startsWith("vintages/") && !path.startsWith("tastings/")) return false
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return false
        return true
    }

    private fun broken(detail: String): Nothing =
        throw BackupException(BackupErrorReason.BROKEN_REFERENCE, detail)

    private data class SlotKey(
        val compartmentId: Long,
        val level: Int,
        val row: String,
        val column: Int,
    )
}
