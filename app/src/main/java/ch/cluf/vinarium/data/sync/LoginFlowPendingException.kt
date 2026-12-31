package ch.cluf.vinarium.data.sync

/**
 * Thrown by [SyncEngine.pollLoginFlow] while the user has not yet completed
 * the browser Login Flow v2 step (Nextcloud answers 404 on the poll endpoint).
 * Callers should retry polling after a short delay.
 */
class LoginFlowPendingException : Exception("Login Flow still pending")
