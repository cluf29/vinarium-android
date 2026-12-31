package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.net.NextcloudHttpException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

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

    @Test
    fun `network io and http 5xx errors are retryable`() {
        assertTrue(SyncErrors.isRetryable(IOException("timeout")))
        assertTrue(SyncErrors.isRetryable(NextcloudHttpException(500, null)))
        assertTrue(SyncErrors.isRetryable(NextcloudHttpException(503, "unavailable")))
        assertEquals(SyncFailureKind.RETRYABLE, SyncErrors.failureKindFor(IOException("down")))
        assertEquals(SyncFailureKind.RETRYABLE, SyncErrors.failureKindFor(NextcloudHttpException(502, null)))
    }

    @Test
    fun `http 4xx and non network errors are permanent failures`() {
        assertFalse(SyncErrors.isRetryable(NextcloudHttpException(400, null)))
        assertFalse(SyncErrors.isRetryable(NextcloudHttpException(401, null)))
        assertFalse(SyncErrors.isRetryable(NextcloudHttpException(404, null)))
        assertFalse(SyncErrors.isRetryable(NextcloudHttpException(422, null)))
        assertFalse(SyncErrors.isRetryable(IllegalStateException("bad state")))
        assertEquals(SyncFailureKind.PERMANENT, SyncErrors.failureKindFor(NextcloudHttpException(404, null)))
        assertEquals(SyncFailureKind.PERMANENT, SyncErrors.failureKindFor(IllegalStateException("bad state")))
    }
}
