package ch.cluf.vinarium.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SyncSchedulerTest {

    @Test
    fun `periodic and immediate work names are distinct and stable`() {
        assertEquals("vinarium-sync", SyncScheduler.PERIODIC_WORK_NAME)
        assertEquals("vinarium-sync-soon", SyncScheduler.SYNC_SOON_WORK_NAME)
        assertNotEquals(SyncScheduler.PERIODIC_WORK_NAME, SyncScheduler.SYNC_SOON_WORK_NAME)
    }

    @Test
    fun `periodic interval is one hour and respect work manager minimum`() {
        assertEquals(60L, SyncScheduler.PERIODIC_INTERVAL_MINUTES)
        val intervalMillis = SyncScheduler.PERIODIC_INTERVAL_MINUTES * 60_000L
        assertTrue(intervalMillis >= 15 * 60_000L)
    }

    @Test
    fun `background sync backoff respects work manager minimum`() {
        assertTrue(SyncScheduler.BACKOFF_SECONDS >= 10L)
    }

    @Test
    fun `foreground sync runs when never synced or timestamp invalid`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        assertTrue(SyncScheduler.shouldSyncOnForeground(null, now))
        assertTrue(SyncScheduler.shouldSyncOnForeground("not-a-date", now))
    }

    @Test
    fun `foreground sync is skipped when last sync is recent or in the future`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        assertFalse(SyncScheduler.shouldSyncOnForeground("2026-12-31T11:59:00+00:00", now))
        assertFalse(SyncScheduler.shouldSyncOnForeground("2026-12-31T12:00:00+00:00", now))
        assertFalse(SyncScheduler.shouldSyncOnForeground("2026-12-31T12:05:00+00:00", now))
    }

    @Test
    fun `foreground sync runs after the two minute throttle window`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        assertTrue(SyncScheduler.shouldSyncOnForeground("2026-12-31T11:58:00+00:00", now))
        assertTrue(SyncScheduler.shouldSyncOnForeground("2026-12-31T11:00:00+00:00", now))
    }
}
