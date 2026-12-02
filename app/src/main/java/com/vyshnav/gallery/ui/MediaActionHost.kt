@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.content.IntentSender
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.MediaOps
import com.vyshnav.gallery.data.Thumb
import com.vyshnav.gallery.plural
import com.vyshnav.gallery.util.MediaActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All the photo actions that need system permission prompts, dialogs or background work. */
class MediaActionController internal constructor(
    private val vm: GalleryViewModel,
    private val launch: (IntentSender, (Boolean) -> Unit) -> Unit,
    private val toast: (String) -> Unit,
    private val showTrashUndo: (List<android.net.Uri>) -> Unit,
    private val openAlbumPicker: (List<MediaItem>, Boolean) -> Unit,
    private val openRename: (MediaItem) -> Unit,
    private val shareClean: (List<MediaItem>) -> Unit,
    private val slideshow: (List<Long>) -> Unit,
) {
    private fun request(build: () -> IntentSender, onResult: (Boolean) -> Unit) {
        val sender = runCatching(build).getOrNull()
        if (sender == null) toast("This action isn't available") else launch(sender, onResult)
    }

    fun trash(items: List<MediaItem>, onDone: () -> Unit = {}) {
        val uris = items.map { it.uri }
        if (uris.isEmpty()) return
        request({ vm.trashRequest(uris, true) }) { ok ->
            if (ok) {
                onDone()
                vm.refresh()
                showTrashUndo(uris)
            }
        }
    }

    fun restore(items: List<MediaItem>, onDone: () -> Unit = {}) {
        request({ vm.trashRequest(items.map { it.uri }, false) }) { ok -> if (ok) { onDone(); vm.refresh() } }
    }

    fun deleteForever(items: List<MediaItem>, onDone: () -> Unit = {}) {
        request({ vm.deleteRequest(items.map { it.uri }) }) { ok -> if (ok) { onDone(); vm.refresh() } }
    }

    fun favorite(items: List<MediaItem>, favorite: Boolean, onDone: () -> Unit = {}) {
        request({ vm.favoriteRequest(items.map { it.uri }, favorite) }) { ok -> if (ok) { onDone(); vm.refresh() } }
    }

    fun moveToAlbum(items: List<MediaItem>) = openAlbumPicker(items, true)
    fun copyToAlbum(items: List<MediaItem>) = openAlbumPicker(items, false)
    fun rename(item: MediaItem) = openRename(item)
    fun shareWithoutLocation(items: List<MediaItem>) = shareClean(items)
    fun startSlideshow(items: List<MediaItem>) = slideshow(items.map { it.id })

    internal fun doMove(items: List<MediaItem>, path: String, onDone: () -> Unit) {
        request({ vm.writeRequest(items.map { it.uri }) }) { ok ->
            if (ok) vm.moveTo(items, path) { toast(it); onDone() }
        }
    }

    internal fun doCopy(items: List<MediaItem>, path: String, onDone: () -> Unit) {
        vm.copyTo(items, path) { toast(it); onDone() }
    }

    internal fun doRename(item: MediaItem, name: String) {
        request({ vm.writeRequest(listOf(item.uri)) }) { ok ->
            if (ok) vm.rename(item, name) { toast(it) }
        }
    }

    /** Moves items into the fingerprint-locked folder (copy, then delete the originals). */
    fun moveToLockedFolder(items: List<MediaItem>, onDone: () -> Unit = {}) {
        if (items.isEmpty()) return
        toast("Moving ${plural(items.size)} to Locked folder…")
        vm.copyIntoVault(items) { ids ->
            if (ids.isEmpty()) {
                toast("Couldn't move to Locked folder")
                return@copyIntoVault
            }
            request({ vm.deleteRequest(items.map { it.uri }) }) { ok ->
                vm.finishVaultMove(ids, ok)
                if (ok) {
                    onDone()
                    toast("Moved ${plural(ids.size)} to Locked folder")
                }
            }
        }
    }
}

