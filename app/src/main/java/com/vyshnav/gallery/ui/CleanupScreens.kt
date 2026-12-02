@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.BurstMode
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.isScreenshot
import com.vyshnav.gallery.plural
import com.vyshnav.gallery.util.formatSize
import com.vyshnav.gallery.util.shortDate
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
private fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        },
        actions = { actions() },
    )
}

@Composable
fun ScanProgressCard(state: GalleryState) {
    val ins = state.insights
    if (!ins.scanning || ins.total == 0) return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Analyzing your library…", style = MaterialTheme.typography.titleSmall)
            Text(
                "${ins.scanned} of ${ins.total} photos. This runs on your phone only; nothing is uploaded.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (ins.total == 0) 0f else ins.scanned.toFloat() / ins.total },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun CleanupHubScreen(state: GalleryState, nav: NavController) {
    val ins = state.insights
    val oldShots = remember(state.media) { state.itemsFor(Source.OldScreenshots).size }
    val bigVideos = remember(state.media) { state.itemsFor(Source.LargeVideos) }
    val reviewedLeft = remember(state.media, state.swipeReviewed) { state.media.count { it.id !in state.swipeReviewed } }
    val dupExtras = ins.duplicateGroups.sumOf { it.size - 1 }
    val similarExtras = ins.similarGroups.sumOf { it.size - 1 }

    Scaffold(topBar = { BackTopBar("Cleanup", onBack = { nav.safePop() }) }) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            item { ScanProgressCard(state) }
            item {
                CleanupRow(Icons.Outlined.Swipe, "Swipe Cleanup", "Swipe right to keep, left to trash · $reviewedLeft to review") {
                    nav.navigate("swipe")
                }
            }
            item {
                CleanupRow(
                    Icons.Outlined.ContentCopy, "Duplicates",
                    if (dupExtras == 0) "No exact copies found" else "${plural(dupExtras)} you can remove",
                ) { nav.navigate("groups/exact") }
            }
            item {
                CleanupRow(
                    Icons.Outlined.BurstMode, "Similar shots",
                    if (similarExtras == 0) "No bursts found" else "${ins.similarGroups.size} bursts · keep the sharpest",
                ) { nav.navigate("groups/similar") }
            }
            item {
                CleanupRow(Icons.Outlined.BlurOn, "Blurry photos", "${plural(ins.blurry.size)} look out of focus") {
                    nav.navigate(collectionRoute(Source.Blurry))
                }
            }
            item {
                CleanupRow(Icons.Outlined.Screenshot, "Old screenshots", "${plural(oldShots)} older than 30 days") {
                    nav.navigate(collectionRoute(Source.OldScreenshots))
                }
            }
            item {
                CleanupRow(
                    Icons.Outlined.VideoFile, "Large videos",
                    "${plural(bigVideos.size)} over 50 MB · ${formatSize(bigVideos.sumOf { it.size })}",
                ) { nav.navigate(collectionRoute(Source.LargeVideos)) }
            }
            item {
                CleanupRow(Icons.Outlined.PieChart, "Storage", "See what takes the most space") { nav.navigate("storage") }
            }
        }
    }
}

@Composable
private fun CleanupRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
        modifier = Modifier.bouncyClickable(pressedScale = 0.97f, onClick = onClick),
    )
}

