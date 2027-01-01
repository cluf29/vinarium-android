package ch.cluf.vinarium.data.backup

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

/** Entity counters stored in the backup manifest and shown before a restore. */
data class BackupCounts(
    val cellars: Int,
    val shelves: Int,
    val compartments: Int,
    val levels: Int,
    val slots: Int,
    val producers: Int,
    val wines: Int,
    val vintages: Int,
    val purchases: Int,
    val bottles: Int,
    val tastings: Int,
    val photos: Int,
) {
    val totalEntities: Int
        get() = cellars + shelves + compartments + levels + slots + producers +
            wines + vintages + purchases + bottles + tastings
}

data class BackupManifest(
    val schemaVersion: Int,
    val exportedAt: String,
    val appVersion: String,
    val counts: BackupCounts,
)

/**
 * Complete local cellar snapshot. Sync metadata (`serverId`, `version`) is
 * never serialized; decoded snapshots always carry `serverId = null` and
 * `version = 0`. `photos` holds relative paths under the photo root.
 */
data class BackupSnapshot(
    val cellars: List<Cellar> = emptyList(),
    val shelves: List<Shelf> = emptyList(),
    val compartments: List<Compartment> = emptyList(),
    val levels: List<Level> = emptyList(),
    val slots: List<Slot> = emptyList(),
    val producers: List<Producer> = emptyList(),
    val wines: List<Wine> = emptyList(),
    val vintages: List<Vintage> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val bottles: List<Bottle> = emptyList(),
    val tastings: List<Tasting> = emptyList(),
    val photos: List<String> = emptyList(),
) {
    fun counts(): BackupCounts = BackupCounts(
        cellars = cellars.size,
        shelves = shelves.size,
        compartments = compartments.size,
        levels = levels.size,
        slots = slots.size,
        producers = producers.size,
        wines = wines.size,
        vintages = vintages.size,
        purchases = purchases.size,
        bottles = bottles.size,
        tastings = tastings.size,
        photos = photos.size,
    )
}

enum class BackupErrorReason {
    NOT_A_ZIP,
    MISSING_MANIFEST,
    MISSING_DATA,
    UNSUPPORTED_SCHEMA,
    CORRUPT_JSON,
    INVALID_DATA,
    BROKEN_REFERENCE,
    COUNTS_MISMATCH,
    TOO_LARGE,
    INVALID_PHOTO,
    LINKED_MODE,
}

/** Validation or archive failure; the UI maps [reason] to a localized message. */
class BackupException(
    val reason: BackupErrorReason,
    val detail: String? = null,
) : Exception(if (detail == null) reason.name else "${reason.name}: $detail")
