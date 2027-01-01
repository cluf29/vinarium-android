package ch.cluf.vinarium.data.model

/**
 * Local entity models, mirroring the Nextcloud Vinarium server model in
 * camelCase. Every table row carries metadata columns:
 *  - [id]: local SQLite primary key (never sent to the server)
 *  - [uuid]: client-generated UUID v4, stable across devices and sync
 *  - [serverId]: server row id once known
 *  - [version]: last sync sequence number applied from the server (0 = local only)
 */

enum class WineColor(val wire: String) {
    RED("red"),
    WHITE("white"),
    ROSE("rose"),
    SPARKLING("sparkling"),
    DESSERT("dessert"),
    FORTIFIED("fortified");

    companion object {
        val ALL: List<WineColor> = entries.toList()
        fun fromWire(value: String?): WineColor? = entries.firstOrNull { it.wire == value }
    }
}

enum class Sweetness(val wire: String) {
    DRY("dry"),
    OFF_DRY("off_dry"),
    MEDIUM_SWEET("medium_sweet"),
    SWEET("sweet");

    companion object {
        val ALL: List<Sweetness> = entries.toList()
        fun fromWire(value: String?): Sweetness? = entries.firstOrNull { it.wire == value }
    }
}

enum class BottleStatus(val wire: String) {
    IN_STORAGE("in_storage"),
    CONSUMED("consumed"),
    GIFTED("gifted"),
    LOST("lost");

    companion object {
        val ALL: List<BottleStatus> = entries.toList()
        fun fromWire(value: String?): BottleStatus? = entries.firstOrNull { it.wire == value }
    }
}

enum class SlotRow(val wire: String) {
    FRONT("front"),
    BACK("back");

    companion object {
        fun fromWire(value: String?): SlotRow? = entries.firstOrNull { it.wire == value }
    }
}

enum class PhotoSide(val wire: String) {
    FRONT("front"),
    BACK("back");

    companion object {
        fun fromWire(value: String?): PhotoSide? = entries.firstOrNull { it.wire == value }
    }
}

// ---------------------------------------------------------------------------
// Cellar structure
// ---------------------------------------------------------------------------

/** Storage unit type (`shelf.kind` on the Nextcloud Vinarium 0.11.0 model). */
enum class ShelfKind(val wire: String) {
    FRIDGE("fridge"),
    SHELF("shelf"),
    OTHER("other");

    companion object {
        val ALL: List<ShelfKind> = entries.toList()
        val DEFAULT: ShelfKind = SHELF

        fun fromWire(value: String?): ShelfKind? = entries.firstOrNull { it.wire == value }

        /** Server payloads before 0.11.0 omit `kind`; unknown values fall back to [SHELF]. */
        fun fromWireOrShelf(value: String?): ShelfKind = fromWire(value) ?: SHELF
    }
}

data class Cellar(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val name: String,
    val currency: String,
    val location: String?,
    val createdAt: String,
)

data class Shelf(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val cellarId: Long,
    val name: String,
    val kind: ShelfKind,
    val sortOrder: Int,
)

data class Compartment(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val shelfId: Long,
    val label: String,
    val sortOrder: Int,
)

data class Level(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val compartmentId: Long,
    val levelNumber: Int,
    val columnsFront: Int,
    val columnsBack: Int?,
    val sortOrder: Int,
)

data class Slot(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val compartmentId: Long,
    val level: Int,
    val row: SlotRow,
    val column: Int,
)

// ---------------------------------------------------------------------------
// Catalog
// ---------------------------------------------------------------------------

data class Producer(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val name: String,
    val country: String?,
    val region: String?,
    val website: String?,
    val notes: String?,
)

data class Wine(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val producerId: Long,
    val name: String,
    val color: WineColor,
    val appellation: String?,
    val notes: String?,
    val barcode: String?,
)

data class Vintage(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val wineId: Long,
    val year: Int,
    val sweetness: Sweetness?,
    val photoFrontFileId: Long?,
    val photoBackFileId: Long?,
    val drinkFromYear: Int?,
    val drinkUntilYear: Int?,
    val alcoholPercent: Double?,
    val grapeVarieties: String?,
    val externalRating: Double?,
    val externalRatingSource: String?,
    val description: String?,
    val referenceUrl: String?,
)

data class Purchase(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val vintageId: Long,
    val purchasedAt: String,
    val vendor: String?,
    val unitPrice: Double?,
    val currency: String?,
    val quantity: Int,
    val bottleSizeMl: Int,
    val notes: String?,
)

data class Bottle(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val purchaseId: Long,
    val slotId: Long?,
    val status: BottleStatus,
    val eventDate: String?,
    val eventRecipient: String?,
    val eventNote: String?,
    val notes: String?,
)

data class Tasting(
    val id: Long,
    val uuid: String,
    val serverId: Long?,
    val version: Long,
    val bottleId: Long,
    val tastedAt: String,
    val rating: Double?,
    val notes: String?,
    val occasion: String?,
    val companions: String?,
    val wouldRebuy: Boolean?,
    val photoFileIds: List<Long>,
)