/** Review duplicate or similar groups. The best shot in each group is kept by default. */
@Composable
fun GroupsScreen(vm: GalleryViewModel, state: GalleryState, similar: Boolean, nav: NavController) {
    val byId = remember(state.media) { state.media.associateBy { it.id } }
    val groups = remember(state.insights, byId) {
        (if (similar) state.insights.similarGroups else state.insights.duplicateGroups)
            .map { g -> g.mapNotNull { byId[it] } }
            .filter { it.size > 1 }
    }
    val toDelete = remember(groups) {
        mutableStateListOf<Long>().apply { groups.forEach { g -> addAll(g.drop(1).map { it.id }) } }
    }
    val actions = rememberMediaActionController(vm, state)
    val selected = remember(toDelete.toList(), byId) { toDelete.mapNotNull { byId[it] } }

    Scaffold(
        topBar = { BackTopBar(if (similar) "Similar shots" else "Duplicates", onBack = { nav.safePop() }) },
        bottomBar = {
            if (groups.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    Button(
                        onClick = { actions.trash(selected) { toDelete.clear() } },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Text("Move ${plural(selected.size)} to trash · ${formatSize(selected.sumOf { it.size })}")
                    }
                }
            }
        },
    ) { padding ->
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    if (similar) Icons.Outlined.BurstMode else Icons.Outlined.ContentCopy,
                    if (state.insights.scanning) "Still analyzing…" else "All clear",
                    if (similar) "No similar bursts found" else "No duplicate photos found",
                )
            }
            return@Scaffold
        }
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp)) {
            item { ScanProgressCard(state) }
            item {
                Text(
                    "The ${if (similar) "sharpest" else "newest"} photo in each group is kept. Tap photos to change what gets removed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(groups, key = { it.first().id }) { group ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(
                        "${shortDate(group.first().dateTaken)} · ${group.size} photos",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        items(group, key = { it.id }) { item ->
                            val marked = item.id in toDelete
                            Box(
                                Modifier
                                    .size(118.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        3.dp,
                                        if (marked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable { if (marked) toDelete.remove(item.id) else toDelete.add(item.id) },
                            ) {
                                AsyncImage(
                                    model = Thumb(item.uri, false, item.dateModified),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (marked) 0.55f else 1f },
                                )
                                Text(
                                    if (marked) "Remove" else "Keep",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .background(
                                            (if (marked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
                                            RoundedCornerShape(8.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tinder-style review: swipe right to keep, left to trash. */
@Composable
fun SwipeCleanupScreen(vm: GalleryViewModel, state: GalleryState, nav: NavController) {
    val scope = rememberCoroutineScope()
    val queue = remember(state.media.size) {
        state.media.filter { it.id !in state.swipeReviewed }.sortedByDescending { it.dateTaken }
    }
    var index by remember(queue) { mutableStateOf(0) }
    val trashPile = remember { mutableStateListOf<MediaItem>() }
    val history = remember { mutableStateListOf<Pair<MediaItem, Boolean>>() }
    val offsetX = remember { Animatable(0f) }
    var cardWidth by remember { mutableStateOf(1f) }
    val actions = rememberMediaActionController(vm, state)
    val feel = rememberHaptics()
    var overThreshold by remember { mutableStateOf(0) }
    val current = queue.getOrNull(index)
    val next = queue.getOrNull(index + 1)

    fun decide(keep: Boolean) {
        val item = current ?: return
        history.add(item to keep)
        if (!keep) trashPile.add(item)
        vm.markSwipeReviewed(listOf(item.id))
        index++
    }

    fun fling(keep: Boolean) {
        scope.launch {
            if (keep) feel.tick() else feel.confirm()
            offsetX.animateTo(if (keep) cardWidth * 1.5f else -cardWidth * 1.5f, tween(220))
            overThreshold = 0
            decide(keep)
            offsetX.snapTo(0f)
        }
    }

    Scaffold(
        topBar = {
            BackTopBar("Swipe Cleanup", onBack = { nav.safePop() }) {
                TextButton(
                    enabled = history.isNotEmpty(),
                    onClick = {
                        val (item, keep) = history.removeAt(history.lastIndex)
                        if (!keep) trashPile.remove(item)
                        index = (index - 1).coerceAtLeast(0)
                    },
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Undo")
                }
            }
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { fling(false) }, enabled = current != null, modifier = Modifier.weight(1f).height(56.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Trash")
                    }
                    FilledTonalButton(onClick = { fling(true) }, enabled = current != null, modifier = Modifier.weight(1f).height(56.dp)) {
                        Icon(Icons.Filled.Favorite, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Keep")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { actions.trash(trashPile.toList()) { trashPile.clear() } },
                    enabled = trashPile.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (trashPile.isEmpty()) "Nothing marked yet"
                        else "Move ${plural(trashPile.size)} to trash · ${formatSize(trashPile.sumOf { it.size })}"
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .onSizeChanged { cardWidth = it.width.toFloat().coerceAtLeast(1f) }
        ) {
            if (current == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("You've reviewed everything", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { vm.resetSwipeReviewed() }) { Text("Start over") }
                }
            } else {
                Text(
                    "${queue.size - index} left",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                next?.let { SwipeCard(it, Modifier.padding(top = 28.dp).graphicsLayer { scaleX = 0.94f; scaleY = 0.94f; alpha = 0.7f }) }
                val progress = (offsetX.value / cardWidth).coerceIn(-1f, 1f)
                SwipeCard(
                    current,
                    Modifier
                        .padding(top = 28.dp)
                        .graphicsLayer {
                            translationX = offsetX.value
                            rotationZ = progress * 12f
                        }
                        .pointerInput(current.id) {
                            detectDragGestures(
                                onDragEnd = {
                                    val p = offsetX.value / cardWidth
                                    if (abs(p) > 0.3f) fling(p > 0) else scope.launch { offsetX.animateTo(0f, tween(180)) }
                                },
                                onDrag = { change, d ->
                                    change.consume()
                                    scope.launch {
                                        offsetX.snapTo(offsetX.value + d.x)
                                        val p = offsetX.value / cardWidth
                                        val zone = if (p > 0.3f) 1 else if (p < -0.3f) -1 else 0
                                        if (zone != overThreshold) {
                                            overThreshold = zone
                                            if (zone != 0) feel.click()
                                        }
                                    }
                                },
                            )
                        },
                    badge = when {
                        progress > 0.12f -> "KEEP" to MaterialTheme.colorScheme.primary
                        progress < -0.12f -> "TRASH" to MaterialTheme.colorScheme.error
                        else -> null
                    },
                )
            }
        }
    }
}

@Composable
private fun SwipeCard(item: MediaItem, modifier: Modifier, badge: Pair<String, Color>? = null) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = Thumb(item.uri, item.isVideo, item.dateModified),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            if (!item.isVideo) {
                AsyncImage(
                    model = remember(item.id) { ImageRequest.Builder(context).data(item.uri).size(1600).build() },
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(16.dp)
            ) {
                Text(shortDate(item.dateTaken), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${item.bucketName} · ${formatSize(item.size)}${if (item.isVideo) " · video" else ""}${if (item.isScreenshot()) " · screenshot" else ""}",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (badge != null) {
                Text(
                    badge.first,
                    color = badge.second,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(24.dp)
                        .border(3.dp, badge.second, RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun StorageScreen(state: GalleryState, nav: NavController) {
    val photos = remember(state.media) { state.media.filter { !it.isVideo && !it.isScreenshot() } }
    val videos = remember(state.media) { state.media.filter { it.isVideo } }
    val shots = remember(state.media) { state.media.filter { it.isScreenshot() } }
    val total = (photos.sumOf { it.size } + videos.sumOf { it.size } + shots.sumOf { it.size } + state.trash.sumOf { it.size })
        .coerceAtLeast(1L)
    val albums = remember(state.albums) { state.albums.sortedByDescending { it.totalSize } }

    Scaffold(topBar = { BackTopBar("Storage", onBack = { nav.safePop() }) }) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(formatSize(total), style = MaterialTheme.typography.displaySmall)
                    Text("used by photos and videos", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    val cats = listOf(
                        Triple("Photos", photos.sumOf { it.size }, MaterialTheme.colorScheme.primary),
                        Triple("Videos", videos.sumOf { it.size }, MaterialTheme.colorScheme.tertiary),
                        Triple("Screenshots", shots.sumOf { it.size }, MaterialTheme.colorScheme.secondary),
                        Triple("Trash", state.trash.sumOf { it.size }, MaterialTheme.colorScheme.error),
                    )
                    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                        cats.forEach { (_, size, color) ->
                            val w = size.toFloat() / total
                            if (w > 0.002f) Box(Modifier.weight(w).fillMaxSize().background(color))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    cats.forEach { (label, size, color) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                            Spacer(Modifier.width(10.dp))
                            Text(label, modifier = Modifier.weight(1f))
                            Text(formatSize(size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = { nav.navigate(collectionRoute(Source.Largest)) }) { Text("Show largest files") }
                }
            }
            item {
                Text("By album", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            items(albums, key = { it.id }) { album ->
                ListItem(
                    headlineContent = { Text(album.name) },
                    supportingContent = {
                        Column {
                            Text("${plural(album.count)} · ${formatSize(album.totalSize)}")
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { (album.totalSize.toFloat() / (albums.firstOrNull()?.totalSize ?: 1L)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    leadingContent = {
                        AsyncImage(
                            model = Thumb(album.cover.uri, album.cover.isVideo, album.cover.dateModified),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    },
                    modifier = Modifier.clickable { nav.navigate(collectionRoute(Source.Bucket(album.id))) },
                )
            }
        }
    }
}
