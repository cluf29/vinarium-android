package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.net.NextcloudHttpException
import java.io.IOException

/** Error classification rules for the outbox push loop and background sync. */
object SyncErrors {
    /**
     * HTTP 4xx responses that mean the operation itself is invalid and will
     * never succeed when retried (bad request, missing target, conflict,
     * validation error, ...). Auth/session/rate-limit statuses are NOT
     * permanent rejections: they keep the operation for the next sync.
     */
    fun isPermanentRejection(statusCode: Int): Boolean {
        if (statusCode !in 400..499) return false
        return statusCode !in setOf(401, 403, 408, 412, 429)
    }

    /**
     * True when a failed network call is worth retrying automatically:
     * transport/IO errors and HTTP 5xx. HTTP 4xx responses are definitive for
     * the background worker (the next periodic run still tries again).
     */
    fun isRetryable(error: Throwable): Boolean = when (error) {
        is NextcloudHttpException -> error.statusCode >= 500
        is IOException -> true
        else -> false
    }

    fun failureKindFor(error: Throwable): SyncFailureKind =
        if (isRetryable(error)) SyncFailureKind.RETRYABLE else SyncFailureKind.PERMANENT
}
