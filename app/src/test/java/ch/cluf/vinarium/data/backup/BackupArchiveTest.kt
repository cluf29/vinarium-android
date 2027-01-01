package ch.cluf.vinarium.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun photoFiles(): Pair<Map<String, File>, BackupSnapshot> {
        val root = temp.newFolder("photos-src")
        val vintage = File(root, "vintages/vintage-1_front.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val tasting = File(root, "tastings/tasting-1/1700000000000.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(5, 6, 7, 8, 9))
        }
        val snapshot = fullBackupSnapshot()
        return mapOf(
            "vintages/vintage-1_front.jpg" to vintage,
            "tastings/tasting-1/1700000000000.jpg" to tasting,
        ) to snapshot
    }

    private fun writeArchive(snapshot: BackupSnapshot = fullBackupSnapshot()): ByteArray {
        val (files, _) = photoFiles()
        val manifest = fullBackupManifest(snapshot)
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, snapshot, manifest, files)
        return out.toByteArray()
    }

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun assertRejected(reason: BackupErrorReason, bytes: ByteArray) {
        val staging = File(temp.root, "staging-${System.nanoTime()}")
        val error = assertThrows(BackupException::class.java) {
            BackupArchive.read(ByteArrayInputStream(bytes), staging)
        }
        assertEquals(reason, error.reason)
        assertTrue(error.message!!.isNotBlank())
        assertFalse("staging directory should be removed", staging.exists())
    }

    @Test
    fun `archive round trips data and photos through staging`() {
        val bytes = writeArchive()
        val staging = File(temp.root, "staging-ok")
        val staged = BackupArchive.read(ByteArrayInputStream(bytes), staging)
        assertEquals(fullBackupSnapshot(), staged.snapshot)
        assertEquals(fullBackupManifest(), staged.manifest)
        val vintage = File(staged.photoDir, "vintages/vintage-1_front.jpg")
        val tasting = File(staged.photoDir, "tastings/tasting-1/1700000000000.jpg")
        assertTrue(vintage.isFile)
        assertTrue(tasting.isFile)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), vintage.readBytes())
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9), tasting.readBytes())
        assertTrue(staged.stagingDir.exists())
    }

    @Test
    fun `not a zip is rejected`() {
        assertRejected(BackupErrorReason.NOT_A_ZIP, "definitely not a zip".toByteArray())
    }

    @Test
    fun `zip missing manifest is rejected`() {
        val snapshot = fullBackupSnapshot()
        val bytes = zipOf(mapOf(BackupArchive.DATA_NAME to BackupJson.encode(snapshot).toByteArray()))
        assertRejected(BackupErrorReason.MISSING_MANIFEST, bytes)
    }

    @Test
    fun `zip missing data is rejected`() {
        val manifest = fullBackupManifest()
        val bytes = zipOf(
            mapOf(BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray()),
        )
        assertRejected(BackupErrorReason.MISSING_DATA, bytes)
    }

    @Test
    fun `corrupt data json inside zip is rejected`() {
        val manifest = fullBackupManifest()
        val bytes = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray(),
                BackupArchive.DATA_NAME to "{broken".toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.CORRUPT_JSON, bytes)
    }

    @Test
    fun `unsupported schema inside zip is rejected`() {
        val manifest = fullBackupManifest()
        val snapshot = fullBackupSnapshot()
        val bytes = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest.copy(schemaVersion = 3))
                    .toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(snapshot).toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.UNSUPPORTED_SCHEMA, bytes)
    }

    @Test
    fun `orphan reference and counters mismatch inside zip are rejected`() {
        val base = fullBackupSnapshot()
        val orphan = base.copy(
            shelves = base.shelves.map { if (it.id == 10L) it.copy(cellarId = 999) else it },
        )
        val orphanBytes = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(fullBackupManifest(orphan))
                    .toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(orphan).toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.BROKEN_REFERENCE, orphanBytes)

        val manifest = fullBackupManifest(base)
        val mismatched = manifest.copy(counts = manifest.counts.copy(cellars = 99))
        val badCountsBytes = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(mismatched).toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(base).toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.COUNTS_MISMATCH, badCountsBytes)
    }

    @Test
    fun `missing or undeclared photo in zip is rejected`() {
        val base = fullBackupSnapshot()
        val manifest = fullBackupManifest(base)
        val withoutPhotos = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(base).toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.INVALID_PHOTO, withoutPhotos)

        val extraPhoto = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(base).toByteArray(),
                "photos/vintages/vintage-1_front.jpg" to byteArrayOf(1),
                "photos/tastings/tasting-1/1700000000000.jpg" to byteArrayOf(2),
                "photos/tastings/extra.jpg" to byteArrayOf(3),
            ),
        )
        assertRejected(BackupErrorReason.INVALID_PHOTO, extraPhoto)
    }

    @Test
    fun `unexpected entry and path traversal are rejected`() {
        val snapshot = fullBackupSnapshot()
        val manifest = fullBackupManifest(snapshot)
        val unexpected = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(snapshot).toByteArray(),
                "outbox.json" to "[]".toByteArray(),
            ),
        )
        assertRejected(BackupErrorReason.INVALID_DATA, unexpected)

        val traversal = zipOf(
            mapOf(
                BackupArchive.MANIFEST_NAME to BackupJson.encodeManifest(manifest).toByteArray(),
                BackupArchive.DATA_NAME to BackupJson.encode(snapshot).toByteArray(),
                "photos/../evil.jpg" to byteArrayOf(1),
            ),
        )
        assertRejected(BackupErrorReason.INVALID_DATA, traversal)
    }

    @Test
    fun `photo staging path matches relative app path`() {
        val bytes = writeArchive()
        val staging = File(temp.root, "staging-paths")
        val staged = BackupArchive.read(ByteArrayInputStream(bytes), staging)
        assertEquals(
            listOf("vintages/vintage-1_front.jpg", "tastings/tasting-1/1700000000000.jpg").sorted(),
            staged.snapshot.photos.sorted(),
        )
        assertTrue(File(staged.photoDir, "vintages").isDirectory)
        assertTrue(File(staged.photoDir, "tastings/tasting-1").isDirectory)
    }
}
