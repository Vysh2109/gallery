package com.vyshnav.gallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Per-photo facts computed on the device from its thumbnail and EXIF. */
data class IndexEntry(
    val version: Long,
    val dhash: Long,
    val sharpness: Float,
    val color: String,
    val lat: Double,
    val lng: Double,
) {
    val location: LatLng? get() = if (lat.isNaN() || lng.isNaN()) null else LatLng(lat, lng)
}

/**
 * Background scan of the library used for duplicates, similar shots, blurry photos,
 * color search and places. Results are cached on disk so it only scans new photos.
 */
class LibraryIndex(private val context: Context) {

    private val file = File(context.filesDir, "library_index_v1.tsv")
    private val entries = HashMap<Long, IndexEntry>()
    private var loaded = false

    @Synchronized
    fun snapshot(): Map<Long, IndexEntry> = HashMap(entries)

    private suspend fun load() = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        loaded = true
        if (!file.exists()) return@withContext
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 7) {
                    val id = p[0].toLongOrNull() ?: return@forEachLine
                    synchronized(this@LibraryIndex) {
                        entries[id] = IndexEntry(
                            version = p[1].toLongOrNull() ?: 0L,
                            dhash = p[2].toLongOrNull() ?: 0L,
                            sharpness = p[3].toFloatOrNull() ?: 0f,
                            color = p[4],
                            lat = p[5].toDoubleOrNull() ?: Double.NaN,
                            lng = p[6].toDoubleOrNull() ?: Double.NaN,
                        )
                    }
                }
            }
        }
    }

    private fun save() {
        val copy = snapshot()
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                copy.forEach { (id, e) ->
                    w.write("$id\t${e.version}\t${e.dhash}\t${e.sharpness}\t${e.color}\t${e.lat}\t${e.lng}\n")
                }
            }
            tmp.renameTo(file)
        }
    }

    /** Indexes photos that are new or changed. [onProgress] is called with (done, total). */
    suspend fun scan(items: List<MediaItem>, onProgress: (Int, Int) -> Unit) = withContext(Dispatchers.IO) {
        load()
        val photos = items.filter { !it.isVideo }
        val alive = photos.mapTo(HashSet()) { it.id }
        synchronized(this@LibraryIndex) { entries.keys.retainAll(alive) }
        val todo = photos.filter { entries[it.id]?.version != it.dateModified }
        val total = photos.size
        var done = total - todo.size
        onProgress(done, total)
        for ((n, item) in todo.withIndex()) {
            ensureActive()
            val entry = analyze(item)
            if (entry != null) synchronized(this@LibraryIndex) { entries[item.id] = entry }
            done++
            if (n % 25 == 0) onProgress(done, total)
            if (n % 300 == 299) save()
        }
        save()
        onProgress(total, total)
    }

    private fun analyze(item: MediaItem): IndexEntry? {
        val thumb = try {
            context.contentResolver.loadThumbnail(item.uri, Size(256, 256), null)
        } catch (e: Exception) {
            return null
        }
        val bmp = if (thumb.config == Bitmap.Config.HARDWARE) thumb.copy(Bitmap.Config.ARGB_8888, false) else thumb
        val dhash = dHash(bmp)
        val sharp = sharpness(bmp)
        val color = dominantColor(bmp)
        val loc = MediaOps.readLocation(context, item.uri)
        return IndexEntry(item.dateModified, dhash, sharp, color, loc?.lat ?: Double.NaN, loc?.lng ?: Double.NaN)
    }

    private fun gray(c: Int): Int = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    /** 64-bit difference hash: robust to resizing and recompression. */
    private fun dHash(bmp: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                if (gray(small.getPixel(x, y)) < gray(small.getPixel(x + 1, y))) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    /** Variance of the Laplacian on a 160px grayscale copy. Low = blurry. */
    private fun sharpness(bmp: Bitmap): Float {
        val scale = 160f / maxOf(bmp.width, bmp.height)
        val w = maxOf(8, (bmp.width * scale).toInt())
        val h = maxOf(8, (bmp.height * scale).toInt())
        val small = Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val g = IntArray(px.size) { gray(px[it]) }
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val lap = (g[i - 1] + g[i + 1] + g[i - w] + g[i + w] - 4 * g[i]).toDouble()
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        if (n == 0) return 0f
        val mean = sum / n
        return (sumSq / n - mean * mean).toFloat()
    }

    private fun dominantColor(bmp: Bitmap): String {
        val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val hsv = FloatArray(3)
        val bins = FloatArray(COLOR_NAMES.size)
        var colorful = 0f
        var valueSum = 0f
        val total = 24 * 24
        for (y in 0 until 24) for (x in 0 until 24) {
            Color.colorToHSV(small.getPixel(x, y), hsv)
            valueSum += hsv[2]
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            val weight = hsv[1] * hsv[2]
            colorful += 1f
            val name = hueName(hsv[0], hsv[1], hsv[2])
            bins[COLOR_NAMES.indexOf(name)] += weight
        }
        if (colorful / total < 0.15f) {
            val v = valueSum / total
            return when {
                v < 0.25f -> "black"
                v > 0.8f -> "white"
                else -> "gray"
            }
        }
        return COLOR_NAMES[bins.indices.maxBy { bins[it] }]
    }

    private fun hueName(h: Float, s: Float, v: Float): String = when {
        h < 15 || h >= 345 -> "red"
        h < 40 -> if (v < 0.55f) "brown" else "orange"
        h < 65 -> "yellow"
        h < 160 -> "green"
        h < 195 -> "teal"
        h < 255 -> "blue"
        h < 290 -> "purple"
        else -> if (s < 0.5f) "pink" else "pink"
    }

    companion object {
        val COLOR_NAMES = listOf("red", "orange", "brown", "yellow", "green", "teal", "blue", "purple", "pink")
        val ALL_COLORS = COLOR_NAMES + listOf("black", "white", "gray")
        const val BLUR_THRESHOLD = 60f

        fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

        /** Builds insights from the raw index for the current library. */
        fun insights(items: List<MediaItem>, index: Map<Long, IndexEntry>, scanned: Int, total: Int, scanning: Boolean): LibraryInsights {
            val colorOf = HashMap<Long, String>(index.size * 2)
            val blurry = HashSet<Long>()
            val location = HashMap<Long, LatLng>()
            val photos = items.filter { !it.isVideo && index.containsKey(it.id) }
            for (p in photos) {
                val e = index[p.id] ?: continue
                colorOf[p.id] = e.color
                if (e.sharpness in 0.01f..BLUR_THRESHOLD) blurry += p.id
                e.location?.let { location[p.id] = it }
            }

            // Exact duplicates: same size and same visual hash.
            val dupGroups = photos.groupBy { it.size to index[it.id]!!.dhash }
                .values.filter { it.size > 1 }
                .map { g -> g.sortedByDescending { it.dateModified }.map { it.id } }
            val inDup = dupGroups.flatten().toHashSet()

            // Similar shots: taken within 90 seconds and nearly the same picture.
            val byTime = photos.filter { it.id !in inDup }.sortedBy { it.dateTaken }
            val similar = ArrayList<List<Long>>()
            var current = ArrayList<MediaItem>()
            for (p in byTime) {
                val last = current.lastOrNull()
                if (last != null && p.dateTaken - last.dateTaken <= 90_000 &&
                    hamming(index[p.id]!!.dhash, index[last.id]!!.dhash) <= 10
                ) {
                    current.add(p)
                } else {
                    if (current.size > 1) similar.add(current.map { it.id })
                    current = arrayListOf(p)
                }
            }
            if (current.size > 1) similar.add(current.map { it.id })
            // Best shot first: sharpest.
            val sortedSimilar = similar.map { g -> g.sortedByDescending { index[it]?.sharpness ?: 0f } }

            return LibraryInsights(colorOf, blurry, location, dupGroups, sortedSimilar, scanned, total, scanning)
        }
    }
}
