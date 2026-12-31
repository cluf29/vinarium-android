package ch.cluf.vinarium.data.sync

/** Action to take for one vintage label side after a server change. */
enum class PhotoAction { DOWNLOAD, DELETE, NONE }

/** Pure planning logic for photo downloads/deletions during a pull. */
object SyncPhotoPlanner {

    private val SERVER_FILE_REGEX = Regex("""^server_(\d+)\.jpg$""")
    private val UNSAFE_SEGMENT_REGEX = Regex("[^A-Za-z0-9_-]")

    /**
     * Decides whether one label side must be downloaded, deleted or left
     * untouched. [oldFileId] is the server file id stored locally before the
     * change was applied (null when the local vintage did not exist).
     */
    fun vintagePhotoAction(
        newFileId: Long?,
        oldFileId: Long?,
        localFileExists: Boolean,
    ): PhotoAction = when {
        newFileId == null -> if (localFileExists) PhotoAction.DELETE else PhotoAction.NONE
        !localFileExists -> PhotoAction.DOWNLOAD
        oldFileId != newFileId -> PhotoAction.DOWNLOAD
        else -> PhotoAction.NONE
    }

    data class TastingPhotoPlan(
        val downloadFileIds: List<Long>,
        val deleteFileIds: List<Long>,
    )

    /**
     * Compares the server photo id list of a tasting with the server files
     * already present locally (`server_<fileId>.jpg`).
     */
    fun planTastingPhotos(
        serverFileIds: List<Long>,
        existingServerFileIds: List<Long>,
    ): TastingPhotoPlan {
        val wanted = serverFileIds.distinct()
        val existing = existingServerFileIds.distinct()
        return TastingPhotoPlan(
            downloadFileIds = wanted.filter { it !in existing },
            deleteFileIds = existing.filter { it !in wanted },
        )
    }

    /** Directory (relative to the photo root) holding a tasting's photos. */
    fun tastingPhotoDir(tastingUuid: String): String = "tastings/${safeSegment(tastingUuid)}"

    /** Deterministic local path of a tasting photo downloaded from the server. */
    fun serverTastingPhotoPath(tastingUuid: String, fileId: Long): String =
        "${tastingPhotoDir(tastingUuid)}/server_$fileId.jpg"

    /** Extracts the server photo file id from a `server_<id>.jpg` file name. */
    fun parseServerPhotoFileId(fileNameOrPath: String): Long? {
        val name = fileNameOrPath.substringAfterLast('/')
        val match = SERVER_FILE_REGEX.matchEntire(name) ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    /** Server photo ids present in a list of relative photo paths. */
    fun parseServerFileIds(paths: List<String>): List<Long> =
        paths.mapNotNull { parseServerPhotoFileId(it) }

    /** Returns the single newly uploaded file id, or null when ambiguous. */
    fun singleNewFileId(previousFileIds: List<Long>, currentFileIds: List<Long>): Long? {
        val newIds = currentFileIds.filter { it !in previousFileIds }
        return if (newIds.size == 1) newIds.first() else null
    }

    /** Mirrors `PhotoStore.safeSegment` for path construction. */
    fun safeSegment(value: String): String =
        value.trim().replace(UNSAFE_SEGMENT_REGEX, "_").ifEmpty { "x" }
}
