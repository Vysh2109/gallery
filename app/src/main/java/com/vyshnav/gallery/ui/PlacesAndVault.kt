@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.LatLng
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.MediaOps
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.data.VaultItem
import com.vyshnav.gallery.plural
import com.vyshnav.gallery.ui.theme.LocalImmersiveBars
import com.vyshnav.gallery.util.MediaActions
import com.vyshnav.gallery.util.formatSize
import com.vyshnav.gallery.util.shortDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File

// ---------------- Places ----------------

private data class PlaceGroup(val key: String, val center: LatLng, val items: List<MediaItem>)

@Composable
fun PlacesScreen(state: GalleryState, nav: NavController) {
    val context = LocalContext.current
    val groups = remember(state.media, state.insights) {
        val byId = state.media.associateBy { it.id }
        state.insights.location.entries
            .mapNotNull { (id, loc) -> byId[id]?.let { it to loc } }
            .groupBy { it.second.cellKey }
            .map { (key, list) ->
                PlaceGroup(
                    key,
                    LatLng(list.map { it.second.lat }.average(), list.map { it.second.lng }.average()),
                    list.map { it.first }.sortedByDescending { it.dateTaken },
                )
            }
            .sortedByDescending { it.items.size }
    }
    val names = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(groups) {
        for (g in groups.take(60)) {
            if (names.containsKey(g.key)) continue
            val n = withContext(Dispatchers.IO) { MediaOps.placeName(context, g.center) }
            if (n != null) names[g.key] = n
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Places") },
                navigationIcon = {
                    IconButton(onClick = { nav.safePop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    Icons.Outlined.Map,
                    if (state.insights.scanning) "Finding where your photos were taken…" else "No locations yet",
                    if (state.insights.scanning) "${state.insights.scanned} of ${state.insights.total} photos checked"
                    else "Photos with location info will appear on the map",
                )
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            PhotoMap(
                groups = groups,
                onOpen = { key -> nav.navigate(collectionRoute(Source.Place(key))) },
                modifier = Modifier.fillMaxWidth().height(300.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                item { ScanProgressCard(state) }
                items(groups, key = { it.key }) { g ->
                    val cover = g.items.first()
                    ListItem(
                        headlineContent = { Text(names[g.key] ?: g.key) },
                        supportingContent = { Text("${plural(g.items.size)} · latest ${shortDate(cover.dateTaken)}") },
                        leadingContent = {
                            AsyncImage(
                                model = Thumb(cover.uri, cover.isVideo, cover.dateModified),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                            )
                        },
                        modifier = Modifier.clickable { nav.navigate(collectionRoute(Source.Place(g.key))) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoMap(groups: List<PlaceGroup>, onOpen: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = File(context.filesDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osm_tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }
    LaunchedEffect(groups) {
        mapView.overlays.clear()
        groups.forEach { g ->
            mapView.overlays.add(
                Marker(mapView).apply {
                    position = GeoPoint(g.center.lat, g.center.lng)
                    title = plural(g.items.size)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { _, _ ->
                        onOpen(g.key)
                        true
                    }
                }
            )
        }
        val pts = groups.map { GeoPoint(it.center.lat, it.center.lng) }
        mapView.post {
            if (pts.size == 1) {
                mapView.controller.setZoom(11.0)
                mapView.controller.setCenter(pts[0])
            } else {
                runCatching { mapView.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(pts).increaseByScale(1.3f), false) }
            }
            mapView.invalidate()
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

// ---------------- Locked folder ----------------

@Composable
fun VaultScreen(vm: GalleryViewModel, state: GalleryState, nav: NavController) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun authenticate() {
        if (activity == null) {
            error = "Can't show the fingerprint prompt"
            return
        }
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = BiometricManager.from(context).canAuthenticate(authenticators)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            error = "Set up a screen lock or fingerprint in your phone's Settings to use the Locked folder."
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    error = null
                    vm.setVaultUnlocked(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    error = errString.toString()
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Open Locked folder")
                .setSubtitle("Use your fingerprint or screen lock")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }

    // Lock again whenever the app goes to the background.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.setVaultUnlocked(false)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.vaultUnlocked) {
        if (!state.vaultUnlocked) authenticate()
    }

    if (!state.vaultUnlocked) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Locked folder") },
                    navigationIcon = {
                        IconButton(onClick = { nav.safePop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                )
            },
        ) { padding ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
                Spacer(Modifier.height(16.dp))
                Text("Locked folder", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    error ?: "Photos here are hidden from the rest of your phone and other apps.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { authenticate() }) { Text("Unlock") }
            }
        }
        return
    }

    var selection by remember { mutableStateOf(emptySet<String>()) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf<List<VaultItem>?>(null) }
    val selected = state.vault.filter { it.id in selection }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selection.isEmpty()) "Locked folder" else "${selection.size} selected") },
                navigationIcon = {
                    IconButton(onClick = { if (selection.isEmpty()) nav.safePop() else selection = emptySet() }) {
                        Icon(
                            if (selection.isEmpty()) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (selection.isNotEmpty()) {
                SelectionBar(
                    listOf(
                        BarAction(Icons.Outlined.Restore, "Move out") {
                            vm.restoreFromVault(selected) { MediaActions.toast(context, it) }
                            selection = emptySet()
                        },
                        BarAction(Icons.Outlined.DeleteForever, "Delete") { confirmDelete = selected },
                    )
                )
            }
        },
    ) { padding ->
        if (state.vault.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    Icons.Outlined.Lock,
                    "Nothing locked yet",
                    "Select photos, tap More, then Move to Locked folder",
                )
            }
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(state.vault, key = { it.id }) { item ->
                VaultTile(
                    item = item,
                    selected = item.id in selection,
                    selecting = selection.isNotEmpty(),
                    onClick = {
                        if (selection.isNotEmpty()) {
                            selection = if (item.id in selection) selection - item.id else selection + item.id
                        } else {
                            viewing = state.vault.indexOf(item)
                        }
                    },
                    onLongClick = { selection = selection + item.id },
                )
            }
        }
    }

    viewing?.let { start ->
        VaultViewer(state.vault, start, onClose = { viewing = null })
    }

    confirmDelete?.let { items ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${plural(items.size)} forever?") },
            text = { Text("Items in the Locked folder aren't backed up and can't be recovered after deleting.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteFromVault(items)
                    selection = emptySet()
                    confirmDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultTile(item: VaultItem, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        AsyncImage(
            model = item.file,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(if (selected) 10.dp else 0.dp).clip(RoundedCornerShape(if (selected) 12.dp else 0.dp)),
        )
        if (item.isVideo) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        if (selecting && selected) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(Color.White, RoundedCornerShape(50)),
            )
        }
    }
}

@Composable
private fun VaultViewer(items: List<VaultItem>, start: Int, onClose: () -> Unit) {
    val immersive = LocalImmersiveBars.current
    DisposableEffect(Unit) {
        immersive.value = true
        onDispose { immersive.value = false }
    }
    BackHandler(onBack = onClose)
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (items.size - 1).coerceAtLeast(0))) { items.size }
    var chrome by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { items[it].id }) { page ->
            val v = items[page]
            val asMedia = MediaItem(
                id = v.id.hashCode().toLong(), uri = Uri.fromFile(v.file), name = v.name, mimeType = v.mimeType,
                isVideo = v.isVideo, dateTaken = v.dateTaken, dateModified = v.dateTaken, size = v.size,
                width = 0, height = 0, duration = 0, bucketId = 0, bucketName = "", relativePath = "",
                isFavorite = false, dateExpires = 0,
            )
            if (v.isVideo) VideoPage(asMedia, page == pager.settledPage, chrome, onTap = { chrome = !chrome })
            else ImagePage(asMedia, page == pager.settledPage, onTap = { chrome = !chrome }, onZoomChanged = {}, showThumbnail = false)
        }
        if (chrome) {
            val v = items.getOrNull(pager.currentPage)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).statusBarsPadding().padding(4.dp),
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Column {
                    Text(v?.name.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOfNotNull(v?.let { shortDate(it.dateTaken) }, v?.let { formatSize(it.size) }).joinToString(" · "),
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}
