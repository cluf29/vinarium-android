package ch.cluf.vinarium.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupValidationTest {

    private fun assertRejected(reason: BackupErrorReason, block: () -> Unit) {
        val error = assertThrows(BackupException::class.java) { block() }
        assertEquals(reason, error.reason)
        assertNotNull(error.message)
        assertTrue(error.message!!.isNotBlank())
    }

    private fun validate(snapshot: BackupSnapshot, manifest: BackupManifest = fullBackupManifest(snapshot)) {
        BackupValidator.validate(snapshot, manifest, snapshot.photos)
    }

    @Test
    fun `valid snapshot passes`() {
        val snapshot = fullBackupSnapshot()
        validate(snapshot, fullBackupManifest(snapshot))
    }

    @Test
    fun `unknown schema version is rejected`() {
        val manifestJson = BackupJson.encodeManifest(fullBackupManifest())
            .replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        val error = assertThrows(BackupException::class.java) { BackupJson.decodeManifest(manifestJson) }
        assertEquals(BackupErrorReason.UNSUPPORTED_SCHEMA, error.reason)

        val snapshot = fullBackupSnapshot()
        assertRejected(BackupErrorReason.UNSUPPORTED_SCHEMA) {
            BackupValidator.validate(snapshot, fullBackupManifest(snapshot).copy(schemaVersion = 2))
        }

        val dataJson = BackupJson.encode(snapshot).replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        assertRejected(BackupErrorReason.UNSUPPORTED_SCHEMA) { BackupJson.decode(dataJson) }
    }

    @Test
    fun `corrupt json is rejected`() {
        assertRejected(BackupErrorReason.CORRUPT_JSON) { BackupJson.decode("{not json") }
        assertRejected(BackupErrorReason.CORRUPT_JSON) { BackupJson.decodeManifest("[]") }
    }

    @Test
    fun `invalid enum value is rejected`() {
        val json = BackupJson.encode(fullBackupSnapshot()).replace("\"kind\":\"fridge\"", "\"kind\":\"cabinet\"")
        assertRejected(BackupErrorReason.INVALID_DATA) { BackupJson.decode(json) }
    }

    @Test
    fun `every orphan reference is rejected`() {
        val base = fullBackupSnapshot()
        val cases: List<Pair<String, (BackupSnapshot) -> BackupSnapshot>> = listOf(
            "shelf->cellar" to { s -> s.copy(shelves = s.shelves.map { if (it.id == 10L) it.copy(cellarId = 999) else it }) },
            "compartment->shelf" to { s ->
                s.copy(compartments = s.compartments.map { if (it.id == 100L) it.copy(shelfId = 999) else it })
            },
            "level->compartment" to { s ->
                s.copy(levels = s.levels.map { if (it.id == 1000L) it.copy(compartmentId = 999) else it })
            },
            "slot->compartment" to { s ->
                s.copy(slots = s.slots.map { if (it.id == 10000L) it.copy(compartmentId = 999) else it })
            },
            "wine->producer" to { s ->
                s.copy(wines = s.wines.map { if (it.id == 600L) it.copy(producerId = 999) else it })
            },
            "vintage->wine" to { s ->
                s.copy(vintages = s.vintages.map { if (it.id == 700L) it.copy(wineId = 999) else it })
            },
            "purchase->vintage" to { s ->
                s.copy(purchases = s.purchases.map { if (it.id == 800L) it.copy(vintageId = 999) else it })
            },
            "bottle->purchase" to { s ->
                s.copy(bottles = s.bottles.map { if (it.id == 900L) it.copy(purchaseId = 999) else it })
            },
            "bottle->slot" to { s ->
                s.copy(bottles = s.bottles.map { if (it.id == 900L) it.copy(slotId = 999L) else it })
            },
            "tasting->bottle" to { s ->
                s.copy(tastings = s.tastings.map { if (it.id == 950L) it.copy(bottleId = 999) else it })
            },
        )
        for ((label, mutate) in cases) {
            val mutated = mutate(base)
            val error = assertThrows("expected rejection for $label", BackupException::class.java) {
                validate(mutated)
            }
            assertEquals("reason for $label", BackupErrorReason.BROKEN_REFERENCE, error.reason)
        }
    }

    @Test
    fun `manifest counters mismatch is rejected`() {
        val snapshot = fullBackupSnapshot()
        val manifest = fullBackupManifest(snapshot)
        val bad = manifest.copy(counts = manifest.counts.copy(bottles = manifest.counts.bottles + 1))
        assertRejected(BackupErrorReason.COUNTS_MISMATCH) { validate(snapshot, bad) }
    }

    @Test
    fun `duplicate ids uuids and slot conflicts are rejected`() {
        val base = fullBackupSnapshot()
        assertRejected(BackupErrorReason.INVALID_DATA) {
            validate(base.copy(producers = base.producers + base.producers.first()))
        }
        assertRejected(BackupErrorReason.INVALID_DATA) {
            validate(base.copy(wines = base.wines.mapIndexed { i, w -> if (i == 1) w.copy(uuid = "wine-1") else w }))
        }
        assertRejected(BackupErrorReason.INVALID_DATA) {
            validate(base.copy(slots = base.slots + base.slots.first().copy(id = 99999, uuid = "slot-99999")))
        }
        assertRejected(BackupErrorReason.INVALID_DATA) {
            validate(base.copy(bottles = base.bottles.map { if (it.id == 901L) it.copy(slotId = 10000) else it }))
        }
    }

    @Test
    fun `empty backup without cellar is rejected`() {
        val snapshot = BackupSnapshot()
        assertRejected(BackupErrorReason.INVALID_DATA) {
            BackupValidator.validate(snapshot, fullBackupManifest(snapshot), emptyList())
        }
    }

    @Test
    fun `entity and photo limits are enforced`() {
        val base = fullBackupSnapshot()
        val tooManyCellars = base.copy(
            cellars = (1..BackupValidator.MAX_CELLARS + 1).map { base.cellars.first() },
        )
        assertRejected(BackupErrorReason.TOO_LARGE) { validate(tooManyCellars) }

        val tooManyPhotos = base.copy(
            photos = (0..BackupValidator.MAX_PHOTOS).map { "vintages/photo-$it.jpg" },
        )
        assertRejected(BackupErrorReason.TOO_LARGE) { validate(tooManyPhotos) }
    }

    @Test
    fun `invalid or mismatched photos are rejected`() {
        val base = fullBackupSnapshot()
        assertRejected(BackupErrorReason.INVALID_PHOTO) {
            validate(base.copy(photos = listOf("../secret.jpg")))
        }
        assertRejected(BackupErrorReason.INVALID_PHOTO) {
            validate(base.copy(photos = base.photos + base.photos.first()))
        }
        assertRejected(BackupErrorReason.INVALID_PHOTO) {
            BackupValidator.validate(base, fullBackupManifest(base), base.photos.drop(1))
        }
        assertRejected(BackupErrorReason.INVALID_PHOTO) {
            BackupValidator.validate(base, fullBackupManifest(base), base.photos + "tastings/extra.jpg")
        }
    }
}
