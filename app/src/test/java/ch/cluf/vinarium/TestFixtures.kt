package ch.cluf.vinarium

import ch.cluf.vinarium.data.model.Bottle
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleLocation
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.Slot
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.model.WineColor

fun testProducer(
    id: Long = 1L,
    name: String = "Domaine de la Vigne",
    country: String? = "Suisse",
    region: String? = "Valais",
    website: String? = "https://example.ch",
    notes: String? = null,
) = Producer(
    id = id,
    uuid = "producer-$id",
    serverId = null,
    version = 0,
    name = name,
    country = country,
    region = region,
    website = website,
    notes = notes,
)

fun testWine(
    id: Long = 1L,
    producerId: Long = 1L,
    name: String = "Fendant",
    color: WineColor = WineColor.WHITE,
    appellation: String? = "AOC Valais",
    notes: String? = null,
    barcode: String? = null,
) = Wine(
    id = id,
    uuid = "wine-$id",
    serverId = null,
    version = 0,
    producerId = producerId,
    name = name,
    color = color,
    appellation = appellation,
    notes = notes,
    barcode = barcode,
)

fun testVintage(
    id: Long = 1L,
    wineId: Long = 1L,
    year: Int = 2022,
    sweetness: Sweetness? = null,
    drinkFromYear: Int? = null,
    drinkUntilYear: Int? = null,
    grapeVarieties: String? = "Chasselas",
    photoFrontFileId: Long? = null,
    photoBackFileId: Long? = null,
) = Vintage(
    id = id,
    uuid = "vintage-$id",
    serverId = null,
    version = 0,
    wineId = wineId,
    year = year,
    sweetness = sweetness,
    photoFrontFileId = photoFrontFileId,
    photoBackFileId = photoBackFileId,
    drinkFromYear = drinkFromYear,
    drinkUntilYear = drinkUntilYear,
    alcoholPercent = 12.5,
    grapeVarieties = grapeVarieties,
    externalRating = null,
    externalRatingSource = null,
    description = null,
    referenceUrl = null,
)

fun testPurchase(
    id: Long = 1L,
    vintageId: Long = 1L,
    purchasedAt: String = "2026-06-01T10:00:00+00:00",
    quantity: Int = 1,
    bottleSizeMl: Int = 750,
    vendor: String? = "Cave test",
    unitPrice: Double? = 18.5,
    currency: String? = "CHF",
) = Purchase(
    id = id,
    uuid = "purchase-$id",
    serverId = null,
    version = 0,
    vintageId = vintageId,
    purchasedAt = purchasedAt,
    vendor = vendor,
    unitPrice = unitPrice,
    currency = currency,
    quantity = quantity,
    bottleSizeMl = bottleSizeMl,
    notes = null,
)

fun testBottle(
    id: Long = 1L,
    purchaseId: Long = 1L,
    slotId: Long? = null,
    status: BottleStatus = BottleStatus.IN_STORAGE,
    eventDate: String? = null,
    eventRecipient: String? = null,
    eventNote: String? = null,
) = Bottle(
    id = id,
    uuid = "bottle-$id",
    serverId = null,
    version = 0,
    purchaseId = purchaseId,
    slotId = slotId,
    status = status,
    eventDate = eventDate,
    eventRecipient = eventRecipient,
    eventNote = eventNote,
    notes = null,
)

fun testSlot(
    id: Long = 1L,
    compartmentId: Long = 1L,
    level: Int = 0,
    row: SlotRow = SlotRow.FRONT,
    column: Int = 0,
) = Slot(
    id = id,
    uuid = "slot-$id",
    serverId = null,
    version = 0,
    compartmentId = compartmentId,
    level = level,
    row = row,
    column = column,
)

fun testDetail(
    bottle: Bottle = testBottle(slotId = null),
    purchase: Purchase = testPurchase(),
    vintage: Vintage = testVintage(),
    wine: Wine = testWine(),
    producer: Producer = testProducer(),
    slot: Slot? = null,
    avgRating: Double? = null,
): BottleDetail {
    val location = if (slot != null) {
        BottleLocation(
            shelfId = 1L,
            shelfName = "Étagère 1",
            compartmentId = slot.compartmentId,
            compartmentLabel = "Casier 1",
            levelNumber = slot.level,
            row = slot.row,
            column = slot.column,
        )
    } else {
        null
    }
    return BottleDetail(bottle, purchase, vintage, wine, producer, slot, location, avgRating)
}

fun testTasting(
    id: Long = 1L,
    bottleId: Long = 1L,
    tastedAt: String = "2026-12-01T18:30:00+00:00",
    rating: Double? = 8.0,
    photoFileIds: List<Long> = emptyList(),
    notes: String? = null,
    occasion: String? = null,
    companions: String? = null,
    wouldRebuy: Boolean? = null,
) = Tasting(
    id = id,
    uuid = "tasting-$id",
    serverId = null,
    version = 0,
    bottleId = bottleId,
    tastedAt = tastedAt,
    rating = rating,
    notes = notes,
    occasion = occasion,
    companions = companions,
    wouldRebuy = wouldRebuy,
    photoFileIds = photoFileIds,
)

fun testTastingDetail(
    tasting: Tasting = testTasting(),
    bottle: Bottle = testBottle(id = tasting.bottleId),
    vintage: Vintage = testVintage(),
    wine: Wine = testWine(),
    producer: Producer = testProducer(),
) = TastingDetail(tasting, bottle, vintage, wine, producer)
