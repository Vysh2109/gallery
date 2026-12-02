package com.vyshnav.gallery.data

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.UUID

data class ExifInfo(
    val camera: String? = null,
    val settings: String? = null,
    val location: LatLng? = null,
)

/** File operations on photos and videos: copy, move, rename, save, locked folder, motion photos. */
object MediaOps {

    private const val TAG = "MediaOps"

    fun writeRequest(context: Context, uris: List<Uri>): IntentSender =
        MediaStore.createWriteRequest(context.contentResolver, uris).intentSender

    private fun collectionFor(mime: String): Uri =
        if (mime.startsWith("video/")) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Android only allows media in a few top-level folders; fall back to Pictures/. */
    fun safeRelativePath(path: String, mime: String): String {
        val p = path.trim().trim('/').ifEmpty { "Pictures" } + "/"
        val top = p.substringBefore('/')
        val allowed = if (mime.startsWith("video/")) setOf("DCIM", "Movies", "Pictures") else setOf("DCIM", "Pictures")
        return if (top in allowed) p else "Pictures/${p.trimEnd('/').substringAfterLast('/')}/"
    }

    /** Inserts a new media file and fills it from [write]. Returns the new uri or null. */
    fun insert(
        context: Context,
        name: String,
        mime: String,
        relativePath: String,
        dateTaken: Long = System.currentTimeMillis(),
        write: (java.io.OutputStream) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, safeRelativePath(relativePath, mime))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (dateTaken > 0) put(MediaStore.MediaColumns.DATE_TAKEN, dateTaken)
        }
        val uri = runCatching { resolver.insert(collectionFor(mime), values) }.getOrNull() ?: return null
        return try {
            resolver.openOutputStream(uri)?.use(write) ?: error("no output stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            Log.w(TAG, "insert failed", e)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun copyTo(context: Context, item: MediaItem, relativePath: String): Boolean {
        val resolver = context.contentResolver
        return insert(context, item.name, item.mimeType, relativePath, item.dateTaken) { out ->
            resolver.openInputStream(item.uri)?.use { it.copyTo(out) } ?: error("no input")
        } != null
    }

    /** Needs a granted write request for [item] first. */
    fun moveTo(context: Context, item: MediaItem, relativePath: String): Boolean = try {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.RELATIVE_PATH, safeRelativePath(relativePath, item.mimeType))
        }
        context.contentResolver.update(item.uri, values, null, null) > 0
    } catch (e: Exception) {
        Log.w(TAG, "move failed", e)
        false
    }

    /** Needs a granted write request for [item] first. Keeps the file extension. */
    fun rename(context: Context, item: MediaItem, newBaseName: String): Boolean = try {
        val ext = item.name.substringAfterLast('.', "")
        val clean = newBaseName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val full = if (ext.isNotEmpty() && !clean.endsWith(".$ext", ignoreCase = true)) "$clean.$ext" else clean
        val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, full) }
        context.contentResolver.update(item.uri, values, null, null) > 0
    } catch (e: Exception) {
        Log.w(TAG, "rename failed", e)
        false
    }

    fun saveBitmap(context: Context, bitmap: Bitmap, name: String, relativePath: String): Uri? =
        insert(context, name, "image/jpeg", relativePath) { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }

    fun saveFile(context: Context, file: File, name: String, mime: String, relativePath: String): Uri? =
        insert(context, name, mime, relativePath) { out -> file.inputStream().use { it.copyTo(out) } }

    fun editedName(original: String, suffix: String, ext: String = "jpg"): String {
        val base = original.substringBeforeLast('.')
        return "${base}_$suffix.$ext"
    }

    // ---------- EXIF ----------

    private fun openOriginal(context: Context, uri: Uri): InputStream? {
        val original = runCatching { MediaStore.setRequireOriginal(uri) }.getOrNull()
        if (original != null) {
            runCatching { context.contentResolver.openInputStream(original) }.getOrNull()?.let { return it }
        }
        return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
    }

    fun readLocation(context: Context, uri: Uri): LatLng? = try {
        openOriginal(context, uri)?.use { stream ->
            ExifInterface(stream).latLong?.let { if (it[0] == 0.0 && it[1] == 0.0) null else LatLng(it[0], it[1]) }
        }
    } catch (e: Exception) {
        null
    }

    fun readExif(context: Context, item: MediaItem): ExifInfo {
        if (item.isVideo) return ExifInfo()
        return try {
            openOriginal(context, item.uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val camera = when {
                    model.isEmpty() -> make.ifEmpty { null }
                    make.isNotEmpty() && !model.startsWith(make, ignoreCase = true) ->
                        "${make.replaceFirstChar { it.uppercase() }} $model"
                    else -> model
                }
                val parts = buildList {
                    exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let {
                        add(String.format(Locale.US, "f/%.1f", it))
                    }
                    exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }?.let {
                        add(if (it >= 1) String.format(Locale.US, "%.1fs", it) else "1/${(1 / it).toInt()}s")
                    }
                    exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 }?.let {
                        add("ISO $it")
                    }
                    exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let {
                        add(String.format(Locale.US, "%.1fmm", it))
                    }
                }
                val loc = exif.latLong?.let { if (it[0] == 0.0 && it[1] == 0.0) null else LatLng(it[0], it[1]) }
                ExifInfo(camera, parts.joinToString("  ·  ").ifEmpty { null }, loc)
            } ?: ExifInfo()
        } catch (e: Exception) {
            ExifInfo()
        }
    }

    private val placeCache = HashMap<String, String?>()

    @Suppress("DEPRECATION")
    fun placeName(context: Context, loc: LatLng): String? {
        val key = loc.cellKey
        synchronized(placeCache) { if (placeCache.containsKey(key)) return placeCache[key] }
        val name = try {
            Geocoder(context, Locale.getDefault()).getFromLocation(loc.lat, loc.lng, 1)?.firstOrNull()?.let { a ->
                listOfNotNull(a.locality ?: a.subAdminArea, a.adminArea, a.countryName)
                    .distinct().take(2).joinToString(", ").ifEmpty { null }
            }
        } catch (e: Exception) {
            null
        }
        synchronized(placeCache) { placeCache[key] = name }
        return name
    }

    // ---------- Share without location ----------

    /** Copies items into the app cache with GPS and other personal EXIF removed. */
    fun cleanCopies(context: Context, items: List<MediaItem>): List<Uri> {
        val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val authority = "${context.packageName}.files"
        return items.mapNotNull { item ->
            try {
                val isJpeg = item.mimeType == "image/jpeg"
                if (!item.isVideo && !isJpeg) {
                    // Re-encode other image types (HEIC, PNG…) to JPEG, which drops all metadata.
                    val bmp = context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) }
                        ?: return@mapNotNull null
                    val out = File(dir, item.name.substringBeforeLast('.') + ".jpg")
                    out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    return@mapNotNull FileProvider.getUriForFile(context, authority, out)
                }
                val out = File(dir, item.name)
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                } ?: return@mapNotNull null
                if (isJpeg) {
                    val exif = ExifInterface(out.absolutePath)
                    listOf(
                        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
                        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
                        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_SPEED,
                        ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                        ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_ARTIST, ExifInterface.TAG_CAMERA_OWNER_NAME,
                        ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_LENS_SERIAL_NUMBER,
                    ).forEach { exif.setAttribute(it, null) }
                    exif.saveAttributes()
                }
                FileProvider.getUriForFile(context, authority, out)
            } catch (e: Exception) {
                Log.w(TAG, "clean copy failed", e)
                null
            }
        }
    }

    // ---------- Motion photos ----------

    /**
     * Motion photos (Moto, Pixel, Samsung) are a JPEG with a short MP4 appended.
     * Returns the extracted video, or null if the photo has none.
     */
    fun extractMotionVideo(context: Context, item: MediaItem): File? {
        if (item.isVideo || !(item.mimeType == "image/jpeg" || item.mimeType == "image/heic")) return null
        if (item.size > 60L * 1024 * 1024) return null
        val out = File(context.cacheDir, "motion/${item.id}_${item.dateModified}.mp4")
        if (out.exists() && out.length() > 0) return out
        val bytes = try {
            context.contentResolver.openInputStream(item.uri)?.use { it.readBytes() } ?: return null
        } catch (e: Exception) {
            return null
        }
        val headLen = minOf(bytes.size, 256 * 1024)
        val head = String(bytes, 0, headLen, Charsets.ISO_8859_1)
        if (!head.contains("MotionPhoto") && !head.contains("MicroVideo")) return null

        var start = -1
        Regex("MicroVideoOffset=\"(\\d+)\"").find(head)?.groupValues?.get(1)?.toIntOrNull()?.let {
            if (it in 1 until bytes.size) start = bytes.size - it
        }
        if (start < 0) {
            Regex("Semantic=\"MotionPhoto\"[^>]*?Length=\"(\\d+)\"").find(head)?.groupValues?.get(1)?.toIntOrNull()?.let {
                if (it in 1 until bytes.size) start = bytes.size - it
            }
        }
        if (start < 0) start = findMp4Start(bytes)
        if (start <= 0 || start >= bytes.size - 16) return null
        return try {
            out.parentFile?.mkdirs()
            out.outputStream().use { it.write(bytes, start, bytes.size - start) }
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun findMp4Start(bytes: ByteArray): Int {
        // Look for an "ftyp" box in the second half of the file.
        val f = 'f'.code.toByte(); val t = 't'.code.toByte(); val y = 'y'.code.toByte(); val p = 'p'.code.toByte()
        var i = bytes.size / 4
        while (i < bytes.size - 8) {
            if (bytes[i] == f && bytes[i + 1] == t && bytes[i + 2] == y && bytes[i + 3] == p && i >= 4) {
                val size = ((bytes[i - 4].toInt() and 0xff) shl 24) or ((bytes[i - 3].toInt() and 0xff) shl 16) or
                    ((bytes[i - 2].toInt() and 0xff) shl 8) or (bytes[i - 1].toInt() and 0xff)
                if (size in 8..64) return i - 4
            }
            i++
        }
        return -1
    }

    // ---------- Locked folder ----------

    fun vaultDir(context: Context): File = File(context.filesDir, "vault").apply { mkdirs() }

    fun listVault(context: Context): List<VaultItem> {
        val dir = vaultDir(context)
        return dir.listFiles { f -> f.name.endsWith(".meta") }.orEmpty().mapNotNull { meta ->
            runCatching {
                val lines = meta.readLines()
                val id = meta.name.removeSuffix(".meta")
                val file = File(dir, "$id.bin")
                if (!file.exists()) return@runCatching null
                VaultItem(
                    id = id,
                    file = file,
                    name = lines.getOrElse(0) { "file" },
                    mimeType = lines.getOrElse(1) { "image/jpeg" },
                    relativePath = lines.getOrElse(2) { "Pictures/" },
                    dateTaken = lines.getOrElse(3) { "0" }.toLongOrNull() ?: 0L,
                    size = file.length(),
                )
            }.getOrNull()
        }.sortedByDescending { it.dateTaken }
    }

    /** Copies items into the locked folder. Returns the vault ids created. */
    fun copyIntoVault(context: Context, items: List<MediaItem>): List<String> {
        val dir = vaultDir(context)
        val ids = ArrayList<String>()
        for (item in items) {
            val id = UUID.randomUUID().toString()
            val file = File(dir, "$id.bin")
            val ok = try {
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    file.outputStream().use { input.copyTo(it) }
                } != null
            } catch (e: Exception) {
                false
            }
            if (ok) {
                File(dir, "$id.meta").writeText(
                    listOf(item.name, item.mimeType, item.relativePath, item.dateTaken.toString()).joinToString("\n")
                )
                ids += id
            } else {
                file.delete()
            }
        }
        return ids
    }

    fun deleteFromVault(context: Context, ids: Collection<String>) {
        val dir = vaultDir(context)
        ids.forEach {
            File(dir, "$it.bin").delete()
            File(dir, "$it.meta").delete()
        }
    }

    fun restoreFromVault(context: Context, item: VaultItem): Boolean {
        val uri = saveFile(context, item.file, item.name, item.mimeType, item.relativePath)
            ?: saveFile(context, item.file, item.name, item.mimeType, "Pictures/Restored/")
        if (uri != null) deleteFromVault(context, listOf(item.id))
        return uri != null
    }
}
