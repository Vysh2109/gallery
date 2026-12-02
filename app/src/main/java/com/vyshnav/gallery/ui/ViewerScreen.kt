@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.app.Activity
import android.view.LayoutInflater
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import com.vyshnav.gallery.data.ExifInfo
import com.vyshnav.gallery.data.MediaOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.R
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.ui.theme.LocalImmersiveBars
import com.vyshnav.gallery.util.MediaActions
import com.vyshnav.gallery.util.formatDuration
import com.vyshnav.gallery.util.formatSize
import com.vyshnav.gallery.util.fullDate
import com.vyshnav.gallery.util.shortDate
import com.vyshnav.gallery.util.timeOfDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ViewerScreen(
    vm: GalleryViewModel,
    state: GalleryState,
    source: Source,
    startId: Long,
    startSlideshow: Boolean,
    onBack: () -> Unit,
    onEdit: (MediaItem) -> Unit,
    onSlideshow: (List<Long>) -> Unit,
) {
    val items = remember(state.media, state.trash, state.filter, state.customIds, state.insights, source) {
        state.itemsFor(source)
    }
    if (items.isEmpty()) {
        if (!state.loading) LaunchedEffect(Unit) { onBack() }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val context = LocalContext.current
    val isTrash = source == Source.Trash
    val initialPage = remember { items.indexOfFirst { it.id == startId }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = initialPage) { items.size }
    var chrome by rememberSaveable { mutableStateOf(!startSlideshow) }
    var slideshow by rememberSaveable { mutableStateOf(startSlideshow) }
    var zoomed by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dismissProgress by remember { mutableFloatStateOf(0f) }

    val current = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    LaunchedEffect(pager.settledPage) { zoomed = false }
    LaunchedEffect(current.id) { vm.lastViewedId = current.id }

    // Slideshow: advance every 3.5 seconds, loop at the end.
    LaunchedEffect(slideshow) {
        if (!slideshow) return@LaunchedEffect
        chrome = false
        while (true) {
            delay(3500)
            val next = (pager.currentPage + 1) % items.size
            if (next == 0) pager.scrollToPage(0) else pager.animateScrollToPage(next, animationSpec = tween(700))
        }
    }

    // Immersive, dark system bars while viewing, and HDR for Ultra HDR photos and HDR video.
    val view = LocalView.current
    val immersive = LocalImmersiveBars.current
    val activity = view.context as? Activity
    val controller = remember(view) { activity?.window?.let { WindowCompat.getInsetsController(it, view) } }
    DisposableEffect(Unit) {
        immersive.value = true
        if (Build.VERSION.SDK_INT >= 34) activity?.window?.colorMode = ActivityInfo.COLOR_MODE_HDR
        onDispose {
            immersive.value = false
            if (Build.VERSION.SDK_INT >= 34) activity?.window?.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(chrome) {
        controller?.let {
            if (chrome) {
                it.show(WindowInsetsCompat.Type.systemBars())
            } else {
                it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val actions = rememberMediaActionController(vm, state, null, onSlideshow)
    val chromeShown = chrome && dismissProgress < 0.05f
    val feel = rememberHaptics()

    // The heart pops when a photo becomes a favorite.
    val heart = remember { androidx.compose.animation.core.Animatable(1f) }
    var lastFav by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    LaunchedEffect(current.id, current.isFavorite) {
        val prev = lastFav
        lastFav = current.id to current.isFavorite
        if (prev != null && prev.first == current.id && !prev.second && current.isFavorite) {
            heart.snapTo(0.6f)
            heart.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - dismissProgress * 0.85f))) {
        HorizontalPager(
            state = pager,
            key = { items.getOrNull(it)?.id ?: it },
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            val isCurrent = page == pager.settledPage
            val onTap = {
                if (slideshow) slideshow = false
                chrome = !chrome
            }
            if (item.isVideo) {
                VideoPage(item, isCurrent && !slideshow, chromeShown, onTap = onTap)
            } else {
                ImagePage(
                    item = item,
                    isCurrent = isCurrent,
                    onTap = onTap,
                    onZoomChanged = { if (isCurrent) zoomed = it },
                    chrome = chromeShown,
                    onDismissProgress = { if (isCurrent) dismissProgress = it },
                    onDismiss = onBack,
                )
            }
        }

        // Top bar
        AnimatedVisibility(
            visible = chromeShown,
            enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { -it / 2 } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            if (isTrash) "Deletes ${shortDate(current.dateExpires)}" else shortDate(current.dateTaken),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            timeOfDay(current.dateTaken),
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { feel.click(); slideshow = true }) {
                        Icon(Icons.Outlined.Slideshow, contentDescription = "Slideshow", tint = Color.White)
                    }
                    if (!isTrash) {
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = Color.White)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                val entries = buildList<Pair<String, () -> Unit>> {
                                    if (!current.isVideo) add("Set as…" to { MediaActions.setAs(context, current) })
                                    add("Move to album" to { actions.moveToAlbum(listOf(current)) })
                                    add("Copy to album" to { actions.copyToAlbum(listOf(current)) })
                                    add("Rename" to { actions.rename(current) })
                                    add("Share without location" to { actions.shareWithoutLocation(listOf(current)) })
                                    add("Move to Locked folder" to { actions.moveToLockedFolder(listOf(current)) })
                                    add("Edit in another app" to { MediaActions.edit(context, current) })
                                    add("Open with…" to { MediaActions.openWith(context, current) })
                                    add("Details" to { showInfo = true })
                                }
                                entries.forEach { (label, action) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = {
                                        menu = false
                                        action()
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom actions
        AnimatedVisibility(
            visible = chromeShown,
            enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding()
                    .padding(top = 20.dp, bottom = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().height(VIEWER_BAR_HEIGHT),
                ) {
                    if (isTrash) {
                        ActionButton(Icons.Outlined.Restore, "Restore", { actions.restore(listOf(current)) }, Color.White)
                        ActionButton(Icons.Outlined.Info, "Details", { showInfo = true }, Color.White)
                        ActionButton(Icons.Outlined.DeleteForever, "Delete", { actions.deleteForever(listOf(current)) }, Color.White)
                    } else {
                        ActionButton(Icons.Outlined.Share, "Share", {
                            MediaActions.share(context, listOf(current))
                        }, Color.White)
                        ActionButton(Icons.Outlined.Tune, "Edit", { onEdit(current) }, Color.White)
                        ActionButton(
                            if (current.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            "Favorite",
                            { actions.favorite(listOf(current), !current.isFavorite) },
                            Color.White,
                            iconScale = heart.value,
                        )
                        ActionButton(Icons.Outlined.Info, "Details", { showInfo = true }, Color.White)
                        ActionButton(Icons.Outlined.DeleteOutline, "Delete", { actions.trash(listOf(current)) }, Color.White)
                    }
                }
            }
        }

        if (slideshow) {
            Text(
                "Slideshow · tap to stop",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            )
        }
    }

    if (showInfo) InfoSheet(current, isTrash, onDismiss = { showInfo = false })
}

internal val VIEWER_BAR_HEIGHT = 72.dp

@Composable
internal fun ImagePage(
    item: MediaItem,
    isCurrent: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    showThumbnail: Boolean = true,
    chrome: Boolean = true,
    onDismissProgress: (Float) -> Unit = {},
    onDismiss: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var fullLoaded by remember(item.id) { mutableStateOf(false) }
    val request = remember(item.uri, item.dateModified) {
        ImageRequest.Builder(context)
            .data(item.uri)
            .size(4096)
            .precision(Precision.INEXACT)
            .memoryCacheKey("full:${item.uri}:${item.dateModified}")
            .build()
    }
    var motionFile by remember(item.id) { mutableStateOf<File?>(null) }
    var playingMotion by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id, isCurrent) {
        if (isCurrent && motionFile == null) {
            motionFile = withContext(Dispatchers.IO) { MediaOps.extractMotionVideo(context, item) }
        }
        if (!isCurrent) playingMotion = false
    }

    Box(Modifier.fillMaxSize()) {
        ZoomableBox(
            isCurrent = isCurrent,
            onTap = onTap,
            onZoomChanged = onZoomChanged,
            onDismissProgress = onDismissProgress,
            onDismiss = onDismiss,
            modifier = Modifier.sharedPhoto(item.id, enabled = isCurrent),
        ) {
            // Low-res thumbnail first (usually already in memory) so there is never a blank frame.
            if (showThumbnail && !fullLoaded) {
                AsyncImage(
                    model = Thumb(item.uri, item.isVideo, item.dateModified),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            AsyncImage(
                model = request,
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { fullLoaded = true },
            )
            val motion = motionFile
            if (playingMotion && motion != null) {
                MotionPlayer(motion, onEnded = { playingMotion = false })
            }
        }

        val motion = motionFile
        AnimatedVisibility(
            visible = isCurrent && chrome && motion != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 16.dp, bottom = VIEWER_BAR_HEIGHT + 32.dp),
        ) {
            Surface(
                onClick = { playingMotion = !playingMotion },
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.5f),
                contentColor = Color.White,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        if (playingMotion) Icons.Filled.Pause else Icons.Outlined.MotionPhotosOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (playingMotion) "Stop" else "Motion", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Plays the short clip inside a motion photo once, without sound. */
@Composable
private fun MotionPlayer(file: File, onEnded: () -> Unit) {
    val context = LocalContext.current
    val ended by rememberUpdatedState(onEnded)
    val player = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(file)))
            volume = 0f
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) ended()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.motion_view, null) as PlayerView).also { it.player = player }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Pinch-zoom, pan, double-tap zoom and swipe-down-to-close. Only takes over touches when needed. */
@Composable
private fun ZoomableBox(
    isCurrent: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onDismissProgress: (Float) -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var dismissY by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val zoomCallback by rememberUpdatedState(onZoomChanged)
    val progressCallback by rememberUpdatedState(onDismissProgress)
    val dismissCallback by rememberUpdatedState(onDismiss)
    val feel = rememberHaptics()
    var pastThreshold by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        snapshotFlow { scale > 1.01f }.distinctUntilChanged().collect { zoomCallback(it) }
    }
    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
            dismissY = 0f
        }
    }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = boxSize.width * (s - 1f) / 2f
        val maxY = boxSize.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    fun animateTo(targetScale: Float, targetOffset: Offset) {
        val s0 = scale
        val o0 = offset
        scope.launch {
            animate(0f, 1f, animationSpec = tween(260, easing = FastOutSlowInEasing)) { f, _ ->
                scale = s0 + (targetScale - s0) * f
                offset = o0 + (targetOffset - o0) * f
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { boxSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { point ->
                        feel.tick()
                        if (scale > 1.05f) {
                            animateTo(1f, Offset.Zero)
                        } else {
                            val target = 2.5f
                            val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                            animateTo(target, clamp((point - center) * (1f - target), target))
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var decided = false
                    var dismissing = false
                    var totalX = 0f
                    var totalY = 0f
                    do {
                        val event = awaitPointerEvent()
                        val pointers = event.changes.count { it.pressed }
                        if (pointers >= 2 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                            val c = if (centroid == Offset.Unspecified) center else centroid
                            val newScale = (scale * zoom).coerceIn(1f, 6f)
                            val newOffset = (c - center) - (c - center - offset) * (newScale / scale) + pan
                            scale = newScale
                            offset = if (newScale <= 1f) Offset.Zero else clamp(newOffset, newScale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pointers == 1 && dismissCallback != null) {
                            val pan = event.calculatePan()
                            if (!decided) {
                                totalX += pan.x
                                totalY += pan.y
                                val slop = viewConfiguration.touchSlop
                                if (abs(totalY) > slop && abs(totalY) > abs(totalX) * 1.3f) {
                                    decided = true
                                    dismissing = true
                                } else if (abs(totalX) > slop) {
                                    decided = true
                                }
                            }
                            if (dismissing) {
                                dismissY += pan.y
                                val past = abs(dismissY) > 110.dp.toPx()
                                if (past != pastThreshold) {
                                    pastThreshold = past
                                    feel.click()
                                }
                                progressCallback((abs(dismissY) / (boxSize.height * 0.5f)).coerceIn(0f, 1f))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (dismissing) {
                        pastThreshold = false
                        if (abs(dismissY) > 110.dp.toPx()) {
                            dismissCallback?.invoke()
                        } else {
                            val start = dismissY
                            scope.launch {
                                animate(start, 0f, animationSpec = tween(200)) { v, _ ->
                                    dismissY = v
                                    progressCallback((abs(v) / (boxSize.height * 0.5f)).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shrink = 1f - (abs(dismissY) / (boxSize.height.coerceAtLeast(1))).coerceIn(0f, 1f) * 0.35f
                    scaleX = scale * shrink
                    scaleY = scale * shrink
                    translationX = offset.x
                    translationY = offset.y + dismissY
                },
            content = content,
        )
    }
}

@Composable
internal fun VideoPage(
    item: MediaItem,
    isCurrent: Boolean,
    chrome: Boolean,
    onTap: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = Thumb(item.uri, item.isVideo, item.dateModified),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (isCurrent) {
            VideoPlayerLayer(item, chrome, onTap)
        } else {
            PlayBadge(Modifier.align(Alignment.Center), playing = false, onClick = {})
        }
    }
}

@Composable
private fun BoxScope.VideoPlayerLayer(
    item: MediaItem,
    chrome: Boolean,
    onTap: () -> Unit,
) {
        val context = LocalContext.current
        val view = LocalView.current
        val player = remember(item.id) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
                prepare()
                playWhenReady = true
            }
        }
        var isPlaying by remember(item.id) { mutableStateOf(true) }
        var ended by remember(item.id) { mutableStateOf(false) }
        var position by remember(item.id) { mutableLongStateOf(0L) }
        var duration by remember(item.id) { mutableLongStateOf(item.duration.coerceAtLeast(1L)) }
        var seeking by remember(item.id) { mutableStateOf<Float?>(null) }

        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    ended = playbackState == Player.STATE_ENDED
                }
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
                player.release()
            }
        }
        LifecycleResumeEffect(player) {
            onPauseOrDispose { player.pause() }
        }
        DisposableEffect(isPlaying) {
            view.keepScreenOn = isPlaying
            onDispose { view.keepScreenOn = false }
        }
        LaunchedEffect(player) {
            while (true) {
                position = player.currentPosition
                if (player.duration > 0) duration = player.duration
                delay(200)
            }
        }

        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.player_view, null) as PlayerView).also {
                    it.player = player
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        // Transparent layer that owns taps so the player view never swallows them.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { p ->
                            val jump = if (p.x < size.width / 2f) -10_000L else 10_000L
                            player.seekTo((player.currentPosition + jump).coerceIn(0L, duration))
                        },
                    )
                }
        )

        AnimatedVisibility(
            visible = chrome || !isPlaying,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            PlayBadge(Modifier, playing = isPlaying) {
                when {
                    ended -> {
                        player.seekTo(0)
                        player.play()
                    }
                    player.isPlaying -> player.pause()
                    else -> player.play()
                }
            }
        }

        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = VIEWER_BAR_HEIGHT + 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                val shownPosition = seeking?.let { (it * duration).roundToInt().toLong() } ?: position
                Text(formatDuration(shownPosition), color = Color.White, style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f),
                    onValueChange = { seeking = it },
                    onValueChangeFinished = {
                        seeking?.let { player.seekTo((it * duration).toLong()) }
                        seeking = null
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Text(formatDuration(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
}

@Composable
private fun PlayBadge(modifier: Modifier, playing: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(64.dp)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
    ) {
        Icon(
            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "Pause" else "Play",
            tint = Color.White,
            modifier = Modifier.size(36.dp),
        )
    }
}

@Composable
internal fun InfoSheet(item: MediaItem, isTrash: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var exif by remember(item.id) { mutableStateOf<ExifInfo?>(null) }
    var place by remember(item.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.id) {
        val info = withContext(Dispatchers.IO) { MediaOps.readExif(context, item) }
        exif = info
        info.location?.let { loc -> place = withContext(Dispatchers.IO) { MediaOps.placeName(context, loc) } }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text("Details", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            if (item.dateTaken > 0) {
                InfoRow(Icons.Outlined.CalendarToday, fullDate(item.dateTaken), timeOfDay(item.dateTaken))
            }
            val parts = buildList {
                if (item.width > 0 && item.height > 0) add("${item.width} × ${item.height}")
                if (item.width > 0 && item.height > 0 && !item.isVideo) {
                    val mp = item.width.toLong() * item.height / 1_000_000.0
                    if (mp >= 0.1) add(String.format(java.util.Locale.getDefault(), "%.1f MP", mp))
                }
                add(formatSize(item.size))
                if (item.isVideo) add(formatDuration(item.duration))
            }
            InfoRow(
                if (item.isVideo) Icons.Outlined.Movie else Icons.Outlined.Image,
                item.name,
                parts.joinToString("  •  "),
            )
            exif?.camera?.let { cam ->
                InfoRow(Icons.Outlined.CameraAlt, cam, exif?.settings.orEmpty())
            }
            exif?.location?.let { loc ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        InfoRow(
                            Icons.Outlined.Place,
                            place ?: "Location",
                            String.format(java.util.Locale.US, "%.5f, %.5f", loc.lat, loc.lng),
                        )
                    }
                    TextButton(onClick = { MediaActions.openMap(context, loc.lat, loc.lng) }) { Text("Map") }
                }
            }
            if (item.bucketName.isNotEmpty()) {
                InfoRow(Icons.Outlined.Folder, item.bucketName, "/${item.relativePath}${item.name}")
            }
            InfoRow(Icons.Outlined.Info, "Type", item.mimeType)
            if (isTrash && item.dateExpires > 0) {
                InfoRow(Icons.Outlined.DeleteSweep, "Permanently deleted on", fullDate(item.dateExpires))
            }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
