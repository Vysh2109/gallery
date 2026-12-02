package com.vyshnav.gallery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.util.formatDuration
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val MIN_COLUMNS = 2
const val MAX_COLUMNS = 6

fun Set<Long>.toggled(id: Long): Set<Long> = if (id in this) this - id else this + id

private class DragHolder {
    var autoScroll = 0f
    var lastPos = Offset.Zero
    var update: ((Offset) -> Unit)? = null
}

/**
 * Photo grid with Google Photos style gestures:
 * tap to open, long-press to select, long-press + drag to select a range (auto-scrolls at the
 * edges), pinch to change the number of columns, and a draggable fast-scroll thumb.
 */
@Composable
fun MediaGrid(
    entries: List<GridEntry>,
    columns: Int,
    onColumnsChange: (Int) -> Unit,
    selection: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    onOpen: (MediaItem) -> Unit,
    contentPadding: PaddingValues,
    labelFor: (GridEntry) -> String,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    topContent: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val selecting = selection.isNotEmpty()

    val mediaIds = remember(entries) { entries.mapNotNull { (it as? GridEntry.Media)?.item?.id } }
    val idIndex = remember(mediaIds) {
        HashMap<Long, Int>(mediaIds.size * 2).apply { mediaIds.forEachIndexed { i, id -> put(id, i) } }
    }
    val entryByKey = remember(entries) {
        HashMap<Any, GridEntry>(entries.size * 2).apply { entries.forEach { put(it.key, it) } }
    }

    val curSelection by rememberUpdatedState(selection)
    val curOnSelection by rememberUpdatedState(onSelectionChange)
    val curOnOpen by rememberUpdatedState(onOpen)
    val curMediaIds by rememberUpdatedState(mediaIds)
    val curIdIndex by rememberUpdatedState(idIndex)
    val curEntryByKey by rememberUpdatedState(entryByKey)
    val curColumns by rememberUpdatedState(columns)
    val curOnColumns by rememberUpdatedState(onColumnsChange)

    var dragSelecting by remember { mutableStateOf(false) }
    var pressedId by remember { mutableStateOf<Long?>(null) }
    val holder = remember { DragHolder() }
    val feel = rememberHaptics()

    fun hit(pos: Offset): GridEntry? {
        val info = gridState.layoutInfo
        val x = pos.x.toInt()
        val y = (pos.y + info.viewportStartOffset).toInt()
        val item = info.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width &&
                y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return null
        return curEntryByKey[item.key]
    }

    LaunchedEffect(dragSelecting) {
        if (!dragSelecting) return@LaunchedEffect
        while (isActive) {
            val speed = holder.autoScroll
            if (speed != 0f) {
                gridState.scrollBy(speed)
                holder.update?.invoke(holder.lastPos)
            }
            withFrameNanos { }
        }
    }

    val gestures = Modifier
        // Pinch to zoom the grid in/out (fewer/more columns).
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var accumulated = 1f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        accumulated *= event.calculateZoom()
                        if (accumulated > 1.25f && curColumns > MIN_COLUMNS) {
                            curOnColumns(curColumns - 1)
                            feel.click()
                            accumulated = 1f
                        } else if (accumulated < 0.8f && curColumns < MAX_COLUMNS) {
                            curOnColumns(curColumns + 1)
                            feel.click()
                            accumulated = 1f
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        // Tap, long-press and drag-to-select.
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val wasScrolling = gridState.isScrollInProgress
                if (!wasScrolling) pressedId = (hit(down.position) as? GridEntry.Media)?.item?.id
                val longPress = awaitLongPressOrCancellation(down.id)
                pressedId = null
                if (longPress == null) {
                    val up = currentEvent.changes.firstOrNull { it.id == down.id }
                    val isTap = up != null && !up.pressed && !up.isConsumed && !wasScrolling &&
                        (up.position - down.position).getDistance() < viewConfiguration.touchSlop
                    if (isTap && up != null) {
                        val entry = hit(up.position)
                        if (entry is GridEntry.Media) {
                            up.consume()
                            if (curSelection.isNotEmpty()) curOnSelection(curSelection.toggled(entry.item.id))
                            else curOnOpen(entry.item)
                        }
                    }
                    return@awaitEachGesture
                }

                val start = hit(longPress.position) as? GridEntry.Media ?: return@awaitEachGesture
                val startIdx = curIdIndex[start.item.id] ?: return@awaitEachGesture
                feel.longPress()
                longPress.consume()

                val initial = curSelection
                val adding = start.item.id !in initial
                var lastIdx = -1
                fun applyRange(idx: Int) {
                    if (idx == lastIdx) return
                    if (lastIdx != -1) feel.tick()
                    lastIdx = idx
                    val ids = curMediaIds
                    val lo = min(startIdx, idx).coerceIn(0, ids.lastIndex)
                    val hi = max(startIdx, idx).coerceIn(0, ids.lastIndex)
                    val range = ids.subList(lo, hi + 1)
                    curOnSelection(if (adding) initial + range else initial - range.toSet())
                }
                applyRange(startIdx)

                holder.update = { pos ->
                    (hit(pos) as? GridEntry.Media)?.let { m -> curIdIndex[m.item.id]?.let { applyRange(it) } }
                }
                dragSelecting = true
                val edge = 80.dp.toPx()
                val maxSpeed = 28.dp.toPx()
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == longPress.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.positionChanged()) {
                            change.consume()
                            val info = gridState.layoutInfo
                            val top = -info.viewportStartOffset.toFloat()
                            val bottom = size.height - info.afterContentPadding.toFloat()
                            val y = change.position.y
                            holder.lastPos = change.position
                            holder.autoScroll = when {
                                y < top + edge -> -maxSpeed * ((top + edge - y) / edge).coerceIn(0f, 1f)
                                y > bottom - edge -> maxSpeed * ((y - (bottom - edge)) / edge).coerceIn(0f, 1f)
                                else -> 0f
                            }
                            holder.update?.invoke(change.position)
                        }
                    }
                } finally {
                    holder.autoScroll = 0f
                    holder.update = null
                    dragSelecting = false
                }
            }
        }

    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            userScrollEnabled = !dragSelecting,
            modifier = Modifier.fillMaxSize().then(gestures),
        ) {
            if (topContent != null) {
                item(key = "__top", span = { GridItemSpan(maxLineSpan) }, contentType = "top") {
                    topContent()
                }
            }
            items(
                count = entries.size,
                key = { entries[it].key },
                span = { if (entries[it] is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (entries[it] is GridEntry.Header) 0 else 1 },
            ) { index ->
                when (val entry = entries[index]) {
                    is GridEntry.Header -> {
                        val allSelected = selecting && entry.ids.all { it in selection }
                        DateHeader(
                            label = entry.label,
                            selectionMode = selecting,
                            allSelected = allSelected,
                            onToggle = {
                                onSelectionChange(if (allSelected) selection - entry.ids.toSet() else selection + entry.ids)
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    is GridEntry.Media -> MediaThumbnail(
                        item = entry.item,
                        selected = entry.item.id in selection,
                        selectionMode = selecting,
                        pressed = pressedId == entry.item.id,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        val topOffset = if (topContent != null) 1 else 0
        FastScroller(
            gridState = gridState,
            labelFor = { index -> entries.getOrNull(index - topOffset)?.let(labelFor) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 8.dp,
                    end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
                ),
        )
    }
}

@Composable
fun MediaThumbnail(
    item: MediaItem,
    selected: Boolean,
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
    pressed: Boolean = false,
) {
    val scale by animateFloatAsState(
        targetValue = when {
            selected -> 0.84f
            pressed -> 0.93f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "thumbScale",
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 14.dp else if (pressed) 8.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "thumbCorner",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "checkScale",
    )
    val colors = MaterialTheme.colorScheme
    val background = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh

    Box(modifier.aspectRatio(1f).background(background)) {
        AsyncImage(
            model = Thumb(item.uri, item.isVideo, item.dateModified),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .sharedPhoto(item.id)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape(corner)
                    clip = true
                },
        )

        if (item.isVideo || selectionMode) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent)))
            )
        }

        if (item.isVideo) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                Text(
                    text = formatDuration(item.duration),
                    color = Color.White,
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = Shadow(Color.Black.copy(alpha = 0.5f), blurRadius = 4f),
                    ),
                )
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (item.isFavorite && !selectionMode) {
            Icon(
                Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(16.dp),
            )
        }

        AnimatedVisibility(
            visible = selectionMode,
            enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.6f), initialScale = 0.6f),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
        ) {
            Box(Modifier.size(22.dp)) {
                Icon(
                    Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
                Box(
                    Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                            alpha = checkScale.coerceIn(0f, 1f)
                        }
                ) {
                    Box(Modifier.size(22.dp).padding(2.dp).background(colors.surface, CircleShape))
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = if (selected) "Selected" else null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun DateHeader(
    label: String,
    selectionMode: Boolean,
    allSelected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(if (selectionMode) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
    ) {
        if (selectionMode) {
            Icon(
                if (allSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (allSelected) "Deselect day" else "Select day",
                tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun FastScroller(
    gridState: LazyGridState,
    labelFor: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val enabled by remember { derivedStateOf { gridState.layoutInfo.totalItemsCount > 80 } }
    if (!enabled) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val scrolling = gridState.isScrollInProgress
    val curLabel by rememberUpdatedState(labelFor)
    val feel = rememberHaptics()
    var lastLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) {
            visible = true
        } else {
            kotlinx.coroutines.delay(1500)
            visible = false
        }
    }

    val fraction by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val denom = (total - info.visibleItemsInfo.size).coerceAtLeast(1)
            (gridState.firstVisibleItemIndex.toFloat() / denom).coerceIn(0f, 1f)
        }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(160.dp)) {
        val thumbHeight = with(density) { 48.dp.toPx() }
        val travel = (constraints.maxHeight.toFloat() - thumbHeight).coerceAtLeast(1f)
        val curTravel by rememberUpdatedState(travel)
        val shown = if (dragging) dragFraction else fraction

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (travel * shown).roundToInt()) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (dragging) {
                    val total = gridState.layoutInfo.totalItemsCount
                    val label = curLabel(((total - 1) * dragFraction).roundToInt())
                    LaunchedEffect(label) {
                        if (label != null && lastLabel != null && label != lastLabel) feel.tick()
                        lastLabel = label
                    }
                    if (label != null) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 4.dp,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                    color = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (dragging) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            val g = if (dragging) 1.12f else 1f
                            scaleX = g
                            scaleY = g
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                        }
                        .size(width = 36.dp, height = 48.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragFraction = fraction
                                    dragging = true
                                    feel.click()
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                                onVerticalDrag = { change, delta ->
                                    change.consume()
                                    dragFraction = (dragFraction + delta / curTravel).coerceIn(0f, 1f)
                                    val total = gridState.layoutInfo.totalItemsCount
                                    val target = ((total - 1) * dragFraction).roundToInt().coerceAtLeast(0)
                                    scope.launch { gridState.scrollToItem(target) }
                                },
                            )
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.UnfoldMore, contentDescription = "Fast scroll", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
