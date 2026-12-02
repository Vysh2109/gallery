package com.vyshnav.gallery

import android.app.Application
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vyshnav.gallery.data.Album
import com.vyshnav.gallery.data.AlbumSort
import com.vyshnav.gallery.data.LibraryIndex
import com.vyshnav.gallery.data.LibraryInsights
import com.vyshnav.gallery.data.MediaFilter
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.MediaOps
import com.vyshnav.gallery.data.MediaRepository
import com.vyshnav.gallery.data.PermissionState
import com.vyshnav.gallery.data.Prefs
import com.vyshnav.gallery.data.SortField
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.data.ThemeMode
import com.vyshnav.gallery.data.VaultItem
import com.vyshnav.gallery.ui.GridEntry
import com.vyshnav.gallery.util.SearchQuery
import com.vyshnav.gallery.util.toLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

fun MediaItem.isScreenshot(): Boolean =
    bucketName.contains("screenshot", ignoreCase = true) || relativePath.contains("Screenshots", ignoreCase = true)

data class GalleryState(
    val permission: PermissionState = PermissionState.UNKNOWN,
    val loading: Boolean = true,
    val media: List<MediaItem> = emptyList(),
    val trash: List<MediaItem> = emptyList(),
    val albums: List<Album> = emptyList(),
    val sortField: SortField = SortField.DATE_TAKEN,
    val ascending: Boolean = false,
    val filter: MediaFilter = MediaFilter.ALL,
    val columns: Int = 4,
    val albumSort: AlbumSort = AlbumSort.RECENT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pinnedAlbums: Set<Long> = emptySet(),
    val excludedAlbums: Set<Long> = emptySet(),
    val insights: LibraryInsights = LibraryInsights(),
    val customIds: List<Long> = emptyList(),
    val vault: List<VaultItem> = emptyList(),
    val vaultUnlocked: Boolean = false,
    val swipeReviewed: Set<Long> = emptySet(),
) {
    fun itemsFor(source: Source): List<MediaItem> = when (source) {
        Source.All -> {
            val visible = if (excludedAlbums.isEmpty()) media else media.filter { it.bucketId !in excludedAlbums }
            when (filter) {
                MediaFilter.ALL -> visible
                MediaFilter.PHOTOS -> visible.filter { !it.isVideo }
                MediaFilter.VIDEOS -> visible.filter { it.isVideo }
            }
        }
        Source.Favorites -> media.filter { it.isFavorite }
        Source.Videos -> media.filter { it.isVideo }
        Source.Trash -> trash
        is Source.Bucket -> media.filter { it.bucketId == source.id }
        is Source.Search -> SearchQuery.parse(source.query)?.let { q -> media.filter { q.matches(it, insights) } } ?: emptyList()
        Source.Selection -> {
            val byId = media.associateBy { it.id }
            customIds.mapNotNull { byId[it] }
        }
        is Source.OnThisDay -> {
            val today = LocalDate.now(ZoneId.systemDefault())
            media.filter {
                val d = toLocalDate(it.dateTaken)
                d.monthValue == today.monthValue && d.dayOfMonth == today.dayOfMonth &&
                    d.year < today.year && (source.year == 0 || d.year == source.year)
            }
        }
        Source.Blurry -> media.filter { it.id in insights.blurry }
        Source.OldScreenshots -> {
            val cutoff = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            media.filter { it.isScreenshot() && it.dateTaken < cutoff }
        }
        Source.LargeVideos -> media.filter { it.isVideo && it.size >= 50L * 1024 * 1024 }
        Source.Largest -> media.sortedByDescending { it.size }.take(200)
        is Source.Place -> media.filter { insights.location[it.id]?.cellKey == source.key }
    }

    fun albumName(id: Long): String = albums.firstOrNull { it.id == id }?.name ?: "Album"
    fun itemById(id: Long): MediaItem? = media.firstOrNull { it.id == id } ?: trash.firstOrNull { it.id == id }
}

class GalleryViewModel(private val app: Application) : AndroidViewModel(app) {

    private val repo = MediaRepository(app)
    private val prefs = Prefs(app)
    private val index = LibraryIndex(app)

    private val _state = MutableStateFlow(
        GalleryState(
            sortField = prefs.sortField,
            ascending = prefs.ascending,
            filter = prefs.filter,
            columns = prefs.columns,
            albumSort = prefs.albumSort,
            themeMode = prefs.themeMode,
            dynamicColor = prefs.dynamicColor,
            pinnedAlbums = prefs.pinnedAlbums,
            excludedAlbums = prefs.excludedAlbums,
            swipeReviewed = prefs.swipeReviewed,
        )
    )
    val state: StateFlow<GalleryState> = _state.asStateFlow()

    /** Last computed grid entries per source, so screens never flash empty while recomputing. */
    val entryCache = HashMap<String, List<GridEntry>>()

    /** Set by the viewer so the grid can scroll to the photo you were just looking at. */
    var lastViewedId: Long? = null

