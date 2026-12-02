package com.vyshnav.gallery.data

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val isVideo: Boolean,
    /** Epoch millis. Falls back to modified/added time when the file has no capture date. */
    val dateTaken: Long,
    /** Epoch millis. */
    val dateModified: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    /** Millis, videos only. */
    val duration: Long,
    val bucketId: Long,
    val bucketName: String,
    val relativePath: String,
    val isFavorite: Boolean,
    /** Epoch millis when a trashed item is purged, 0 otherwise. */
    val dateExpires: Long,
)

@Immutable
data class Album(
    val id: Long,
    val name: String,
    val cover: MediaItem,
    val count: Int,
    val latest: Long,
    val relativePath: String = cover.relativePath,
    val totalSize: Long = 0L,
    val pinned: Boolean = false,
    val excluded: Boolean = false,
)

/** A file kept in the app's private, fingerprint-locked folder. */
@Immutable
data class VaultItem(
    val id: String,
    val file: java.io.File,
    val name: String,
    val mimeType: String,
    val relativePath: String,
    val dateTaken: Long,
    val size: Long,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
}

@Immutable
data class LatLng(val lat: Double, val lng: Double) {
    /** ~11 km grid cell used to group photos into places. */
    val cellKey: String get() = String.format(java.util.Locale.US, "%.1f,%.1f", lat, lng)
}

/** Results of the on-device library scan. */
@Immutable
data class LibraryInsights(
    val colorOf: Map<Long, String> = emptyMap(),
    val blurry: Set<Long> = emptySet(),
    val location: Map<Long, LatLng> = emptyMap(),
    val duplicateGroups: List<List<Long>> = emptyList(),
    val similarGroups: List<List<Long>> = emptyList(),
    val scanned: Int = 0,
    val total: Int = 0,
    val scanning: Boolean = false,
)

enum class SortField(val label: String) {
    DATE_TAKEN("Date taken"),
    DATE_MODIFIED("Date modified"),
    NAME("Name"),
    SIZE("Size"),
}

enum class MediaFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
}

enum class AlbumSort(val label: String) {
    RECENT("Most recent"),
    NAME("Name"),
    COUNT("Most items"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class PermissionState { UNKNOWN, DENIED, PARTIAL, FULL }

/** What a grid or viewer is showing. Encoded into navigation routes as a plain string. */
sealed interface Source {
    data object All : Source
    data object Favorites : Source
    data object Videos : Source
    data object Trash : Source
    data class Bucket(val id: Long) : Source
    data class Search(val query: String) : Source
    data object Selection : Source
    data class OnThisDay(val year: Int) : Source
    data object Blurry : Source
    data object OldScreenshots : Source
    data object LargeVideos : Source
    data object Largest : Source
    data class Place(val key: String) : Source

    fun encode(): String = when (this) {
        All -> "all"
        Favorites -> "fav"
        Videos -> "videos"
        Trash -> "trash"
        is Bucket -> "album:$id"
        is Search -> "search:$query"
        Selection -> "sel"
        is OnThisDay -> "otd:$year"
        Blurry -> "blurry"
        OldScreenshots -> "oldshots"
        LargeVideos -> "bigvideos"
        Largest -> "largest"
        is Place -> "place:$key"
    }

    companion object {
        fun decode(value: String): Source = when {
            value == "fav" -> Favorites
            value == "videos" -> Videos
            value == "trash" -> Trash
            value.startsWith("album:") -> Bucket(value.removePrefix("album:").toLongOrNull() ?: -1L)
            value.startsWith("search:") -> Search(value.removePrefix("search:"))
            value == "sel" -> Selection
            value.startsWith("otd:") -> OnThisDay(value.removePrefix("otd:").toIntOrNull() ?: 0)
            value == "blurry" -> Blurry
            value == "oldshots" -> OldScreenshots
            value == "bigvideos" -> LargeVideos
            value == "largest" -> Largest
            value.startsWith("place:") -> Place(value.removePrefix("place:"))
            else -> All
        }
    }
}
