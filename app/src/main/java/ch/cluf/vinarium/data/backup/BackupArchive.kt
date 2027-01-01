package ch.cluf.vinarium.data.backup

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A backup archive read from disk, staged and validated before any mutation. */
data class StagedBackup(
    val snapshot: BackupSnapshot,
    val manifest: BackupManifest,
    /** Directory holding the restored photo tree (`vintages/`, `tastings/`). */
    val photoDir: File,
    /** Scratch directory to delete after restore or cancel. */
    val stagingDir: File,
)

/** Writes and reads the `.zip` backup format (schema v1). */
object BackupArchive {

    const val MANIFEST_NAME = "manifest.json"
    const val DATA_NAME = "data.json"
    const val PHOTOS_DIR = "photos"
    private const val PHOTOS_PREFIX = "$PHOTOS_DIR/"
    private const val MAX_MANIFEST_BYTES = 256 * 1024
    private const val MAX_DATA_BYTES = 64 * 1024 * 1024
    const val MAX_PHOTO_BYTES = 12 * 1024 * 1024
    private const val MAX_ENTRIES = 6_000
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 512L * 1024 * 1024
    private const val MAX_ARCHIVE_BYTES = 512L * 1024 * 1024

    /**
     * Writes `manifest.json`, `data.json` and every declared photo. [photoFiles]
     * maps each relative photo path to its local file. Fails without producing
     * a half-written archive only at the stream level; callers should build
     * into a temporary file before copying to the user's destination.
     */
    fun write(
        out: OutputStream,
        snapshot: BackupSnapshot,
        manifest: BackupManifest,
        photoFiles: Map<String, File>,
    ) {
        val photos = snapshot.photos.sorted()
        if (photos.size != photos.toSet().size) {
            throw BackupException(BackupErrorReason.INVALID_PHOTO, "duplicate photo path")
        }
        val manifestBytes = BackupJson.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
        val dataBytes = BackupJson.encode(snapshot).toByteArray(Charsets.UTF_8)
        var totalBytes = manifestBytes.size.toLong() + dataBytes.size.toLong()
        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
            throw BackupException(BackupErrorReason.TOO_LARGE, "backup exceeds size limit")
        }
        for (path in photos) {
            if (!BackupValidator.isValidPhotoPath(path)) {
                throw BackupException(BackupErrorReason.INVALID_PHOTO, "invalid photo path '$path'")
            }
            val file = photoFiles[path]
            if (file == null || !file.isFile) {
                throw BackupException(BackupErrorReason.INVALID_PHOTO, "missing photo '$path'")
            }
            if (file.length() > MAX_PHOTO_BYTES) {
                throw BackupException(BackupErrorReason.TOO_LARGE, "photo too large '$path'")
            }
            totalBytes += file.length()
            if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                throw BackupException(BackupErrorReason.TOO_LARGE, "backup exceeds size limit")
            }
        }
        ZipOutputStream(out).use { zip ->
            writeEntry(zip, MANIFEST_NAME, manifestBytes)
            writeEntry(zip, DATA_NAME, dataBytes)
            for (path in photos) {
                val file = photoFiles.getValue(path)
                zip.putNextEntry(ZipEntry(PHOTOS_PREFIX + path))
                file.inputStream().use { input -> input.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    /**
     * Reads and validates [input] into [stagingDir]. All photos are staged
     * under `stagingDir/photos`; on any failure the staging directory is
     * removed and a [BackupException] (or I/O error) is thrown.
     */
    fun read(input: InputStream, stagingDir: File): StagedBackup {
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        if (!stagingDir.mkdirs()) throw IOException("Cannot create backup staging directory")
        val photosDir = File(stagingDir, PHOTOS_DIR)
        if (!photosDir.mkdirs()) throw IOException("Cannot create backup photo staging directory")
        try {
            var manifestText: String? = null
            var dataText: String? = null
            val stagedPaths = ArrayList<String>()
            val seenEntries = HashSet<String>()
            var entryCount = 0
            var totalBytes = 0L
            val counting = CountingInputStream(input, MAX_ARCHIVE_BYTES)
            val zip = ZipInputStream(BufferedInputStream(counting))
            zip.use { stream ->
                while (true) {
                    val entry = stream.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw BackupException(BackupErrorReason.TOO_LARGE, "too many archive entries")
                    }
                    val name = entry.name
                    validateEntryName(name)
                    if (entry.isDirectory) {
                        if (name == "$PHOTOS_DIR/" || name.startsWith(PHOTOS_PREFIX)) continue
                        throw BackupException(BackupErrorReason.INVALID_DATA, "unexpected directory '$name'")
                    }
                    if (!seenEntries.add(name)) {
                        throw BackupException(BackupErrorReason.INVALID_DATA, "duplicate entry '$name'")
                    }
                    when {
                        name == MANIFEST_NAME -> {
                            val bytes = readEntryBytes(
                                stream,
                                name,
                                MAX_MANIFEST_BYTES,
                                totalBytes,
                            ) { totalBytes = it }
                            manifestText = bytes.toString(Charsets.UTF_8)
                        }
                        name == DATA_NAME -> {
                            val bytes = readEntryBytes(
                                stream,
                                name,
                                MAX_DATA_BYTES,
                                totalBytes,
                            ) { totalBytes = it }
                            dataText = bytes.toString(Charsets.UTF_8)
                        }
                        name.startsWith(PHOTOS_PREFIX) -> {
                            val relative = name.removePrefix(PHOTOS_PREFIX)
                            if (!BackupValidator.isValidPhotoPath(relative)) {
                                throw BackupException(
                                    BackupErrorReason.INVALID_PHOTO,
                                    "invalid photo entry '$name'",
                                )
                            }
                            val bytes = readEntryBytes(
                                stream,
                                name,
                                MAX_PHOTO_BYTES,
                                totalBytes,
                            ) { totalBytes = it }
                            val target = resolveStagedPhoto(photosDir, relative)
                            val parent = target.parentFile
                            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                                throw IOException("Cannot create staged photo directory")
                            }
                            target.writeBytes(bytes)
                            stagedPaths.add(relative)
                        }
                        else -> throw BackupException(
                            BackupErrorReason.INVALID_DATA,
                            "unexpected archive entry '$name'",
                        )
                    }
                    stream.closeEntry()
                }
            }
            if (entryCount == 0) {
                throw BackupException(BackupErrorReason.NOT_A_ZIP)
            }
            val manifestJson = manifestText
                ?: throw BackupException(BackupErrorReason.MISSING_MANIFEST)
            val dataJson = dataText
                ?: throw BackupException(BackupErrorReason.MISSING_DATA)
            val manifest = BackupJson.decodeManifest(manifestJson)
            val snapshot = BackupJson.decode(dataJson)
            BackupValidator.validate(snapshot, manifest, stagedPaths)
            return StagedBackup(
                snapshot = snapshot,
                manifest = manifest,
                photoDir = photosDir,
                stagingDir = stagingDir,
            )
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            throw t
        }
    }

    private fun validateEntryName(name: String) {
        if (name.isBlank() || name.length > 300) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid archive entry name")
        }
        if (name.startsWith("/") || name.contains('\\') || name.contains('\u0000')) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid archive entry name")
        }
        if (name.split('/').any { it == ".." }) {
            throw BackupException(BackupErrorReason.INVALID_DATA, "invalid archive entry name")
        }
    }

    private fun resolveStagedPhoto(photosDir: File, relative: String): File {
        val rootPath = photosDir.canonicalPath + File.separator
        val target = File(photosDir, relative)
        val canonical = target.canonicalPath
        if (!canonical.startsWith(rootPath)) {
            throw BackupException(BackupErrorReason.INVALID_PHOTO, "photo path escapes staging")
        }
        return target
    }

    private fun readEntryBytes(
        stream: ZipInputStream,
        name: String,
        maxBytes: Int,
        alreadyRead: Long,
        updateTotal: (Long) -> Unit,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var entryBytes = 0L
        var total = alreadyRead
        try {
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                entryBytes += read
                if (entryBytes > maxBytes) {
                    throw BackupException(BackupErrorReason.TOO_LARGE, "$name exceeds $maxBytes bytes")
                }
                total += read
                if (total > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw BackupException(BackupErrorReason.TOO_LARGE, "archive exceeds size limit")
                }
                out.write(buffer, 0, read)
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: ZipException) {
            throw BackupException(BackupErrorReason.NOT_A_ZIP, e.message)
        } catch (e: IOException) {
            throw BackupException(BackupErrorReason.NOT_A_ZIP, e.message)
        }
        updateTotal(total)
        return out.toByteArray()
    }

    private class CountingInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
    ) : InputStream() {
        private var count = 0L

        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) bump(1)
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = delegate.read(b, off, len)
            if (read > 0) bump(read.toLong())
            return read
        }

        private fun bump(bytes: Long) {
            count += bytes
            if (count > maxBytes) {
                throw BackupException(BackupErrorReason.TOO_LARGE, "archive exceeds size limit")
            }
        }

        override fun close() = delegate.close()
    }
}
