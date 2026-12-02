package com.vyshnav.gallery.ui.editor

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import com.vyshnav.gallery.R
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.MediaOps
import com.vyshnav.gallery.ui.theme.LocalImmersiveBars
import com.vyshnav.gallery.util.MediaActions
import com.vyshnav.gallery.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Accent = Color(0xFF8AB4F8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(item: MediaItem, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val immersive = LocalImmersiveBars.current
    DisposableEffect(Unit) {
        immersive.value = true
        onDispose { immersive.value = false }
    }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
            prepare()
        }
    }
    var duration by remember { mutableLongStateOf(item.duration.coerceAtLeast(1L)) }
    var position by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(0f..1f) }
    var exporting by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    // Keep playback inside the trimmed range.
    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) duration = player.duration
            position = player.currentPosition
            val end = (range.endInclusive * duration).toLong()
            if (playing && position >= end) {
                player.seekTo((range.start * duration).toLong())
            }
            delay(50)
        }
    }

    fun saveFrame() {
        val at = player.currentPosition
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, item.uri)
                    val frame: Bitmap = retriever.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: return@withContext null
                    MediaOps.saveBitmap(context, frame, MediaOps.editedName(item.name, "frame_${at / 1000}s"), "Pictures/Frames/")
                } catch (e: Exception) {
                    null
                } finally {
                    runCatching { retriever.release() }
                }
            }
            MediaActions.toast(context, if (uri != null) "Frame saved to Pictures/Frames" else "Couldn't save frame")
        }
    }

    fun exportTrim() {
        val startMs = (range.start * duration).toLong()
        val endMs = (range.endInclusive * duration).toLong()
        if (endMs - startMs < 500) {
            MediaActions.toast(context, "Pick a longer section")
            return
        }
        player.pause()
        exporting = true
        progress = 0f
        val out = File(context.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
        val mediaItem = androidx.media3.common.MediaItem.Builder()
            .setUri(item.uri)
            .setClippingConfiguration(
                androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()
        val transformer = Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    scope.launch {
                        val uri = withContext(Dispatchers.IO) {
                            MediaOps.saveFile(context, out, MediaOps.editedName(item.name, "trim", "mp4"), "video/mp4", item.relativePath)
                        }
                        out.delete()
                        exporting = false
                        MediaActions.toast(context, if (uri != null) "Trimmed video saved" else "Couldn't save video")
                        if (uri != null) onClose()
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    out.delete()
                    exporting = false
                    MediaActions.toast(context, "Trim failed: ${exportException.errorCodeName}")
                }
            })
            .build()
        transformer.start(mediaItem, out.absolutePath)
        scope.launch {
            val holder = ProgressHolder()
            while (exporting) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress = holder.progress / 100f
                delay(200)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF0E0E10))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White) }
            Text("Trim video", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Button(onClick = { exportTrim() }, enabled = !exporting, modifier = Modifier.padding(end = 8.dp)) { Text("Save copy") }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.player_view, null) as PlayerView).also { it.player = player }
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(
                onClick = {
                    if (playing) {
                        player.pause()
                    } else {
                        val start = (range.start * duration).toLong()
                        val end = (range.endInclusive * duration).toLong()
                        if (player.currentPosition !in start until end) player.seekTo(start)
                        player.play()
                    }
                },
                modifier = Modifier.align(Alignment.Center).size(64.dp).background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape),
            ) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
        }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            if (exporting) {
                Text("Saving… ${(progress * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
            }
            Text("Position ${formatDuration(position)}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { player.seekTo((it * duration).toLong()) },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Start ${formatDuration((range.start * duration).toLong())}", color = Accent, style = MaterialTheme.typography.labelLarge)
                Text(
                    "Length ${formatDuration(((range.endInclusive - range.start) * duration).toLong())}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text("End ${formatDuration((range.endInclusive * duration).toLong())}", color = Accent, style = MaterialTheme.typography.labelLarge)
            }
            RangeSlider(
                value = range,
                onValueChange = { r ->
                    val startChanged = r.start != range.start
                    range = r
                    player.seekTo(((if (startChanged) r.start else r.endInclusive) * duration).toLong())
                },
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = { saveFrame() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Save this frame as a photo")
            }
        }
    }
}
