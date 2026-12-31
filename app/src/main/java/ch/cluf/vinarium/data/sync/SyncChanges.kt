package ch.cluf.vinarium.data.sync

import org.json.JSONArray
import org.json.JSONObject

/** One server change journal entry returned by `GET /sync/changes`. */
data class ServerChange(
    val seq: Long,
    val entity: String,
    val action: String,
    val id: Long,
    val data: JSONObject?,
)

/** One page of `GET /sync/changes`. */
data class SyncChangesPage(
    val cursor: Long,
    val hasMore: Boolean,
    val changes: List<ServerChange>,
)

/** Pure parser for the `GET /sync/changes` response. */
object SyncChangesParser {
    fun parse(root: JSONObject): SyncChangesPage {
        val cursor = root.optLong("cursor", 0L)
        val hasMore = root.optBoolean("hasMore", false)
        val array: JSONArray = root.optJSONArray("changes") ?: JSONArray()
        val changes = ArrayList<ServerChange>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val data = if (!obj.has("data") || obj.isNull("data")) null else obj.optJSONObject("data")
            changes.add(
                ServerChange(
                    seq = obj.getLong("seq"),
                    entity = obj.getString("entity"),
                    action = obj.optString("action", "update"),
                    id = obj.optLong("id", 0L),
                    data = data,
                )
            )
        }
        return SyncChangesPage(cursor = cursor, hasMore = hasMore, changes = changes)
    }

    fun parse(body: String): SyncChangesPage = parse(JSONObject(body))
}

/** Cursor arithmetic for paged pulls, including partially applied pages. */
object SyncCursorLogic {
    /**
     * Cursor to persist after applying [appliedChanges] entries of [page].
     * Never moves past an applied change: if the first change of the page
     * failed, the cursor stays at [since].
     */
    fun nextCursor(since: Long, page: SyncChangesPage, appliedChanges: Int): Long {
        require(appliedChanges in 0..page.changes.size) {
            "appliedChanges out of range: $appliedChanges/${page.changes.size}"
        }
        if (appliedChanges > 0) {
            return maxOf(since, page.changes[appliedChanges - 1].seq)
        }
        if (page.changes.isEmpty()) {
            return maxOf(since, page.cursor)
        }
        return since
    }
}

/** Conflict rules between a server change and pending outbox operations. */
object SyncConflictRules {
    /**
     * Resolves the local (client) UUID targeted by a server change. For
     * create/update the UUID is in the payload; for a delete the local UUID
     * is looked up from the server id.
     */
    fun entityUuidForChange(
        change: ServerChange,
        uuidForServerId: (entity: String, serverId: Long) -> String?,
    ): String? {
        val data = change.data
        if (change.action == "delete" || data == null) {
            if (change.id <= 0L) return null
            return uuidForServerId(change.entity, change.id)?.takeIf { it.isNotBlank() }
        }
        val uuid = data.optString("uuid", "").trim()
        return uuid.takeIf { it.isNotEmpty() }
    }
}
