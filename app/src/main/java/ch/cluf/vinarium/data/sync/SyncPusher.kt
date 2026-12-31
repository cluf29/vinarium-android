package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.net.NextcloudClient
import ch.cluf.vinarium.data.net.NextcloudHttpException
import ch.cluf.vinarium.data.outbox.OutboxOps
import ch.cluf.vinarium.data.photo.PhotoStore
import org.json.JSONObject
import java.io.IOException

internal data class PushOutcome(
    val ok: Boolean,
    val pushed: Int = 0,
    val rejected: Int = 0,
    val aborted: Boolean = false,
    val message: String? = null,
    val failure: SyncFailureKind = SyncFailureKind.NONE,
)

/**
 * Drains the local outbox in insertion order (`id ASC`). Permanent 4xx errors
 * reject the operation and continue; network errors and 5xx/auth/rate-limit
 * responses stop the loop and keep the operation for the next sync.
 */
internal class SyncPusher(
    private val client: NextcloudClient,
    private val syncDao: SyncDao,
    private val photoStore: PhotoStore,
) {
    private class LocalPhotoMissingException : Exception()

    fun pushAll(): PushOutcome {
        val entries = syncDao.listOutbox()
        var pushed = 0
        var rejected = 0
        val errors = mutableListOf<String>()

        for (entry in entries) {
            val payload = try {
                JSONObject(entry.payloadJson)
            } catch (_: Exception) {
                syncDao.deleteOutbox(entry.id)
                rejected++
                addError(errors, "${entry.op}: payload JSON invalide")
                continue
            }

            val result = SyncOpsMapper.map(
                entry.op,
                payload,
                ServerIdLookup { entity, uuid -> syncDao.serverIdForUuid(entity, uuid) },
            )
            if (result is MapResult.Rejected) {
                syncDao.deleteOutbox(entry.id)
                rejected++
                addError(errors, "${entry.op}: ${result.reason}")
                continue
            }
            val mapped = (result as MapResult.Ok).mapped

            try {
                val response = executeCall(mapped)
                val updates = SyncOpsMapper.parseResponse(mapped.postAction, response)
                applyResponseUpdates(updates, entry.op)
                syncDao.deleteOutbox(entry.id)
                pushed++
            } catch (_: LocalPhotoMissingException) {
                syncDao.deleteOutbox(entry.id)
                rejected++
                addError(errors, "${entry.op}: fichier photo local introuvable")
            } catch (e: NextcloudHttpException) {
                if (e.statusCode == 404 && entry.op.endsWith("_delete")) {
                    // The server entity is already gone: the delete reached its goal.
                    syncDao.deleteOutbox(entry.id)
                    pushed++
                } else if (SyncErrors.isPermanentRejection(e.statusCode)) {
                    syncDao.deleteOutbox(entry.id)
                    rejected++
                    addError(errors, "${entry.op}: ${e.message}")
                } else {
                    val head = "Push interrompu sur ${entry.op} : ${e.message}"
                    return PushOutcome(
                        ok = false,
                        pushed = pushed,
                        rejected = rejected,
                        aborted = true,
                        message = combineMessages(head, errors, rejected),
                        failure = SyncErrors.failureKindFor(e),
                    )
                }
            } catch (e: IOException) {
                val detail = e.message ?: e.javaClass.simpleName
                val head = "Push interrompu sur ${entry.op} : $detail"
                return PushOutcome(
                    ok = false,
                    pushed = pushed,
                    rejected = rejected,
                    aborted = true,
                    message = combineMessages(head, errors, rejected),
                    failure = SyncFailureKind.RETRYABLE,
                )
            }
        }

        return PushOutcome(
            ok = rejected == 0,
            pushed = pushed,
            rejected = rejected,
            aborted = false,
            message = rejectedMessage(errors, rejected),
            failure = if (rejected > 0) SyncFailureKind.PERMANENT else SyncFailureKind.NONE,
        )
    }

    private fun executeCall(mapped: MappedOutboxOp): JSONObject? {
        return when (val call = mapped.call) {
            is OutboxCall.Json -> {
                val response = client.requestJson(call.method, call.path, call.body)
                response.jsonObjectOrNull()
            }

            is OutboxCall.PhotoUpload -> {
                val bytes = photoStore.readBytes(call.localPath)
                    ?: throw LocalPhotoMissingException()
                val filename = call.localPath.substringAfterLast('/').ifBlank { "photo.jpg" }
                val response = client.uploadPhoto(call.path, bytes, filename)
                response.jsonObjectOrNull()
            }
        }
    }

    private fun applyResponseUpdates(updates: ResponseUpdates, op: String) {
        for (update in updates.serverIds) {
            syncDao.updateServerId(update.entity, update.uuid, update.serverId)
        }
        updates.vintagePhoto?.let { update ->
            val side = when (update.side) {
                "front" -> PhotoSide.FRONT
                "back" -> PhotoSide.BACK
                else -> null
            }
            if (side != null) {
                syncDao.updateVintagePhotoFileId(update.vintageUuid, side, update.fileId)
            }
        }
        updates.tastingPhotos?.let { update ->
            val previous = syncDao.tastingPhotoFileIds(update.tastingUuid)
            syncDao.updateTastingPhotoFileIds(update.tastingUuid, update.fileIds)
            val localPath = update.localPath
            if (op == OutboxOps.TASTING_PHOTO_UPLOAD && localPath != null) {
                val newId = SyncPhotoPlanner.singleNewFileId(previous, update.fileIds)
                if (newId != null) {
                    moveLocalPhotoToServerName(localPath, update.tastingUuid, newId)
                }
            }
        }
    }

    /**
     * Renames an uploaded tasting photo to the deterministic `server_<id>.jpg`
     * name so the following pull does not download the same photo again.
     */
    private fun moveLocalPhotoToServerName(localPath: String, tastingUuid: String, fileId: Long) {
        try {
            val source = photoStore.resolve(localPath)
            if (!source.isFile) return
            val targetRelative = SyncPhotoPlanner.serverTastingPhotoPath(tastingUuid, fileId)
            val target = photoStore.resolve(targetRelative)
            if (source.canonicalPath == target.canonicalPath) return
            target.parentFile?.mkdirs()
            if (target.exists()) target.delete()
            if (!source.renameTo(target)) {
                target.writeBytes(source.readBytes())
                source.delete()
            }
        } catch (_: Exception) {
            // Best effort: the next pull can still download the photo under its server name.
        }
    }

    private fun addError(errors: MutableList<String>, message: String) {
        if (errors.size < MAX_ERROR_DETAILS) errors.add(message)
    }

    private fun rejectedMessage(errors: List<String>, rejected: Int): String? {
        if (rejected <= 0) return null
        val details = if (errors.isEmpty()) "" else " : ${errors.joinToString("; ")}"
        return "$rejected opération(s) rejetée(s)$details"
    }

    private fun combineMessages(head: String, errors: List<String>, rejected: Int): String {
        val rejectedPart = rejectedMessage(errors, rejected)
        return if (rejectedPart == null) head else "$head ; $rejectedPart"
    }

    companion object {
        private const val MAX_ERROR_DETAILS = 5
    }
}
