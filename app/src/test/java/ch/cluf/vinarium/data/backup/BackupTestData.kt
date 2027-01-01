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

fun fullBackupSnapshot(): BackupSnapshot = BackupSnapshot(
    cellars = listOf(
        Cellar(
            id = 1,
            uuid = "cellar-1",
            serverId = null,
            version = 0,
            name = "Ma cave",
            currency = "CHF",
            location = "Venthône",
            createdAt = "2027-01-01T08:00:00+00:00",
        ),
        Cellar(
            id = 2,
            uuid = "cellar-2",
            serverId = null,
            version = 0,
            name = "Vespella de Gaia",
            currency = "EUR",
            location = null,
            createdAt = "2027-01-02T08:00:00+00:00",
        ),
    ),
    shelves = listOf(
        Shelf(10, "shelf-10", null, 0, cellarId = 1, name = "Frigo 1", kind = ShelfKind.FRIDGE, sortOrder = 0),
        Shelf(11, "shelf-11", null, 0, cellarId = 1, name = "Étagère 1", kind = ShelfKind.SHELF, sortOrder = 1),
        Shelf(20, "shelf-20", null, 0, cellarId = 2, name = "Autre 1", kind = ShelfKind.OTHER, sortOrder = 0),
    ),
    compartments = listOf(
        Compartment(100, "comp-100", null, 0, shelfId = 10, label = "Casier 1", sortOrder = 0),
        Compartment(101, "comp-101", null, 0, shelfId = 11, label = "Casier 1", sortOrder = 0),
        Compartment(200, "comp-200", null, 0, shelfId = 20, label = "Casier 1", sortOrder = 0),
    ),
    levels = listOf(
        Level(1000, "level-1000", null, 0, 100, 0, columnsFront = 2, columnsBack = 2, sortOrder = 0),
        Level(1001, "level-1001", null, 0, 101, 0, columnsFront = 2, columnsBack = null, sortOrder = 0),
        Level(2000, "level-2000", null, 0, 200, 0, columnsFront = 1, columnsBack = null, sortOrder = 0),
    ),
    slots = listOf(
        Slot(10000, "slot-10000", null, 0, 100, 0, SlotRow.FRONT, 0),
        Slot(10001, "slot-10001", null, 0, 100, 0, SlotRow.FRONT, 1),
        Slot(10002, "slot-10002", null, 0, 100, 0, SlotRow.BACK, 0),
        Slot(10003, "slot-10003", null, 0, 100, 0, SlotRow.BACK, 1),
        Slot(11000, "slot-11000", null, 0, 101, 0, SlotRow.FRONT, 0),
        Slot(11001, "slot-11001", null, 0, 101, 0, SlotRow.FRONT, 1),
        Slot(20000, "slot-20000", null, 0, 200, 0, SlotRow.FRONT, 0),
    ),
    producers = listOf(
        Producer(500, "producer-1", null, 0, "Domaine de la Vigne", "Suisse", "Valais", "https://example.ch", "Notes"),
        Producer(501, "producer-2", null, 0, "Bodegas Sol", "España", null, null, null),
    ),
    wines = listOf(
        Wine(600, "wine-1", null, 0, 500, "Fendant", WineColor.WHITE, "AOC Valais", null, "761000000001"),
        Wine(601, "wine-2", null, 0, 501, "Tinto", WineColor.RED, null, "Robe sombre", null),
    ),
    vintages = listOf(
        Vintage(
            id = 700,
            uuid = "vintage-1",
            serverId = null,
            version = 0,
            wineId = 600,
            year = 2022,
            sweetness = Sweetness.DRY,
            photoFrontFileId = 42L,
            photoBackFileId = null,
            drinkFromYear = 2025,
            drinkUntilYear = 2030,
            alcoholPercent = 12.5,
            grapeVarieties = "Chasselas",
            externalRating = 17.5,
            externalRatingSource = "Gault",
            description = "Desc",
            referenceUrl = "https://example.ch/v",
        ),
        Vintage(
            id = 701,
            uuid = "vintage-2",
            serverId = null,
            version = 0,
            wineId = 601,
            year = 2019,
            sweetness = null,
            photoFrontFileId = null,
            photoBackFileId = null,
            drinkFromYear = null,
            drinkUntilYear = null,
            alcoholPercent = null,
            grapeVarieties = null,
            externalRating = null,
            externalRatingSource = null,
            description = null,
            referenceUrl = null,
        ),
    ),
    purchases = listOf(
        Purchase(
            id = 800,
            uuid = "purchase-1",
            serverId = null,
            version = 0,
            vintageId = 700,
            purchasedAt = "2026-06-01T10:00:00+00:00",
            vendor = "Cave test",
            unitPrice = 18.5,
            currency = "CHF",
            quantity = 2,
            bottleSizeMl = 750,
            notes = null,
        ),
        Purchase(
            id = 801,
            uuid = "purchase-2",
            serverId = null,
            version = 0,
            vintageId = 701,
            purchasedAt = "2026-07-01T10:00:00+00:00",
            vendor = null,
            unitPrice = null,
            currency = null,
            quantity = 1,
            bottleSizeMl = 1500,
            notes = "Cadeau",
        ),
    ),
    bottles = listOf(
        Bottle(900, "bottle-1", null, 0, 800, 10000, BottleStatus.IN_STORAGE, null, null, null, null),
        Bottle(901, "bottle-2", null, 0, 800, null, BottleStatus.CONSUMED, null, null, null, "Bue"),
        Bottle(
            902,
            "bottle-3",
            null,
            0,
            801,
            null,
            BottleStatus.GIFTED,
            "2026-08-01",
            "Marie",
            "Anniversaire",
            null,
        ),
    ),
    tastings = listOf(
        Tasting(
            id = 950,
            uuid = "tasting-1",
            serverId = null,
            version = 0,
            bottleId = 901,
            tastedAt = "2026-12-01T18:30:00+00:00",
            rating = 8.5,
            notes = "Superbe",
            occasion = "Dîner",
            companions = "Marc",
            wouldRebuy = true,
            photoFileIds = listOf(43L, 44L),
        ),
        Tasting(
            id = 951,
            uuid = "tasting-2",
            serverId = null,
            version = 0,
            bottleId = 901,
            tastedAt = "2026-12-15T19:00:00+00:00",
            rating = null,
            notes = null,
            occasion = null,
            companions = null,
            wouldRebuy = false,
            photoFileIds = emptyList(),
        ),
    ),
    photos = listOf(
        "vintages/vintage-1_front.jpg",
        "tastings/tasting-1/1700000000000.jpg",
    ),
)

fun fullBackupManifest(snapshot: BackupSnapshot = fullBackupSnapshot()): BackupManifest =
    BackupManifest(
        schemaVersion = BackupJson.SCHEMA_VERSION,
        exportedAt = "2027-01-01T12:00:00+00:00",
        appVersion = "1.3.0",
        counts = snapshot.counts(),
    )
