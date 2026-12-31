package ch.cluf.vinarium.data.sync

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import ch.cluf.vinarium.core.Dates
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Schedules Nextcloud background sync with WorkManager.
 *
 * - one unique periodic work (`vinarium-sync`) every hour, only while a
 *   network is connected, with exponential backoff;
 * - one unique immediate work (`vinarium-sync-soon`) for foreground and
 *   network-return triggers, also network-constrained.
 *
 * All calls are best-effort: if WorkManager is unavailable (direct boot,
 * stripped test environment) they do nothing and the manual sync button in
 * the settings screen remains available.
 */
object SyncScheduler {
    const val PERIODIC_WORK_NAME = "vinarium-sync"
    const val SYNC_SOON_WORK_NAME = "vinarium-sync-soon"
    const val PERIODIC_INTERVAL_MINUTES = 60L
    const val BACKOFF_SECONDS = 30L

    /** Minimum gap between two foreground-triggered sync requests. */
    const val FOREGROUND_MIN_INTERVAL_SECONDS = 120L

    private val networkConstraints: Constraints
        get() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    fun schedulePeriodic(context: Context) {
        try {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(
                PERIODIC_INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            )
                .setConstraints(networkConstraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                // UPDATE keeps a single schedule and applies the current interval and
                // constraints after an app update (KEEP would freeze the old definition).
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } catch (_: Throwable) {
            // Background sync is best-effort; manual sync still works.
        }
    }

    fun syncSoon(context: Context) {
        try {
            val builder = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(networkConstraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // On API 31+ expedited work runs without a notification. On older
                // versions it would require a foreground notification, which the app
                // deliberately avoids (no notifications).
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                SYNC_SOON_WORK_NAME,
                // KEEP: a pending/running sync already covers this trigger.
                ExistingWorkPolicy.KEEP,
                builder.build(),
            )
        } catch (_: Throwable) {
            // Background sync is best-effort; manual sync still works.
        }
    }

    fun cancel(context: Context) {
        try {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(SYNC_SOON_WORK_NAME)
        } catch (_: Throwable) {
            // Best-effort cleanup.
        }
    }

    /**
     * True when a foreground trigger should enqueue an immediate sync: no
     * previous successful sync, or it is at least two minutes old. A timestamp
     * in the future (clock change) skips the trigger instead of spamming.
     */
    fun shouldSyncOnForeground(lastSyncAt: String?, now: Instant = Instant.now()): Boolean {
        val last = lastSyncAt?.let(Dates::parseTimestamp) ?: return true
        return !last.plusSeconds(FOREGROUND_MIN_INTERVAL_SECONDS).isAfter(now)
    }
}
