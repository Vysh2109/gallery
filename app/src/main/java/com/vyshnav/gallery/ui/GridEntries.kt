package com.vyshnav.gallery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.SortField
import com.vyshnav.gallery.util.dayLabel
import com.vyshnav.gallery.util.formatSize
import com.vyshnav.gallery.util.monthYear
import com.vyshnav.gallery.util.toLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

@Immutable
sealed interface GridEntry {
    val key: Any

    @Immutable
    data class Header(
        val label: String,
        val time: Long,
        val ids: List<Long>,
        override val key: Any,
    ) : GridEntry

    @Immutable
    data class Media(val item: MediaItem) : GridEntry {
        override val key: Any get() = item.id
    }
}

private fun isDateSort(sort: SortField) = sort == SortField.DATE_TAKEN || sort == SortField.DATE_MODIFIED

/** Flattens a sorted list into grid entries, adding a day header whenever the date changes. */
fun buildEntries(items: List<MediaItem>, sort: SortField): List<GridEntry> {
    if (!isDateSort(sort)) return items.map { GridEntry.Media(it) }
    val today = LocalDate.now(ZoneId.systemDefault())
    val out = ArrayList<GridEntry>(items.size + items.size / 6 + 1)
    var currentDay: LocalDate? = null
    var headerIndex = -1
    var ids = ArrayList<Long>()

    fun closeHeader() {
        if (headerIndex >= 0) {
            out[headerIndex] = (out[headerIndex] as GridEntry.Header).copy(ids = ids)
        }
    }

    for (item in items) {
        val time = if (sort == SortField.DATE_TAKEN) item.dateTaken else item.dateModified
        val day = toLocalDate(time)
        if (day != currentDay) {
            closeHeader()
            ids = ArrayList()
            currentDay = day
            headerIndex = out.size
            out.add(GridEntry.Header(dayLabel(day, today), time, emptyList(), "h_${day}_$headerIndex"))
        }
        ids.add(item.id)
        out.add(GridEntry.Media(item))
    }
    closeHeader()
    return out
}

/** Text shown in the fast-scroll bubble. */
fun scrollLabel(entry: GridEntry, sort: SortField): String = when (entry) {
    is GridEntry.Header -> monthYear(entry.time)
    is GridEntry.Media -> when (sort) {
        SortField.DATE_TAKEN -> monthYear(entry.item.dateTaken)
        SortField.DATE_MODIFIED -> monthYear(entry.item.dateModified)
        SortField.NAME -> entry.item.name.firstOrNull()?.uppercaseChar()?.toString() ?: "#"
        SortField.SIZE -> formatSize(entry.item.size)
    }
}

/**
 * Builds grid entries. Small lists are built inline; big ones off the main thread, starting
 * from the last cached result so the grid never blinks empty.
 */
@Composable
fun rememberGridEntries(
    vm: GalleryViewModel,
    cacheKey: String,
    items: List<MediaItem>,
    sort: SortField,
): List<GridEntry> {
    val cacheable = !cacheKey.startsWith("search:")
    if (items.size < 3000) {
        val entries = remember(items, sort) { buildEntries(items, sort) }
        if (cacheable) SideEffect { vm.entryCache[cacheKey] = entries }
        return entries
    }
    val initial = (if (cacheable) vm.entryCache[cacheKey] else null) ?: emptyList()
    val produced by produceState(initialValue = initial, items, sort) {
        val entries = withContext(Dispatchers.Default) { buildEntries(items, sort) }
        value = entries
        if (cacheable) vm.entryCache[cacheKey] = entries
    }
    return produced
}
