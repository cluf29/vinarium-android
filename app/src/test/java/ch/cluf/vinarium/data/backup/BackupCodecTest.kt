package ch.cluf.vinarium.data.backup

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BackupCodecTest {

    @Test
    fun `snapshot round trips through data json`() {
        val snapshot = fullBackupSnapshot()
        val json = BackupJson.encode(snapshot)
        val decoded = BackupJson.decode(json)
        assertEquals(snapshot, decoded)
        assertEquals(2, decoded.cellars.size)
        assertEquals(listOf("CHF", "EUR"), decoded.cellars.map { it.currency })
        assertEquals(listOf("Venthône", null), decoded.cellars.map { it.location })
        assertEquals(
            listOf("fridge", "shelf", "other"),
            decoded.shelves.map { it.kind.wire },
        )
        assertEquals(null, decoded.purchases[1].unitPrice)
        assertEquals(snapshot.photos, decoded.photos)
    }

    @Test
    fun `manifest round trips through json`() {
        val manifest = fullBackupManifest()
        val decoded = BackupJson.decodeManifest(BackupJson.encodeManifest(manifest))
        assertEquals(manifest, decoded)
    }

    @Test
    fun `exported json never contains sync metadata or secret keys`() {
        val forbiddenKeys = setOf(
            "nextcloudUrl",
            "nextcloud_url",
            "login",
            "appPassword",
            "app_password",
            "syncCursor",
            "sync_cursor",
            "serverId",
            "server_id",
            "version",
            "outbox",
        )
        val dataJson = BackupJson.encode(fullBackupSnapshot())
        val manifestJson = BackupJson.encodeManifest(fullBackupManifest())
        val keys = HashSet<String>()
        collectKeys(JSONObject(dataJson), keys)
        collectKeys(JSONObject(manifestJson), keys)
        for (forbidden in forbiddenKeys) {
            assertFalse("forbidden key $forbidden in data.json", forbidden in keys)
            assertFalse("data.json mentions $forbidden", dataJson.contains("\"$forbidden\""))
            assertFalse("manifest.json mentions $forbidden", manifestJson.contains("\"$forbidden\""))
        }
    }

    @Test
    fun `counts report every entity and total`() {
        val counts = fullBackupSnapshot().counts()
        assertEquals(2, counts.cellars)
        assertEquals(3, counts.shelves)
        assertEquals(3, counts.compartments)
        assertEquals(3, counts.levels)
        assertEquals(7, counts.slots)
        assertEquals(2, counts.producers)
        assertEquals(2, counts.wines)
        assertEquals(2, counts.vintages)
        assertEquals(2, counts.purchases)
        assertEquals(3, counts.bottles)
        assertEquals(2, counts.tastings)
        assertEquals(2, counts.photos)
        assertEquals(31, counts.totalEntities)
    }

    @Test
    fun `backup file name uses local timestamp pattern`() {
        val name = BackupNaming.fileName(LocalDateTime.of(2027, 1, 1, 9, 5))
        assertEquals("vinarium-backup-20270101-0905.zip", name)
        val late = BackupNaming.fileName(LocalDateTime.of(2027, 12, 31, 23, 59))
        assertEquals("vinarium-backup-20271231-2359.zip", late)
        assertTrue(name.startsWith("vinarium-backup-") && name.endsWith(".zip"))
    }

    private fun collectKeys(value: Any?, out: MutableSet<String>) {
        when (value) {
            is JSONObject -> {
                for (key in value.keys()) {
                    out.add(key)
                    collectKeys(value.opt(key), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    collectKeys(value.opt(i), out)
                }
            }
        }
    }
}
