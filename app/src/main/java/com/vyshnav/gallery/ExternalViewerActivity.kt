package com.vyshnav.gallery

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.Prefs
import com.vyshnav.gallery.ui.ActionButton
import com.vyshnav.gallery.ui.ImagePage
import com.vyshnav.gallery.ui.InfoSheet
import com.vyshnav.gallery.ui.VIEWER_BAR_HEIGHT
import com.vyshnav.gallery.ui.VideoPage
import com.vyshnav.gallery.ui.theme.GalleryTheme
import com.vyshnav.gallery.ui.theme.LocalImmersiveBars
import com.vyshnav.gallery.util.MediaActions

/** Opens a single photo or video sent from another app ("Open with Gallery"). */
class ExternalViewerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val item = intent?.let { describe(this, it) }
        if (item == null) {
            MediaActions.toast(this, "Can't open this file")
            finish()
            return
        }
        val prefs = Prefs(this)
        setContent {
            GalleryTheme(prefs.themeMode, prefs.dynamicColor) {
                ExternalViewer(item, onBack = { finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }
}

private fun describe(context: Context, intent: Intent): MediaItem? {
    val uri: Uri = intent.data ?: return null
    val resolver = context.contentResolver
    val mime = intent.type?.takeIf { !it.endsWith("/*") }
        ?: runCatching { resolver.getType(uri) }.getOrNull()
        ?: intent.type
        ?: "image/*"

    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "File"
    var size = 0L
    var dateTaken = 0L
    var width = 0
    var height = 0
    var duration = 0L
    if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
        runCatching {
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    fun col(n: String) = c.getColumnIndex(n)
                    col(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { i -> c.getString(i)?.let { name = it } }
                    col(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                    col(MediaStore.MediaColumns.DATE_TAKEN).takeIf { it >= 0 }?.let { dateTaken = c.getLong(it) }
                    if (dateTaken <= 0) {
                        col(MediaStore.MediaColumns.DATE_MODIFIED).takeIf { it >= 0 }?.let { dateTaken = c.getLong(it) * 1000L }
                    }
                    col(MediaStore.MediaColumns.WIDTH).takeIf { it >= 0 }?.let { width = c.getInt(it) }
                    col(MediaStore.MediaColumns.HEIGHT).takeIf { it >= 0 }?.let { height = c.getInt(it) }
                    col(MediaStore.MediaColumns.DURATION).takeIf { it >= 0 }?.let { duration = c.getLong(it) }
                }
            }
        }
    }

    return MediaItem(
        id = uri.hashCode().toLong(),
        uri = uri,
        name = name,
        mimeType = mime,
        isVideo = mime.startsWith("video/"),
        dateTaken = dateTaken,
        dateModified = dateTaken,
        size = size,
        width = width,
        height = height,
        duration = duration,
        bucketId = 0L,
        bucketName = "",
        relativePath = "",
        isFavorite = false,
        dateExpires = 0L,
    )
}

@Composable
private fun ExternalViewer(item: MediaItem, onBack: () -> Unit) {
    val context = LocalContext.current
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val view = LocalView.current
    val controller = remember(view) {
        (context as? ComponentActivity)?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    val immersive = LocalImmersiveBars.current
    LaunchedEffect(Unit) { immersive.value = true }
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

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (item.isVideo) {
            VideoPage(item, isCurrent = true, chrome = chrome, onTap = { chrome = !chrome })
        } else {
            ImagePage(
                item = item,
                isCurrent = true,
                onTap = { chrome = !chrome },
                onZoomChanged = {},
                showThumbnail = false,
            )
        }

        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn(),
            exit = fadeOut(),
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
                    Text(
                        item.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = Color.White)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (!item.isVideo) {
                                DropdownMenuItem(text = { Text("Set as…") }, onClick = {
                                    menu = false
                                    MediaActions.setAs(context, item)
                                })
                            }
                            DropdownMenuItem(text = { Text("Open with…") }, onClick = {
                                menu = false
                                MediaActions.openWith(context, item)
                            })
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn(),
            exit = fadeOut(),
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
                    ActionButton(Icons.Outlined.Share, "Share", { MediaActions.share(context, listOf(item)) }, Color.White)
                    ActionButton(Icons.Outlined.Edit, "Edit", { MediaActions.edit(context, item) }, Color.White)
                    ActionButton(Icons.Outlined.Info, "Details", { showInfo = true }, Color.White)
                }
            }
        }
    }

    if (showInfo) InfoSheet(item, isTrash = false, onDismiss = { showInfo = false })
}