    private var raw: List<MediaItem> = emptyList()
    private var rawTrash: List<MediaItem> = emptyList()
    private var loadedOnce = false
    private var loadJob: Job? = null
    private var publishJob: Job? = null
    private var reloadJob: Job? = null
    private var scanJob: Job? = null
    private var observer: ContentObserver? = null

    fun onResume() {
        val p = repo.permissionState()
        val previous = _state.value.permission
        if (p != previous) _state.update { it.copy(permission = p) }
        if (p == PermissionState.FULL || p == PermissionState.PARTIAL) {
            if (observer == null) observer = repo.registerObserver { scheduleReload() }
            if (!loadedOnce || p != previous) refresh()
        } else {
            _state.update { it.copy(loading = false) }
        }
        refreshVault()
    }

    fun onPermissionResult() {
        onResume()
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val (media, trash) = withContext(Dispatchers.IO) {
                repo.query(trashed = false) to repo.query(trashed = true)
            }
            val unchanged = loadedOnce && media == raw && trash == rawTrash
            loadedOnce = true
            if (unchanged) return@launch
            raw = media
            rawTrash = trash
            publish()
            startScan()
        }
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(350)
            refresh()
        }
    }

    private fun publish() {
        publishJob?.cancel()
        val s = _state.value
        val media = raw
        val trash = rawTrash
        publishJob = viewModelScope.launch {
            val (sortedMedia, sortedTrash, albums) = withContext(Dispatchers.Default) {
                Triple(
                    sortItems(media, s.sortField, s.ascending),
                    sortItems(trash, s.sortField, s.ascending),
                    buildAlbums(media, s.albumSort, s.pinnedAlbums, s.excludedAlbums),
                )
            }
            _state.update {
                it.copy(loading = false, media = sortedMedia, trash = sortedTrash, albums = albums)
            }
        }
    }

    // ---------- Library scan ----------

    private fun startScan() {
        scanJob?.cancel()
        val items = raw
        scanJob = viewModelScope.launch {
            // Show cached results right away.
            publishInsights(items, scanning = true, scanned = 0, total = items.count { !it.isVideo })
            var lastPublished = 0L
            index.scan(items) { done, total ->
                val now = System.currentTimeMillis()
                if (now - lastPublished > 1500 || done == total) {
                    lastPublished = now
                    _state.update { it.copy(insights = it.insights.copy(scanned = done, total = total, scanning = done < total)) }
                }
            }
            val total = items.count { !it.isVideo }
            publishInsights(items, scanning = false, scanned = total, total = total)
        }
    }

    private suspend fun publishInsights(items: List<MediaItem>, scanning: Boolean, scanned: Int, total: Int) {
        val insights = withContext(Dispatchers.Default) {
            LibraryIndex.insights(items, index.snapshot(), scanned, total, scanning)
        }
        _state.update { it.copy(insights = insights) }
    }

    // ---------- Settings ----------

    fun setSort(field: SortField) {
        if (field == _state.value.sortField) return
        prefs.sortField = field
        _state.update { it.copy(sortField = field) }
        publish()
    }

    fun setAscending(ascending: Boolean) {
        if (ascending == _state.value.ascending) return
        prefs.ascending = ascending
        _state.update { it.copy(ascending = ascending) }
        publish()
    }

    fun setFilter(filter: MediaFilter) {
        prefs.filter = filter
        _state.update { it.copy(filter = filter) }
    }

    fun setColumns(columns: Int) {
        val c = columns.coerceIn(2, 6)
        if (c == _state.value.columns) return
        prefs.columns = c
        _state.update { it.copy(columns = c) }
    }

    fun setAlbumSort(sort: AlbumSort) {
        prefs.albumSort = sort
        _state.update { it.copy(albumSort = sort) }
        publish()
    }

    fun setTheme(mode: ThemeMode) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.dynamicColor = enabled
        _state.update { it.copy(dynamicColor = enabled) }
    }

    fun togglePinned(albumId: Long) {
        val set = _state.value.pinnedAlbums.toMutableSet()
        if (!set.add(albumId)) set.remove(albumId)
        prefs.pinnedAlbums = set
        _state.update { it.copy(pinnedAlbums = set) }
        publish()
    }

    fun toggleExcluded(albumId: Long) {
        val set = _state.value.excludedAlbums.toMutableSet()
        if (!set.add(albumId)) set.remove(albumId)
        prefs.excludedAlbums = set
        _state.update { it.copy(excludedAlbums = set) }
        publish()
    }

    fun setCustomIds(ids: List<Long>) {
        _state.update { it.copy(customIds = ids) }
    }

    fun markSwipeReviewed(ids: Collection<Long>) {
        val set = _state.value.swipeReviewed + ids
        prefs.swipeReviewed = set
        _state.update { it.copy(swipeReviewed = set) }
    }

    fun resetSwipeReviewed() {
        prefs.swipeReviewed = emptySet()
        _state.update { it.copy(swipeReviewed = emptySet()) }
    }

    // ---------- System requests ----------

    fun trashRequest(uris: List<Uri>, trash: Boolean): IntentSender = repo.trashRequest(uris, trash)
    fun deleteRequest(uris: List<Uri>): IntentSender = repo.deleteRequest(uris)
    fun favoriteRequest(uris: List<Uri>, favorite: Boolean): IntentSender = repo.favoriteRequest(uris, favorite)
    fun writeRequest(uris: List<Uri>): IntentSender = MediaOps.writeRequest(app, uris)

    // ---------- File operations (run after any needed write permission is granted) ----------

    private fun io(onDone: (String) -> Unit, block: suspend () -> String) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) { block() }
            onDone(msg)
            refresh()
        }
    }

    fun copyTo(items: List<MediaItem>, relativePath: String, onDone: (String) -> Unit) = io(onDone) {
        val ok = items.count { MediaOps.copyTo(app, it, relativePath) }
        if (ok == items.size) "Copied ${plural(ok)}" else "Copied $ok of ${items.size}"
    }

    fun moveTo(items: List<MediaItem>, relativePath: String, onDone: (String) -> Unit) = io(onDone) {
        val ok = items.count { MediaOps.moveTo(app, it, relativePath) }
        if (ok == items.size) "Moved ${plural(ok)}" else "Moved $ok of ${items.size}"
    }

    fun rename(item: MediaItem, newName: String, onDone: (String) -> Unit) = io(onDone) {
        if (MediaOps.rename(app, item, newName)) "Renamed" else "Couldn't rename"
    }

    // ---------- Locked folder ----------

    fun refreshVault() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { MediaOps.listVault(app) }
            _state.update { it.copy(vault = list) }
        }
    }

    fun setVaultUnlocked(unlocked: Boolean) {
        _state.update { it.copy(vaultUnlocked = unlocked) }
    }

    /** Copies items into the locked folder; the caller then deletes the originals. */
    fun copyIntoVault(items: List<MediaItem>, onCopied: (List<String>) -> Unit) {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) { MediaOps.copyIntoVault(app, items) }
            onCopied(ids)
        }
    }

    fun finishVaultMove(ids: List<String>, originalsDeleted: Boolean) {
        viewModelScope.launch {
            if (!originalsDeleted) withContext(Dispatchers.IO) { MediaOps.deleteFromVault(app, ids) }
            refreshVault()
            refresh()
        }
    }

    fun restoreFromVault(items: List<VaultItem>, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { items.count { MediaOps.restoreFromVault(app, it) } }
            refreshVault()
            refresh()
            onDone("Moved ${plural(ok)} back to your library")
        }
    }

    fun deleteFromVault(items: List<VaultItem>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { MediaOps.deleteFromVault(app, items.map { it.id }) }
            refreshVault()
        }
    }

    override fun onCleared() {
        observer?.let { repo.unregister(it) }
        observer = null
    }
}

