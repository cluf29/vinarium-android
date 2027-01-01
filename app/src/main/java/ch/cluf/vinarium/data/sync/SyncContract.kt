package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.model.Cellar

/** Result of a credential/server probe. */
data class ConnectionTest(
    val ok: Boolean,
    val emptyServer: Boolean?,
    val message: String?,
)

/** Nextcloud Login Flow v2 session (browser hand-off). */
data class LoginFlowSession(
    val serverUrl: String,
    val loginUrl: String,
    val pollEndpoint: String,
    val token: String,
)

/** Credentials obtained from Login Flow v2 or entered manually. */
data class LoginCredentials(
    val serverUrl: String,
    val loginName: String,
    val appPassword: String,
)

/** Direction chosen when the local app and the server both exist. */
enum class CompleteLinkMode {
    /** Replace local data with the server's cellar (destructive for local). */
    PULL_SERVER,

    /** Push the local standalone cellar to an empty server. */
    PUSH_LOCAL,
}

/** Why a sync run failed; drives the background worker retry policy. */
enum class SyncFailureKind {
    /** No failure. */
    NONE,

    /** Not linked or credentials missing: nothing to do, no network call was made. */
    NOT_LINKED,

    /** Network/IO error or HTTP 5xx: safe to retry later. */
    RETRYABLE,

    /** Definitive failure (HTTP 4xx, invalid data, rejected operations). */
    PERMANENT,
}

/** Outcome of a link or sync run. */
data class SyncResult(
    val ok: Boolean,
    val pulled: Int = 0,
    val pushed: Int = 0,
    val conflicts: Int = 0,
    val downloadedPhotos: Int = 0,
    val message: String? = null,
    val failure: SyncFailureKind = SyncFailureKind.NONE,
)

/**
 * Contract between the UI layer and the sync engine implementation
 * (`data/sync/SyncEngineImpl`). All methods perform network I/O and must be
 * called from a coroutine (IO dispatcher).
 */
interface SyncEngine {
    suspend fun testConnection(url: String, login: String, appPassword: String): ConnectionTest
    suspend fun startLoginFlow(url: String): LoginFlowSession
    suspend fun pollLoginFlow(session: LoginFlowSession): LoginCredentials
    suspend fun probeServerEmpty(): Boolean
    suspend fun completeLink(mode: CompleteLinkMode): SyncResult
    suspend fun syncNow(): SyncResult
    suspend fun disconnect()

    /**
     * Linked-mode cellar mutations (the server owns the structure). They call
     * `POST/PATCH/DELETE /api/v1/cellars[...]` and refresh the local mirror.
     * On network/HTTP failure the local data is left untouched and an
     * [java.io.IOException] with a readable message is thrown.
     */
    suspend fun createCellar(name: String, currency: String, location: String? = null): Cellar
    suspend fun updateCellar(
        uuid: String,
        name: String? = null,
        currency: String? = null,
        location: String? = null,
        updateLocation: Boolean = location != null,
    ): Cellar
    suspend fun deleteCellar(uuid: String): Int
}
