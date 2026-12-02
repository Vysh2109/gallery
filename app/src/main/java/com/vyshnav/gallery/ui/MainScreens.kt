@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.net.Uri
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.ui.graphics.Brush
import com.vyshnav.gallery.plural
import com.vyshnav.gallery.util.toLocalDate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.Album
import com.vyshnav.gallery.data.AlbumSort
import com.vyshnav.gallery.data.MediaFilter
import com.vyshnav.gallery.data.PermissionState
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.util.MediaActions
import kotlinx.coroutines.launch

fun viewerRoute(source: Source, id: Long, slideshow: Boolean = false) =
    "viewer/${Uri.encode(source.encode())}/$id?slide=$slideshow"

fun NavController.openSlideshow(vm: GalleryViewModel, ids: List<Long>) {
    if (ids.isEmpty()) return
    vm.setCustomIds(ids)
    navigate(viewerRoute(Source.Selection, ids.first(), slideshow = true))
}
fun collectionRoute(source: Source) = "collection/${Uri.encode(source.encode())}"

/** Pops only if there is somewhere to go back to, so fast double taps never blank the app. */
fun NavController.safePop() {
    if (previousBackStackEntry != null) popBackStack()
}

@Composable
fun MainScreen(
    vm: GalleryViewModel,
    state: GalleryState,
    nav: NavController,
    onRequestAccess: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val photosGrid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    BackHandler(enabled = tab != 0) { tab = 0 }

    val bottomBar: @Composable () -> Unit = {
        NavigationBar {
            NavigationBarItem(
                selected = tab == 0,
                onClick = {
                    if (tab == 0) scope.launch { photosGrid.animateScrollToItem(0) }
                    tab = 0
                },
                icon = { Icon(if (tab == 0) Icons.Filled.Photo else Icons.Outlined.Photo, contentDescription = null) },
                label = { Text("Photos") },
            )
            NavigationBarItem(
                selected = tab == 1,
                onClick = { tab = 1 },
                icon = {
                    Icon(if (tab == 1) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary, contentDescription = null)
                },
                label = { Text("Collections") },
            )
        }
    }

    androidx.compose.animation.Crossfade(
        targetState = tab,
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "tabs",
    ) { t ->
        when (t) {
            0 -> PhotosTab(vm, state, nav, photosGrid, bottomBar, onRequestAccess)
            else -> CollectionsScreen(vm, state, nav, bottomBar)
        }
    }
}

@Composable
private fun PhotosTab(
    vm: GalleryViewModel,
    state: GalleryState,
    nav: NavController,
    gridState: LazyGridState,
    bottomBar: @Composable () -> Unit,
    onRequestAccess: () -> Unit,
) {
    val context = LocalContext.current
    var showSort by remember { mutableStateOf(false) }
    val memories = remember(state.media) {
        state.itemsFor(Source.OnThisDay(0))
            .groupBy { toLocalDate(it.dateTaken).year }
            .toSortedMap(compareByDescending<Int> { it })
            .map { (year, list) -> year to list }
    }
    val title = when (state.filter) {
        MediaFilter.ALL -> "Photos"
        MediaFilter.PHOTOS -> "Photos only"
        MediaFilter.VIDEOS -> "Videos only"
    }
    MediaBrowser(
        vm = vm,
        state = state,
        source = Source.All,
        title = {
            var bloom by remember { mutableIntStateOf(0) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GalleryLogo(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .bouncyClickable(pressedScale = 0.85f) { bloom++ },
                    replayKey = bloom,
                )
                Spacer(Modifier.width(10.dp))
                Text(title)
            }
        },
        actions = {
            IconButton(onClick = { nav.navigate("search") }) {
                Icon(Icons.Outlined.Search, contentDescription = "Search")
            }
            IconButton(onClick = { showSort = true }) {
                Icon(Icons.Outlined.FilterList, contentDescription = "Sort and view options")
            }
            IconButton(onClick = { nav.navigate("settings") }) {
                Icon(Icons.Outlined.Settings, contentDescription = "Settings")
            }
        },
        onOpen = { nav.navigate(viewerRoute(Source.All, it.id)) },
        bottomBar = bottomBar,
        gridState = gridState,
        onSlideshow = { nav.openSlideshow(vm, it) },
        topContent = if (state.permission == PermissionState.PARTIAL || memories.isNotEmpty()) {
            {
                Column {
                    if (state.permission == PermissionState.PARTIAL) {
                        PartialAccessBanner(
                            onSelectMore = onRequestAccess,
                            onAllowAll = { MediaActions.openAppSettings(context) },
                        )
                    }
                    if (memories.isNotEmpty()) {
                        OnThisDayRow(memories) { year -> nav.navigate(collectionRoute(Source.OnThisDay(year))) }
                    }
                }
            }
        } else null,
    )
    if (showSort) SortSheet(state, vm, showFilter = true, onDismiss = { showSort = false })
}