fun plural(n: Int) = if (n == 1) "1 item" else "$n items"

fun sortItems(items: List<MediaItem>, field: SortField, ascending: Boolean): List<MediaItem> {
    val base: Comparator<MediaItem> = when (field) {
        SortField.DATE_TAKEN -> compareBy<MediaItem> { it.dateTaken }
        SortField.DATE_MODIFIED -> compareBy<MediaItem> { it.dateModified }
        SortField.NAME -> Comparator<MediaItem> { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
        SortField.SIZE -> compareBy<MediaItem> { it.size }
    }
    val withTieBreak: Comparator<MediaItem> = base.thenBy { it.id }
    return items.sortedWith(if (ascending) withTieBreak else withTieBreak.reversed())
}

fun buildAlbums(
    items: List<MediaItem>,
    sort: AlbumSort,
    pinned: Set<Long> = emptySet(),
    excluded: Set<Long> = emptySet(),
): List<Album> {
    val groups = LinkedHashMap<Long, MutableList<MediaItem>>()
    for (item in items) groups.getOrPut(item.bucketId) { ArrayList() }.add(item)
    val albums = groups.map { (id, list) ->
        val cover = list.maxBy { it.dateTaken }
        Album(
            id = id,
            name = list.first().bucketName,
            cover = cover,
            count = list.size,
            latest = cover.dateTaken,
            relativePath = cover.relativePath,
            totalSize = list.sumOf { it.size },
            pinned = id in pinned,
            excluded = id in excluded,
        )
    }
    val sorted = when (sort) {
        AlbumSort.RECENT -> albums.sortedByDescending { it.latest }
        AlbumSort.NAME -> albums.sortedBy { it.name.lowercase() }
        AlbumSort.COUNT -> albums.sortedByDescending { it.count }
    }
    // Pinned albums first, then the camera roll, then the rest.
    return sorted.sortedWith(
        compareBy<Album>({ !it.pinned }, { !it.name.equals("Camera", ignoreCase = true) })
    )
}
