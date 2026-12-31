package ch.cluf.vinarium.data.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncErrorsTest {

    @Test
    fun `validation and missing target statuses are permanent rejections`() {
        assertTrue(SyncErrors.isPermanentRejection(400))
        assertTrue(SyncErrors.isPermanentRejection(404))
        assertTrue(SyncErrors.isPermanentRejection(409))
        assertTrue(SyncErrors.isPermanentRejection(422))
    }

    @Test
    fun `authentication session and rate limit statuses keep the operation for retry`() {
        assertFalse(SyncErrors.isPermanentRejection(401))
        assertFalse(SyncErrors.isPermanentRejection(403))
        assertFalse(SyncErrors.isPermanentRejection(408))
        assertFalse(SyncErrors.isPermanentRejection(412))
        assertFalse(SyncErrors.isPermanentRejection(429))
    }

    @Test
    fun `server errors and success statuses are never permanent rejections`() {
        assertFalse(SyncErrors.isPermanentRejection(500))
        assertFalse(SyncErrors.isPermanentRejection(502))
        assertFalse(SyncErrors.isPermanentRejection(503))
        assertFalse(SyncErrors.isPermanentRejection(200))
        assertFalse(SyncErrors.isPermanentRejection(201))
        assertFalse(SyncErrors.isPermanentRejection(302))
    }
}
