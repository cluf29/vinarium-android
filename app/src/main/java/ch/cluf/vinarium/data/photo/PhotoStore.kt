package ch.cluf.vinarium.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import ch.cluf.vinarium.data.model.PhotoSide
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Local photo storage under `filesDir/photos`. Files are referenced by a
 * relative path (always with `/` separators) stored in the outbox payloads.
 * All methods perform blocking disk I/O; call them off the main thread.
 */
class PhotoStore(context: Context) {

    private val resolver = context.applicationContext.contentResolver
    private val root: File = File(context.applicationContext.filesDir, ROOT_DIR)

    /** Relative path of a vintage label photo: `vintages/<uuid>_<side>.jpg`. */
    fun vintagePhotoPath(vintageUuid: String, side: PhotoSide): String =
        "vintages/${safeSegment(vintageUuid)}_${side.wire}.jpg"

    /** Relative path for a new tasting photo, unique within the tasting folder. */
    fun newTastingPhotoPath(tastingUuid: String): String {
        val dir = "tastings/${safeSegment(tastingUuid)}"
        var stamp = System.currentTimeMillis()
        var candidate = "$dir/$stamp.jpg"
        while (resolve(candidate).exists()) {
            stamp++
            candidate = "$dir/$stamp.jpg"
        }
        return candidate
    }

    /** Resolves a relative path inside the photo root, rejecting traversal. */
    fun resolve(relativePath: String): File {
        val rel = relativePath.trim().trimStart('/')
        require(rel.isNotEmpty()) { "Empty photo path" }
        require(!rel.contains("..")) { "Invalid photo path: $relativePath" }
        val canonicalRoot = root.canonicalPath + File.separator
        val file = File(root, rel)
        val canonical = file.canonicalPath
        require(canonical.startsWith(canonicalRoot)) { "Photo path escapes storage root" }
        return file
    }

    fun absolutePath(relativePath: String): String = resolve(relativePath).absolutePath

    fun exists(relativePath: String): Boolean = try {
        resolve(relativePath).isFile
    } catch (_: IllegalArgumentException) {
        false
    }

    /**
     * Decodes an image from a content [uri], downsizes it so its longest side
     * is at most [maxDimension], and stores it as JPEG at [relativePath].
     * Returns [relativePath].
     */
    fun importFromUri(
        uri: Uri,
        relativePath: String,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        quality: Int = DEFAULT_JPEG_QUALITY,
    ): String {
        val bytes = openBytes(uri) ?: throw IOException("Cannot open image: $uri")
        return importFromBytes(bytes, relativePath, maxDimension, quality)
    }

    /**
     * Decodes an image from [bytes], downsizes it so its longest side is at
     * most [maxDimension], and stores it as JPEG at [relativePath].
     * Returns [relativePath].
     */
    fun importFromBytes(
        bytes: ByteArray,
        relativePath: String,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        quality: Int = DEFAULT_JPEG_QUALITY,
    ): String {
        require(maxDimension > 0) { "maxDimension must be positive" }
        require(quality in 1..100) { "quality must be in 1..100" }
        require(bytes.isNotEmpty()) { "Empty image data" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unsupported or corrupt image")
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IOException("Failed to decode image")
        try {
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest > maxDimension) {
                val scale = maxDimension.toFloat() / longest
                val width = maxOf(1, (bitmap.width * scale).roundToInt())
                val height = maxOf(1, (bitmap.height * scale).roundToInt())
                val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
            }
            val target = resolve(relativePath)
            val parent = target.parentFile
                ?: throw IOException("Invalid photo destination: $relativePath")
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException("Cannot create photo directory: $parent")
            }
            val tmp = File(parent, target.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                    throw IOException("Failed to encode JPEG")
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("Cannot write photo: $relativePath")
            }
            return relativePath
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun readBytes(relativePath: String): ByteArray? {
        val file = try {
            resolve(relativePath)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!file.isFile) return null
        if (file.length() > MAX_STORED_PHOTO_BYTES) return null
        return try {
            file.readBytes()
        } catch (_: IOException) {
            null
        }
    }

    fun delete(relativePath: String): Boolean {
        val file = try {
            resolve(relativePath)
        } catch (_: IllegalArgumentException) {
            return false
        }
        return file.isFile && file.delete()
    }

    /** Deletes a directory tree relative to the photo root. */
    fun deleteDir(relativeDir: String): Boolean {
        val dir = try {
            resolve(relativeDir)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (!dir.exists()) return false
        if (!dir.isDirectory) return dir.delete()
        val rootPath = root.canonicalPath + File.separator
        if (!dir.canonicalPath.startsWith(rootPath)) return false
        return dir.deleteRecursively()
    }

    /** Lists files in a relative directory as sorted relative paths. */
    fun list(relativeDir: String): List<String> {
        val dir = try {
            resolve(relativeDir)
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        if (!dir.isDirectory) return emptyList()
        val base = root.canonicalPath + File.separator
        return dir.listFiles()
            .orEmpty()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .sortedBy { it.name }
            .map { it.canonicalPath.removePrefix(base) }
    }

    fun clearAll() {
        root.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Lists every regular file under the photo root as sorted relative paths. */
    fun listAll(): List<String> {
        if (!root.isDirectory) return emptyList()
        val base = root.canonicalPath + File.separator
        return root.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .map { it.canonicalPath.removePrefix(base).replace(File.separatorChar, '/') }
            .sorted()
            .toList()
    }

    /**
     * Replaces the whole photo tree with [stagedDir] (a directory laid out like
     * the photo root). Returns a token whose [Replacement.commit] deletes the
     * old files and whose [Replacement.rollback] restores them on failure.
     */
    fun swapIn(stagedDir: File): Replacement {
        if (!stagedDir.isDirectory) throw IOException("Staged photo directory missing")
        val parent = root.parentFile ?: throw IOException("Photo root has no parent directory")
        val backupDir = File(parent, "$ROOT_DIR.pre-restore")
        if (backupDir.exists()) backupDir.deleteRecursively()
        val hadRoot = root.exists()
        if (hadRoot && !root.renameTo(backupDir)) {
            throw IOException("Cannot move current photo directory aside")
        }
        if (!stagedDir.renameTo(root)) {
            if (hadRoot) backupDir.renameTo(root)
            throw IOException("Cannot install restored photo directory")
        }
        return Replacement(backupDir)
    }

    inner class Replacement internal constructor(private val backupDir: File) {
        fun commit() {
            if (backupDir.exists()) backupDir.deleteRecursively()
        }

        fun rollback() {
            if (root.exists()) root.deleteRecursively()
            if (backupDir.exists()) backupDir.renameTo(root)
        }
    }

    private fun openBytes(uri: Uri): ByteArray? {
        return try {
            resolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_INPUT_PHOTO_BYTES) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun safeSegment(value: String): String =
        value.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "x" }

    companion object {
        const val ROOT_DIR = "photos"
        const val DEFAULT_MAX_DIMENSION = 1600
        const val DEFAULT_JPEG_QUALITY = 85
        private const val MAX_STORED_PHOTO_BYTES = 12L * 1024 * 1024
        private const val MAX_INPUT_PHOTO_BYTES = 40 * 1024 * 1024

        fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
            var sample = 1
            var w = width
            var h = height
            while (w / 2 >= maxDimension || h / 2 >= maxDimension) {
                w /= 2
                h /= 2
                sample *= 2
            }
            return sample
        }
    }
}