// ---------------------------------------------------------------------------
// Inputs for repository writes
// ---------------------------------------------------------------------------

data class ProducerInput(
    val name: String,
    val country: String? = null,
    val region: String? = null,
    val website: String? = null,
    val notes: String? = null,
)

data class WineInput(
    val name: String,
    val color: WineColor,
    val appellation: String? = null,
    val notes: String? = null,
    val barcode: String? = null,
)

data class VintageInput(
    val year: Int,
    val sweetness: Sweetness? = null,
    val alcoholPercent: Double? = null,
    val grapeVarieties: String? = null,
    val drinkFromYear: Int? = null,
    val drinkUntilYear: Int? = null,
    val externalRating: Double? = null,
    val externalRatingSource: String? = null,
    val description: String? = null,
    val referenceUrl: String? = null,
)

data class PurchaseInput(
    val purchasedAt: String? = null,
    val vendor: String? = null,
    val unitPrice: Double? = null,
    val currency: String? = "EUR",
    val quantity: Int = 1,
    val bottleSizeMl: Int = 750,
    val notes: String? = null,
)

data class TastingInput(
    val tastedAt: String? = null,
    val rating: Double? = null,
    val notes: String? = null,
    val occasion: String? = null,
    val companions: String? = null,
    val wouldRebuy: Boolean? = null,
)

/** Per-level slot layout used when creating or reconfiguring a compartment. */
data class LevelConfig(
    val columnsFront: Int,
    val columnsBack: Int? = null,
)

// ---------------------------------------------------------------------------
// Denormalized views for the UI
// ---------------------------------------------------------------------------

/** Structured cellar position, formatted/labelled by the UI. */
data class BottleLocation(
    val shelfId: Long,
    val shelfName: String,
    val compartmentId: Long,
    val compartmentLabel: String,
    val levelNumber: Int,
    val row: SlotRow,
    val column: Int,
)

data class BottleDetail(
    val bottle: Bottle,
    val purchase: Purchase,
    val vintage: Vintage,
    val wine: Wine,
    val producer: Producer,
    val slot: Slot?,
    val location: BottleLocation?,
    /** Average tasting rating for this vintage across all tasted bottles. */
    val avgRating: Double? = null,
) {
    val bottleId: Long get() = bottle.id
    val status: BottleStatus get() = bottle.status
    val slotId: Long? get() = bottle.slotId
    val wineName: String get() = wine.name
    val producerName: String get() = producer.name
    val color: WineColor get() = wine.color
    val year: Int get() = vintage.year
    val isParked: Boolean get() = bottle.status == BottleStatus.IN_STORAGE && bottle.slotId == null
}

data class SlotWithOccupant(
    val slot: Slot,
    val occupant: BottleDetail?,
)

data class LevelTree(
    val level: Level,
    val slots: List<SlotWithOccupant>,
)

data class CompartmentTree(
    val compartment: Compartment,
    val levels: List<LevelTree>,
) {
    val slots: List<SlotWithOccupant> get() = levels.flatMap { it.slots }
    val slotCount: Int get() = levels.sumOf { it.slots.size }
    val occupiedCount: Int get() = levels.sumOf { level -> level.slots.count { it.occupant != null } }
}

data class ShelfTree(
    val shelf: Shelf,
    val compartments: List<CompartmentTree>,
) {
    val slotCount: Int get() = compartments.sumOf { it.slotCount }
    val occupiedCount: Int get() = compartments.sumOf { it.occupiedCount }
}

data class CellarTree(
    val cellar: Cellar,
    val shelves: List<ShelfTree>,
) {
    val slotCount: Int get() = shelves.sumOf { it.slotCount }
    val occupiedCount: Int get() = shelves.sumOf { it.occupiedCount }
}

data class TastingDetail(
    val tasting: Tasting,
    val bottle: Bottle,
    val vintage: Vintage,
    val wine: Wine,
    val producer: Producer,
) {
    val tastingId: Long get() = tasting.id
    val rating: Double? get() = tasting.rating
    val wineName: String get() = wine.name
    val producerName: String get() = producer.name
    val year: Int get() = vintage.year
}

data class WineWithProducer(
    val wine: Wine,
    val producerName: String,
)

data class SearchResults(
    val producers: List<Producer>,
    val wines: List<WineWithProducer>,
    val bottles: List<BottleDetail>,
)

data class PurchaseResult(
    val purchase: Purchase,
    val bottles: List<Bottle>,
)

data class ConsumeResult(
    val bottle: Bottle,
    val tasting: Tasting,
)

// ---------------------------------------------------------------------------
// Outbox / sync support models
// ---------------------------------------------------------------------------

data class OutboxEntry(
    val id: Long,
    val op: String,
    val entityUuid: String,
    val payloadJson: String,
    val createdAt: String,
)