private class PendingRequest(val onResult: (Boolean) -> Unit)

@Composable
fun rememberMediaActionController(
    vm: GalleryViewModel,
    state: GalleryState,
    snackbar: SnackbarHostState? = null,
    onSlideshow: (List<Long>) -> Unit = {},
): MediaActionController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feel = rememberHaptics()
    var pending by remember { mutableStateOf<PendingRequest?>(null) }
    val launcher = rememberIntentSenderLauncher { ok ->
        val p = pending
        pending = null
        if (ok) feel.confirm()
        p?.onResult?.invoke(ok)
    }
    val undoLauncher = rememberIntentSenderLauncher { ok -> if (ok) vm.refresh() }

    var picker by remember { mutableStateOf<Pair<List<MediaItem>, Boolean>?>(null) }
    var renaming by remember { mutableStateOf<MediaItem?>(null) }
    val slideshowCb by rememberUpdatedState(onSlideshow)

    val controller = remember(vm, snackbar) {
        MediaActionController(
            vm = vm,
            launch = { sender, onResult ->
                pending = PendingRequest(onResult)
                launcher(sender)
            },
            toast = { MediaActions.toast(context, it) },
            showTrashUndo = { uris ->
                if (snackbar != null) {
                    scope.launch {
                        val r = snackbar.showSnackbar(
                            if (uris.size == 1) "Moved to trash" else "${uris.size} items moved to trash",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Short,
                        )
                        if (r == SnackbarResult.ActionPerformed) {
                            runCatching { vm.trashRequest(uris, false) }.getOrNull()?.let(undoLauncher)
                        }
                    }
                }
            },
            openAlbumPicker = { items, move -> picker = items to move },
            openRename = { renaming = it },
            shareClean = { items ->
                scope.launch {
                    val uris = withContext(Dispatchers.IO) { MediaOps.cleanCopies(context, items) }
                    if (uris.isEmpty()) MediaActions.toast(context, "Couldn't prepare files")
                    else MediaActions.shareUris(context, uris, items)
                }
            },
            slideshow = { ids -> slideshowCb(ids) },
        )
    }

    picker?.let { (items, move) ->
        AlbumPickerSheet(
            state = state,
            title = if (move) "Move ${plural(items.size)} to" else "Copy ${plural(items.size)} to",
            onDismiss = { picker = null },
            onPick = { path ->
                picker = null
                if (move) controller.doMove(items, path) {} else controller.doCopy(items, path) {}
            },
        )
    }
    renaming?.let { item ->
        RenameDialog(
            item = item,
            onDismiss = { renaming = null },
            onRename = { name ->
                renaming = null
                controller.doRename(item, name)
            },
        )
    }
    return controller
}

@Composable
private fun AlbumPickerSheet(
    state: GalleryState,
    title: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            if (creating) {
                Column(Modifier.padding(horizontal = 24.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Album name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        TextButton(onClick = { creating = false }) { Text("Cancel") }
                        Button(
                            enabled = newName.isNotBlank(),
                            onClick = { onPick("Pictures/${newName.trim().replace('/', '_')}/") },
                        ) { Text("Create") }
                    }
                }
            } else {
                ListItem(
                    headlineContent = { Text("New album") },
                    leadingContent = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                    modifier = Modifier.clickable { creating = true },
                )
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(state.albums.filter { it.relativePath.isNotEmpty() }, key = { it.id }) { album ->
                    ListItem(
                        headlineContent = { Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(album.relativePath, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = {
                            AsyncImage(
                                model = Thumb(album.cover.uri, album.cover.isVideo, album.cover.dateModified),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                            )
                        },
                        modifier = Modifier.clickable { onPick(album.relativePath) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RenameDialog(item: MediaItem, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf(item.name.substringBeforeLast('.')) }
    val ext = item.name.substringAfterLast('.', "")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                suffix = { if (ext.isNotEmpty()) Text(".$ext") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onRename(name) }) { Text("Rename") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

