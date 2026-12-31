package ch.cluf.vinarium.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncWorkerTest {

    @Test
    fun `successful sync maps to success`() {
        assertEquals(
            SyncWorkerOutcome.SUCCESS,
            syncWorkerOutcome(SyncResult(ok = true, pulled = 3)),
        )
    }

    @Test
    fun `not linked or not configured maps to success without retry`() {
        assertEquals(
            SyncWorkerOutcome.SUCCESS,
            syncWorkerOutcome(
                SyncResult(ok = false, message = "Not linked", failure = SyncFailureKind.NOT_LINKED),
            ),
        )
    }

    @Test
    fun `retryable failure maps to retry`() {
        assertEquals(
            SyncWorkerOutcome.RETRY,
            syncWorkerOutcome(
                SyncResult(ok = false, message = "HTTP 503", failure = SyncFailureKind.RETRYABLE),
            ),
        )
    }

    @Test
    fun `permanent failure maps to failure`() {
        assertEquals(
            SyncWorkerOutcome.FAILURE,
            syncWorkerOutcome(
                SyncResult(ok = false, message = "HTTP 404", failure = SyncFailureKind.PERMANENT),
            ),
        )
    }

    @Test
    fun `failure without explicit kind maps to failure`() {
        assertEquals(
            SyncWorkerOutcome.FAILURE,
            syncWorkerOutcome(SyncResult(ok = false, message = "unknown")),
        )
    }
}