@Composable
private fun PartialAccessBanner(onSelectMore: () -> Unit, onAllowAll: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
            Text(
                "Gallery can only see the photos you picked",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Allow access to all photos and videos to see everything here.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onSelectMore) { Text("Pick more") }
                TextButton(onClick = onAllowAll) { Text("Allow all") }
            }
        }
    }
}

@Composable
private fun OnThisDayRow(memories: List<Pair<Int, List<com.vyshnav.gallery.data.MediaItem>>>, onOpen: (Int) -> Unit) {
    val thisYear = java.time.LocalDate.now().year
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Text(
            "On this day",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            rowItems(memories, key = { it.first }) { (year, list) ->
                val cover = list.first()
                val ago = thisYear - year
                Box(
                    Modifier
                        .size(width = 128.dp, height = 172.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .bouncyClickable(pressedScale = 0.95f) { onOpen(year) }
                ) {
                    AsyncImage(
                        model = Thumb(cover.uri, cover.isVideo, cover.dateModified),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                    )
                    Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                        Text(
                            if (ago == 1) "1 year ago" else "$ago years ago",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(plural(list.size), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionsScreen(
    vm: GalleryViewModel,
    state: GalleryState,
    nav: NavController,
    bottomBar: @Composable () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    val favoritesCount = remember(state.media) { state.media.count { it.isFavorite } }
    val videosCount = remember(state.media) { state.media.count { it.isVideo } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Collections") },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Outlined.SwapVert, contentDescription = "Sort albums")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            AlbumSort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label) },
                                    onClick = {
                                        vm.setAlbumSort(s)
                                        sortMenu = false
                                    },
                                    trailingIcon = {
                                        if (state.albumSort == s) Icon(Icons.Outlined.Check, contentDescription = null)
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { nav.navigate("settings") }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = bottomBar,
    ) { padding ->
        if (state.loading && state.albums.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "quick", span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        Icons.Outlined.FavoriteBorder, "Favorites", "$favoritesCount",
                        Modifier.weight(1f),
                    ) { nav.navigate(collectionRoute(Source.Favorites)) }
                    QuickTile(
                        Icons.Outlined.Videocam, "Videos", "$videosCount",
                        Modifier.weight(1f),
                    ) { nav.navigate(collectionRoute(Source.Videos)) }
                    QuickTile(
                        Icons.Outlined.DeleteOutline, "Trash", "${state.trash.size}",
                        Modifier.weight(1f),
                    ) { nav.navigate(collectionRoute(Source.Trash)) }
                }
            }
            item(key = "quick2", span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        Icons.Outlined.Lock, "Locked", "${state.vault.size}",
                        Modifier.weight(1f),
                    ) { nav.navigate("vault") }
                    QuickTile(
                        Icons.Outlined.Map, "Places", "${state.insights.location.size}",
                        Modifier.weight(1f),
                    ) { nav.navigate("places") }
                    QuickTile(
                        Icons.Outlined.CleaningServices, "Cleanup",
                        if (state.insights.scanning) "Scanning" else "Tools",
                        Modifier.weight(1f),
                    ) { nav.navigate("cleanup") }
                }
            }
            item(key = "albums_title", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Albums",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(state.albums, key = { it.id }) { album ->
                AlbumCard(
                    album,
                    onPin = { vm.togglePinned(album.id) },
                    onExclude = { vm.toggleExcluded(album.id) },
                ) { nav.navigate(collectionRoute(Source.Bucket(album.id))) }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    count: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        interactionSource = interaction,
        modifier = modifier.pressScale(interaction, 0.94f),
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(album: Album, onPin: () -> Unit, onExclude: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(Modifier.clip(shape).bouncyClickable(pressedScale = 0.95f, onLongClick = { menu = true }, onClick = onClick)) {
            Box {
                AsyncImage(
                    model = Thumb(album.cover.uri, album.cover.isVideo, album.cover.dateModified),
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
                if (album.pinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                album.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                (if (album.count == 1) "1 item" else "${album.count} items") + if (album.excluded) " · hidden from Photos" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (album.pinned) "Unpin" else "Pin to top") },
                onClick = { menu = false; onPin() },
            )
            DropdownMenuItem(
                text = { Text(if (album.excluded) "Show in Photos" else "Hide from Photos") },
                onClick = { menu = false; onExclude() },
            )
        }
    }
}

@Composable
fun CollectionScreen(
    vm: GalleryViewModel,
    state: GalleryState,
    source: Source,
    nav: NavController,
) {
    var showSort by remember { mutableStateOf(false) }
    val title = when (source) {
        Source.Favorites -> "Favorites"
        Source.Videos -> "Videos"
        Source.Trash -> "Trash"
        is Source.Bucket -> state.albumName(source.id)
        Source.Blurry -> "Blurry photos"
        Source.OldScreenshots -> "Old screenshots"
        Source.LargeVideos -> "Large videos"
        Source.Largest -> "Largest files"
        is Source.OnThisDay -> if (source.year == 0) "On this day" else "On this day in ${source.year}"
        is Source.Place -> "Place"
        else -> "Photos"
    }
    MediaBrowser(
        vm = vm,
        state = state,
        source = source,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = { nav.safePop() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            if (source != Source.Trash) {
                IconButton(onClick = { nav.openSlideshow(vm, state.itemsFor(source).map { it.id }) }) {
                    Icon(Icons.Outlined.Slideshow, contentDescription = "Slideshow")
                }
            }
            IconButton(onClick = { showSort = true }) {
                Icon(Icons.Outlined.FilterList, contentDescription = "Sort")
            }
        },
        onOpen = { nav.navigate(viewerRoute(source, it.id)) },
        onSlideshow = { nav.openSlideshow(vm, it) },
        topContent = if (source == Source.Trash) {
            {
                Text(
                    "Items in trash are permanently deleted after 30 days.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        } else null,
        emptyContent = {
            when (source) {
                Source.Favorites -> EmptyState(Icons.Outlined.FavoriteBorder, "No favorites yet", "Tap the heart on a photo to add it here")
                Source.Trash -> EmptyState(Icons.Outlined.DeleteOutline, "Trash is empty", "Deleted items stay here for 30 days")
                Source.Videos -> EmptyState(Icons.Outlined.Videocam, "No videos", "Videos you record will appear here")
                else -> EmptyState(Icons.Outlined.PhotoLibrary, "This album is empty", "")
            }
        },
    )
    if (showSort) SortSheet(state, vm, showFilter = false, onDismiss = { showSort = false })
}

@Composable
fun SearchScreen(vm: GalleryViewModel, state: GalleryState, nav: NavController) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val source = Source.Search(query)

    MediaBrowser(
        vm = vm,
        state = state,
        source = source,
        title = {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Try june 2025, blue, screenshots…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        navigationIcon = {
            IconButton(onClick = { nav.safePop() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear")
                }
            }
        },
        onOpen = { nav.navigate(viewerRoute(source, it.id)) },
        onSlideshow = { nav.openSlideshow(vm, it) },
        emptyContent = {
            if (query.isBlank()) EmptyState(Icons.Outlined.Search, "Search your library", "Search by date (june 2025, last week), color (blue, red), type (videos, screenshots, favorites) or any file or album name")
            else EmptyState(Icons.Outlined.Search, "No results", "Nothing matches \"$query\"")
        },
    )
}
