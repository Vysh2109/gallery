@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.app.Activity
import android.content.IntentSender
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.MediaFilter
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.SortField
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.util.MediaActions
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class BarAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Launches a MediaStore system request (trash, delete, favorite) and reports success. */
@Composable
fun rememberIntentSenderLauncher(onResult: (Boolean) -> Unit): (IntentSender) -> Unit {
    val current by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        current(result.resultCode == Activity.RESULT_OK)
    }
    return remember(launcher) {
        { sender: IntentSender -> launcher.launch(IntentSenderRequest.Builder(sender).build()) }
    }
}

/**
 * A screen with a top bar and a selectable photo grid. Used for the Photos tab, albums,
 * favorites, videos, trash and search results.
 */
@Composable
fun MediaBrowser(
    vm: GalleryViewModel,
    state: GalleryState,
    source: Source,
    title: @Composable () -> Unit,
    onOpen: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    topContent: (@Composable () -> Unit)? = null,
    onSlideshow: (List<Long>) -> Unit = {},
    emptyContent: @Composable () -> Unit = {
        EmptyState(Icons.Outlined.PhotoLibrary, "Nothing here yet", "Photos and videos will show up here")
    },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember(state.media, state.trash, state.filter, source) { state.itemsFor(source) }
    val entries = rememberGridEntries(vm, source.encode(), items, state.sortField)
    val isTrash = source == Source.Trash

    var selection by remember(source) { mutableStateOf(emptySet<Long>()) }
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }

    // Drop selected ids that no longer exist (deleted elsewhere, etc).
    LaunchedEffect(items) {
        if (selection.isNotEmpty()) {
            val ids = items.mapTo(HashSet()) { it.id }
            selection = selection.filterTo(HashSet()) { it in ids }
        }
    }

    // Scroll back to the photo that was open in the viewer.
    LaunchedEffect(entries) {
        val id = vm.lastViewedId ?: return@LaunchedEffect
        if (entries.isEmpty()) return@LaunchedEffect
        vm.lastViewedId = null
        if (gridState.layoutInfo.visibleItemsInfo.any { it.key == id }) return@LaunchedEffect
        val idx = entries.indexOfFirst { it is GridEntry.Media && it.item.id == id }
        if (idx >= 0) gridState.scrollToItem(idx + if (topContent != null) 1 else 0)
    }

    val snackbar = remember { SnackbarHostState() }
    val controller = rememberMediaActionController(vm, state, snackbar, onSlideshow)
    val selectedItems = remember(selection, items) { items.filter { it.id in selection } }
    val clear: () -> Unit = { selection = emptySet() }
    var moreMenu by remember { mutableStateOf(false) }

    val barActions = if (isTrash) {
        listOf(
            BarAction(Icons.Outlined.Restore, "Restore") { controller.restore(selectedItems, clear) },
            BarAction(Icons.Outlined.DeleteForever, "Delete") { controller.deleteForever(selectedItems, clear) },
        )
    } else {
        val allFavorite = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite }
        listOf(
            BarAction(Icons.Outlined.Share, "Share") { MediaActions.share(context, selectedItems) },
            BarAction(
                if (allFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                if (allFavorite) "Unfavorite" else "Favorite",
            ) { controller.favorite(selectedItems, !allFavorite, clear) },
            BarAction(Icons.Outlined.Delete, "Delete") { controller.trash(selectedItems, clear) },
            BarAction(Icons.Outlined.MoreVert, "More") { moreMenu = true },
        )
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    LaunchedEffect(selecting) {
        if (selecting) scrollBehavior.state.heightOffset = 0f
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AnimatedContent(
                targetState = selecting,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "topBar",
            ) { selectingNow ->
            if (selectingNow) {
                val allSelected = selection.size == items.size
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { selection = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                        }
                    },
                    title = {
                        AnimatedContent(
                            targetState = selection.size,
                            transitionSpec = {
                                val up = targetState > initialState
                                (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                                    (slideOutVertically { if (up) -it else it } + fadeOut())
                            },
                            label = "count",
                        ) { n -> Text("$n selected") }
                    },
                    actions = {
                        IconButton(onClick = {
                            selection = if (allSelected) emptySet() else items.mapTo(HashSet()) { it.id }
                        }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = if (allSelected) "Deselect all" else "Select all")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            } else {
                TopAppBar(
                    title = title,
                    navigationIcon = navigationIcon,
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            }
            }
        },
        bottomBar = {
            AnimatedContent(
                targetState = selecting,
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(160)))
                        .togetherWith(slideOutVertically(tween(160)) { it } + fadeOut(tween(120)))
                },
                label = "bottomBar",
            ) { selectingNow ->
            if (selectingNow) {
                Box {
                    SelectionBar(barActions)
                    Box(Modifier.align(Alignment.TopEnd)) {
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            val single = selectedItems.singleOrNull()
                            val entries = buildList<Pair<String, () -> Unit>> {
                                add("Move to album" to { controller.moveToAlbum(selectedItems) })
                                add("Copy to album" to { controller.copyToAlbum(selectedItems) })
                                if (single != null) add("Rename" to { controller.rename(single) })
                                add("Share without location" to { controller.shareWithoutLocation(selectedItems) })
                                add("Slideshow" to { controller.startSlideshow(selectedItems) })
                                add("Move to Locked folder" to { controller.moveToLockedFolder(selectedItems, clear) })
                            }
                            entries.forEach { (label, action) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    moreMenu = false
                                    action()
                                })
                            }
                        }
                    }
                }
            } else {
                bottomBar()
            }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            when {
                state.loading && items.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                items.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding)) { emptyContent() }
                else -> MediaGrid(
                    entries = entries,
                    columns = state.columns,
                    onColumnsChange = vm::setColumns,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    onOpen = onOpen,
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 8.dp,
                    ),
                    labelFor = { scrollLabel(it, state.sortField) },
                    gridState = gridState,
                    topContent = topContent,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
