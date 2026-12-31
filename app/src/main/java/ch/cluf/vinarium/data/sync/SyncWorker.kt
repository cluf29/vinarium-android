package ch.cluf.vinarium.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ch.cluf.vinarium.AppContainer
import kotlinx.coroutines.CancellationException

/** Decision taken by the background worker after a sync attempt. */
enum class SyncWorkerOutcome {
    SUCCESS,
    RETRY,
    FAILURE,
}

/**
 * Pure mapping from a [SyncResult] to the WorkManager outcome. Not linked or
 * not configured is a no-op success; retryable failures (network/IO, HTTP 5xx)
 * are retried with backoff; definitive failures stop silently.
 */
fun syncWorkerOutcome(result: SyncResult): SyncWorkerOutcome = when {
    result.ok -> SyncWorkerOutcome.SUCCESS
    result.failure == SyncFailureKind.NOT_LINKED -> SyncWorkerOutcome.SUCCESS
    result.failure == SyncFailureKind.RETRYABLE -> SyncWorkerOutcome.RETRY
    else -> SyncWorkerOutcome.FAILURE
}

/**
 * Background Nextcloud sync worker. Does nothing (no network) when the app is
 * not linked or credentials are missing. Nothing is logged or notified.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.get(applicationContext)
        if (!container.prefs.linked || !container.prefs.isConfigured) {
            return Result.success()
        }
        val result = try {
            container.syncEngine.syncNow()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return if (SyncErrors.isRetryable(e)) Result.retry() else Result.failure()
        }
        return when (syncWorkerOutcome(result)) {
            SyncWorkerOutcome.SUCCESS -> Result.success()
            SyncWorkerOutcome.RETRY -> Result.retry()
            SyncWorkerOutcome.FAILURE -> Result.failure()
        }
    }
}
