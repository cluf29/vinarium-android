package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.net.NextcloudClient
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.data.repo.VinariumRepository
import org.json.JSONObject

internal data class PullOutcome(
    val ok: Boolean,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val downloadedPhotos: Int = 0,
    val message: String? = null,
    val failure: SyncFailureKind = SyncFailureKind.NONE,
)

/**
 * Applies the server change journal to the local SQLite mirror: pages of
 * `GET /sync/changes`, server-wins conflict resolution against the outbox,
 * cursor persistence and photo downloads.
 */
internal class SyncPuller(
    private val client: NextcloudClient,
    private val syncDao: SyncDao,
    private val repository: VinariumRepository,
    private val photoStore: PhotoStore,
) {
    private data class ApplyStats(
        val conflicts: Int = 0,
        val downloadedPhotos: Int = 0,
        val warnings: Int = 0,
    )

    fun pullAll(): PullOutcome {
        var since = repository.getSyncCursor()
        var pulled = 0
        var conflicts = 0
        var downloadedPhotos = 0
        var warnings = 0
        var skipped = 0
        var firstSkipReason: String? = null
        var pages = 0

        while (true) {
            pages++
            if (pages > MAX_PAGES) {
                return PullOutcome(
                    ok = false,
                    pulled = pulled,
                    conflicts = conflicts,
                    downloadedPhotos = downloadedPhotos,
                    message = appendWarnings("Pull interrompu : trop de pages", warnings),
                    failure = SyncFailureKind.PERMANENT,
                )
            }
            val previousSince = since
            val page = try {
                val json = client.getJsonObject("/sync/changes?since=$since&limit=$PAGE_LIMIT")
                SyncChangesParser.parse(json)
            } catch (e: Exception) {
                return PullOutcome(
                    ok = false,
                    pulled = pulled,
                    conflicts = conflicts,
                    downloadedPhotos = downloadedPhotos,
                    message = appendWarnings(
                        "Pull impossible : ${e.message ?: e.javaClass.simpleName}",
                        warnings,
                    ),
                    failure = SyncErrors.failureKindFor(e),
                )
            }

            for (change in page.changes) {
                try {
                    val stats = applyChange(change)
                    pulled++
                    conflicts += stats.conflicts
                    downloadedPhotos += stats.downloadedPhotos
                    warnings += stats.warnings
                } catch (e: Exception) {
                    // Quarantine a change that cannot be applied: skip it with a
                    // visible warning instead of blocking the whole sync forever.
                    skipped++
                    if (firstSkipReason == null) {
                        firstSkipReason = "${change.entity}#${change.seq}: " +
                            (e.message ?: e.javaClass.simpleName)
                    }
                }
            }

            // Every change of the page was either applied or skipped: advance past all of them.
            val processed = page.changes.size
            var nextCursor = SyncCursorLogic.nextCursor(since, page, processed)
            if (page.changes.isNotEmpty()) nextCursor = maxOf(nextCursor, page.cursor)
            if (nextCursor > since) {
                repository.setSyncCursor(nextCursor)
                since = nextCursor
            }

            if (!page.hasMore) break
            if (nextCursor <= previousSince) {
                return PullOutcome(
                    ok = false,
                    pulled = pulled,
                    conflicts = conflicts,
                    downloadedPhotos = downloadedPhotos,
                    message = appendWarnings("Pull interrompu : curseur bloqué", warnings),
                    failure = SyncFailureKind.PERMANENT,
                )
            }
        }

        val parts = ArrayList<String>()
        if (warnings > 0) parts.add(warningMessage(warnings))
        if (skipped > 0) {
            val reason = firstSkipReason?.let { " : $it" } ?: ""
            parts.add("$skipped changement(s) ignoré(s)$reason")
        }
        return PullOutcome(
            ok = true,
            pulled = pulled,
            conflicts = conflicts,
            downloadedPhotos = downloadedPhotos,
            message = if (parts.isEmpty()) null else parts.joinToString(" ; "),
        )
    }

    private fun applyChange(change: ServerChange): ApplyStats {
        val entity = change.entity
        if (entity !in SUPPORTED_ENTITIES) {
            throw IllegalArgumentException("entité inconnue '$entity'")
        }
        val data = change.data
        val isDelete = change.action == "delete" || data == null

        if (isDelete) {
            val uuid = if (change.id > 0L) syncDao.uuidForServerId(entity, change.id) else null
            var conflicts = 0
            if (uuid != null) {
                val pending = syncDao.findOutboxByEntityUuid(uuid)
                if (pending.isNotEmpty()) {
                    syncDao.deleteOutboxEntries(pending.map { it.id })
                    conflicts = 1
                }
            }
            if (change.id > 0L) {
                val deleted = syncDao.deleteFromServerById(entity, change.id)
                if (deleted && uuid != null) cleanupPhotosAfterDelete(entity, uuid)
            }
            return ApplyStats(conflicts = conflicts)
        }

        val payload = data
        val uuid = payload.optString("uuid", "").trim()
        if (uuid.isEmpty()) {
            throw IllegalArgumentException("uuid absent dans le changement $entity#${change.seq}")
        }

        val oldVintagePhotos = if (entity == "vintage") syncDao.vintagePhotoFileIds(uuid) else null
        val pending = syncDao.findOutboxByEntityUuid(uuid)

        // Throws IllegalStateException("Missing parent ...") when ordering is broken;
        // the message is propagated as-is so the failure is not masked.
        syncDao.upsertFromServer(entity, payload, change.seq)

        var conflicts = 0
        if (pending.isNotEmpty()) {
            syncDao.deleteOutboxEntries(pending.map { it.id })
            conflicts = 1
        }

        var downloadedPhotos = 0
        var warnings = 0
        when (entity) {
            "vintage" -> {
                val stats = syncVintagePhotos(uuid, payload, oldVintagePhotos)
                downloadedPhotos += stats.first
                warnings += stats.second
            }

            "tasting" -> {
                val stats = syncTastingPhotos(uuid, payload)
                downloadedPhotos += stats.first
                warnings += stats.second
            }
        }
        return ApplyStats(
            conflicts = conflicts,
            downloadedPhotos = downloadedPhotos,
            warnings = warnings,
        )
    }

    /** Returns (downloaded, warnings). */
    private fun syncVintagePhotos(
        uuid: String,
        data: JSONObject,
        oldPhotos: Pair<Long?, Long?>?,
    ): Pair<Int, Int> {
        val serverId = data.optLong("id", -1L).takeIf { it > 0L }
            ?: syncDao.serverIdForUuid("vintage", uuid)
            ?: return 0 to 0
        var downloaded = 0
        var warnings = 0
        val sides = listOf(
            Triple(PhotoSide.FRONT, "photoFrontFileId", oldPhotos?.first),
            Triple(PhotoSide.BACK, "photoBackFileId", oldPhotos?.second),
        )
        for ((side, key, oldId) in sides) {
            val newId = data.longOrNullPositive(key)
            val path = photoStore.vintagePhotoPath(uuid, side)
            val exists = photoStore.exists(path)
            when (SyncPhotoPlanner.vintagePhotoAction(newId, oldId, exists)) {
                PhotoAction.DOWNLOAD -> {
                    try {
                        val bytes = client.downloadBytes("/vintages/$serverId/photo/${side.wire}")
                        photoStore.importFromBytes(bytes, path)
                        downloaded++
                    } catch (_: Exception) {
                        warnings++
                    }
                }

                PhotoAction.DELETE -> {
                    photoStore.delete(path)
                }

                PhotoAction.NONE -> Unit
            }
        }
        return downloaded to warnings
    }

    /** Returns (downloaded, warnings). */
    private fun syncTastingPhotos(uuid: String, data: JSONObject): Pair<Int, Int> {
        val serverId = data.optLong("id", -1L).takeIf { it > 0L }
            ?: syncDao.serverIdForUuid("tasting", uuid)
            ?: return 0 to 0
        val wanted = syncDao.tastingPhotoFileIds(uuid)
        val dir = SyncPhotoPlanner.tastingPhotoDir(uuid)
        val existingIds = SyncPhotoPlanner.parseServerFileIds(photoStore.list(dir))
        val plan = SyncPhotoPlanner.planTastingPhotos(wanted, existingIds)
        for (fileId in plan.deleteFileIds) {
            photoStore.delete(SyncPhotoPlanner.serverTastingPhotoPath(uuid, fileId))
        }
        var downloaded = 0
        var warnings = 0
        for (fileId in plan.downloadFileIds) {
            try {
                val bytes = client.downloadBytes("/tastings/$serverId/photo/$fileId")
                photoStore.importFromBytes(bytes, SyncPhotoPlanner.serverTastingPhotoPath(uuid, fileId))
                downloaded++
            } catch (_: Exception) {
                warnings++
            }
        }
        return downloaded to warnings
    }

    private fun cleanupPhotosAfterDelete(entity: String, uuid: String) {
        when (entity) {
            "vintage" -> {
                photoStore.delete(photoStore.vintagePhotoPath(uuid, PhotoSide.FRONT))
                photoStore.delete(photoStore.vintagePhotoPath(uuid, PhotoSide.BACK))
            }

            "tasting" -> photoStore.deleteDir(SyncPhotoPlanner.tastingPhotoDir(uuid))
        }
    }

    private fun JSONObject.longOrNullPositive(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        val value = optLong(key, -1L)
        return value.takeIf { it > 0L }
    }

    private fun appendWarnings(message: String, warnings: Int): String =
        if (warnings > 0) "$message (${warningMessage(warnings)})" else message

    private fun warningMessage(warnings: Int): String =
        "$warnings photo(s) non téléchargée(s)"

    companion object {
        private const val PAGE_LIMIT = 500
        private const val MAX_PAGES = 500

        private val SUPPORTED_ENTITIES = setOf(
            "cellar", "shelf", "compartment", "level", "slot",
            "producer", "wine", "vintage", "purchase", "bottle", "tasting",
        )
    }
}
