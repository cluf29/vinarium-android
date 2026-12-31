package ch.cluf.vinarium.data.sync

/** Error classification rules for the outbox push loop. */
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
}
