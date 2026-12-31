package ch.cluf.vinarium.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncPhotoPlannerTest {

    @Test
    fun `no server photo and no local file is a no-op`() {
        assertEquals(
            PhotoAction.NONE,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = null, oldFileId = null, localFileExists = false),
        )
    }

    @Test
    fun `removed server photo deletes the local file`() {
        assertEquals(
            PhotoAction.DELETE,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = null, oldFileId = 12L, localFileExists = true),
        )
    }

    @Test
    fun `new server photo downloads when the local file is missing`() {
        assertEquals(
            PhotoAction.DOWNLOAD,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = 12L, oldFileId = null, localFileExists = false),
        )
        assertEquals(
            PhotoAction.DOWNLOAD,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = 12L, oldFileId = 12L, localFileExists = false),
        )
    }

    @Test
    fun `unchanged server photo already on disk is skipped`() {
        assertEquals(
            PhotoAction.NONE,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = 12L, oldFileId = 12L, localFileExists = true),
        )
    }

    @Test
    fun `changed server photo is re-downloaded even if a local file exists`() {
        assertEquals(
            PhotoAction.DOWNLOAD,
            SyncPhotoPlanner.vintagePhotoAction(newFileId = 13L, oldFileId = 12L, localFileExists = true),
        )
    }

    @Test
    fun `tasting photo plan splits download delete and keep`() {
        val plan = SyncPhotoPlanner.planTastingPhotos(
            serverFileIds = listOf(1L, 2L, 2L),
            existingServerFileIds = listOf(2L, 3L, 3L),
        )
        assertEquals(listOf(1L), plan.downloadFileIds)
        assertEquals(listOf(3L), plan.deleteFileIds)
    }

    @Test
    fun `tasting photo plan is empty when both sides match`() {
        val plan = SyncPhotoPlanner.planTastingPhotos(listOf(4L, 5L), listOf(5L, 4L))
        assertEquals(emptyList<Long>(), plan.downloadFileIds)
        assertEquals(emptyList<Long>(), plan.deleteFileIds)
    }

    @Test
    fun `server tasting photo paths are deterministic and parse back`() {
        val path = SyncPhotoPlanner.serverTastingPhotoPath("tasting-1", 42L)
        assertEquals("tastings/tasting-1/server_42.jpg", path)
        assertEquals(42L, SyncPhotoPlanner.parseServerPhotoFileId(path))
        assertEquals(42L, SyncPhotoPlanner.parseServerPhotoFileId("server_42.jpg"))
        assertNull(SyncPhotoPlanner.parseServerPhotoFileId("tastings/tasting-1/1735657200000.jpg"))
        assertNull(SyncPhotoPlanner.parseServerPhotoFileId("server_abc.jpg"))
    }

    @Test
    fun `parseServerFileIds ignores user uploaded file names`() {
        val ids = SyncPhotoPlanner.parseServerFileIds(
            listOf(
                "tastings/t-1/1735657200000.jpg",
                "tastings/t-1/server_7.jpg",
                "tastings/t-1/server_8.jpg",
            ),
        )
        assertEquals(listOf(7L, 8L), ids)
    }

    @Test
    fun `safeSegment mirrors PhotoStore sanitization`() {
        assertEquals("tasting-1", SyncPhotoPlanner.safeSegment("tasting-1"))
        assertEquals("a_b_c", SyncPhotoPlanner.safeSegment(" a/b c "))
        assertEquals("___", SyncPhotoPlanner.safeSegment("///"))
        assertEquals("x", SyncPhotoPlanner.safeSegment("   "))
        assertEquals("tastings/a_b_c/server_7.jpg", SyncPhotoPlanner.serverTastingPhotoPath("a/b c", 7L))
    }

    @Test
    fun `singleNewFileId detects the uploaded photo and rejects ambiguity`() {
        assertEquals(2L, SyncPhotoPlanner.singleNewFileId(listOf(1L), listOf(1L, 2L)))
        assertNull(SyncPhotoPlanner.singleNewFileId(listOf(1L), listOf(1L, 2L, 3L)))
        assertNull(SyncPhotoPlanner.singleNewFileId(listOf(1L), listOf(1L)))
    }
}