fun SelectionBar(actions: List<BarAction>) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(76.dp),
        ) {
            actions.forEach { ActionButton(it.icon, it.label, it.onClick) }
        }
    }
}

@Composable
fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = LocalContentColor.current,
    iconScale: Float = 1f,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip16()
            .bouncyClickable(pressedScale = 0.9f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp).graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
            },
        )
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

private val Rounded16 = RoundedCornerShape(16.dp)

private fun Modifier.clip16(): Modifier = this.clip(Rounded16)

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String) {
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 40f
            },
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun orderLabels(field: SortField): Pair<String, String> = when (field) {
    SortField.DATE_TAKEN, SortField.DATE_MODIFIED -> "Newest first" to "Oldest first"
    SortField.NAME -> "Z to A" to "A to Z"
    SortField.SIZE -> "Largest first" to "Smallest first"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortSheet(
    state: GalleryState,
    vm: GalleryViewModel,
    showFilter: Boolean,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text("Sort by", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            SortField.entries.forEach { field ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip16()
                        .clickable { vm.setSort(field) }
                        .padding(vertical = 2.dp),
                ) {
                    RadioButton(selected = state.sortField == field, onClick = { vm.setSort(field) })
                    Text(field.label, style = MaterialTheme.typography.bodyLarge)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Order", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val (desc, asc) = orderLabels(state.sortField)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !state.ascending, onClick = { vm.setAscending(false) }, label = { Text(desc) })
                FilterChip(selected = state.ascending, onClick = { vm.setAscending(true) }, label = { Text(asc) })
            }

            if (showFilter) {
                Spacer(Modifier.height(16.dp))
                Text("Show", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaFilter.entries.forEach { f ->
                        FilterChip(selected = state.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.label) })
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Grid size: ${state.columns} columns", style = MaterialTheme.typography.titleMedium)
            Text(
                "Tip: pinch the grid to change this quickly",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = state.columns.toFloat(),
                onValueChange = { vm.setColumns(it.roundToInt()) },
                valueRange = MIN_COLUMNS.toFloat()..MAX_COLUMNS.toFloat(),
                steps = MAX_COLUMNS - MIN_COLUMNS - 1,
            )
        }
    }
}
