package com.vyshnav.gallery.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Rotate90DegreesCcw
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.animation.togetherWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vyshnav.gallery.data.MediaItem
import com.vyshnav.gallery.data.MediaOps
import com.vyshnav.gallery.ui.theme.LocalImmersiveBars
import com.vyshnav.gallery.util.MediaActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private data class PreviewInput(val staged: Bitmap?, val crop: Rect01, val adjust: Adjust, val filter: Filter)

private enum class Tab(val label: String, val icon: ImageVector) {
    CROP("Crop", Icons.Outlined.Crop),
    ADJUST("Adjust", Icons.Outlined.Tune),
    FILTERS("Filters", Icons.Outlined.PhotoFilter),
    MARKUP("Markup", Icons.Outlined.Draw),
}

private enum class Aspect(val label: String, val ratio: Float?) {
    FREE("Free", null), ORIGINAL("Original", -1f), SQUARE("1:1", 1f), R4_3("4:3", 4f / 3f),
    R3_4("3:4", 3f / 4f), R16_9("16:9", 16f / 9f), R9_16("9:16", 9f / 16f),
}

private enum class Tool { PEN, HIGHLIGHTER, TEXT }

private val PALETTE = listOf(
    Color.White, Color.Black, Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835),
    Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFFEC407A),
)

private val EditorBg = Color(0xFF0E0E10)
private val Accent = Color(0xFF8AB4F8)

@Composable
fun EditorScreen(item: MediaItem, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val immersive = LocalImmersiveBars.current
    val feel = com.vyshnav.gallery.ui.rememberHaptics()
    DisposableEffect(Unit) {
        immersive.value = true
        onDispose { immersive.value = false }
    }

    var base by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        val full = withContext(Dispatchers.IO) { EditPipeline.load(context, item.uri, 1600) }
        if (full == null) failed = true else base = full
    }

    var tab by remember { mutableStateOf(Tab.ADJUST) }
    var geometry by remember { mutableStateOf(Geometry()) }
    var adjust by remember { mutableStateOf(Adjust()) }
    var filter by remember { mutableStateOf(Filter.ORIGINAL) }
    var adjustKind by remember { mutableStateOf(AdjustKind.BRIGHTNESS) }
    var aspect by remember { mutableStateOf(Aspect.FREE) }
    val marks = remember { mutableStateListOf<Mark>() }
    var tool by remember { mutableStateOf(Tool.PEN) }
    var penColor by remember { mutableStateOf(Color(0xFFE53935)) }
    var penSize by remember { mutableFloatStateOf(0.012f) }
    var comparing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var askText by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }

    val edited = geometry != Geometry() || adjust != Adjust() || filter != Filter.ORIGINAL || marks.isNotEmpty()
    BackHandler { if (edited) confirmExit = true else onClose() }

    // Rotated / straightened image (before crop) and the final preview.
    var staged by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    // Live preview. It works on a screen-sized copy, and each render always finishes;
    // while one is running, newer slider positions are merged so the next render jumps
    // straight to the latest value. (Cancelling on every change meant nothing ever
    // finished while a finger was still moving.)
    val small = remember(base) { base?.let { EditPipeline.scaled(it, 1080) } }
    LaunchedEffect(small) {
        val src = small ?: return@LaunchedEffect
        snapshotFlow { geometry.copy(crop = Rect01()) }
            .conflate()
            .collect { g -> staged = withContext(Dispatchers.Default) { EditPipeline.geometry(src, g) } }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { PreviewInput(staged, geometry.crop, adjust, filter) }
            .conflate()
            .collect { input ->
                val s = input.staged ?: return@collect
                preview = withContext(Dispatchers.Default) {
                    EditPipeline.color(EditPipeline.crop(s, input.crop), input.adjust, input.filter)
                }
            }
    }

    // Small previews for the filter strip.
    var filterThumbs by remember { mutableStateOf<Map<Filter, Bitmap>>(emptyMap()) }
    LaunchedEffect(base) {
        val b = base ?: return@LaunchedEffect
        filterThumbs = withContext(Dispatchers.Default) {
            val small = EditPipeline.scaled(b, 160)
            Filter.entries.associateWith { EditPipeline.color(small, Adjust(), it) }
        }
    }

    fun save() {
        saving = true
        scope.launch {
            val uri = withContext(Dispatchers.Default) {
                val full = EditPipeline.load(context, item.uri, 4096) ?: return@withContext null
                val out = EditPipeline.full(full, geometry, adjust, filter, marks.toList())
                MediaOps.saveBitmap(context, out, MediaOps.editedName(item.name, "edited"), item.relativePath)
            }
            saving = false
            if (uri != null) {
                MediaActions.toast(context, "Saved as a copy")
                onClose()
            } else {
                MediaActions.toast(context, "Couldn't save")
            }
        }
    }

    Column(Modifier.fillMaxSize().background(EditorBg)) {
        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            IconButton(onClick = { if (edited) confirmExit = true else onClose() }) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                geometry = Geometry(); adjust = Adjust(); filter = Filter.ORIGINAL; marks.clear(); aspect = Aspect.FREE
            }, enabled = edited) {
                Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset", tint = if (edited) Color.White else Color.Gray)
            }
            // Press and hold to compare with the original.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            comparing = true
                            do {
                                val e = awaitPointerEvent()
                            } while (e.changes.any { it.pressed })
                            comparing = false
                        }
                    },
            ) {
                Icon(Icons.Outlined.Compare, contentDescription = "Hold to compare", tint = if (comparing) Accent else Color.White)
            }
            Button(
                onClick = { save() },
                enabled = edited && !saving && base != null,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp),
            ) { Text("Save copy") }
        }

        // Image area
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            val density = LocalDensity.current
            val cw = constraints.maxWidth.toFloat()
            val ch = constraints.maxHeight.toFloat()
            val shown: Bitmap? = when {
                comparing -> base
                tab == Tab.CROP -> staged
                else -> preview
            }
            when {
                failed -> Text("Can't edit this file", color = Color.White, modifier = Modifier.align(Alignment.Center))
                shown == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> {
                    val s = min(cw / shown.width, ch / shown.height)
                    val dw = shown.width * s
                    val dh = shown.height * s
                    val rect = Rect(Offset((cw - dw) / 2, (ch - dh) / 2), Size(dw, dh))
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!comparing && tab == Tab.CROP) {
                        CropOverlay(
                            rect = rect,
                            crop = geometry.crop,
                            ratio = aspect.ratio?.let { if (it < 0) shown.width.toFloat() / shown.height else it },
                            imageAspect = shown.width.toFloat() / shown.height,
                            onCrop = { geometry = geometry.copy(crop = it) },
                        )
                    }
                    if (!comparing && tab != Tab.CROP) {
                        MarkupLayer(
                            rect = rect,
                            marks = marks,
                            drawing = tab == Tab.MARKUP && tool != Tool.TEXT,
                            tool = tool,
                            color = penColor,
                            penSize = penSize,
                            densityScale = density.density,
                        )
                    }
                }
            }
            if (saving) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        // Tool panel
        androidx.compose.animation.AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(240)) { if (forward) it / 4 else -it / 4 } +
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240))) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(200)) { if (forward) -it / 4 else it / 4 } +
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)))
            },
            label = "toolPanel",
            modifier = Modifier.fillMaxWidth().height(150.dp),
        ) { shownTab ->
            Column(Modifier.fillMaxWidth()) {
            when (shownTab) {
                Tab.CROP -> CropPanel(
                    geometry = geometry,
                    aspect = aspect,
                    onAspect = { a ->
                        aspect = a
                        val img = staged
                        geometry = geometry.copy(
                            crop = if (a.ratio == null || img == null) Rect01()
                            else fitAspect(
                                if (a.ratio < 0) img.width.toFloat() / img.height else a.ratio,
                                img.width.toFloat() / img.height,
                            ),
                        )
                    },
                    onRotate = { geometry = geometry.copy(rotation = (geometry.rotation + 270) % 360, crop = Rect01()) },
                    onFlip = { geometry = geometry.copy(flipH = !geometry.flipH) },
                    onStraighten = { geometry = geometry.copy(straighten = it) },
                )
                Tab.ADJUST -> AdjustPanel(adjust, adjustKind, { adjustKind = it }, { adjust = it })
                Tab.FILTERS -> FilterPanel(filter, filterThumbs) { feel.tick(); filter = it }
                Tab.MARKUP -> MarkupPanel(
                    tool = tool,
                    onTool = {
                        tool = it
                        if (it == Tool.TEXT) askText = true
                    },
                    color = penColor,
                    onColor = { penColor = it },
                    size = penSize,
                    onSize = { penSize = it },
                    canUndo = marks.isNotEmpty(),
                    onUndo = { if (marks.isNotEmpty()) marks.removeAt(marks.lastIndex) },
                )
            }
            }
        }

        // Tabs
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp),
        ) {
            Tab.entries.forEach { t ->
                val selected = t == tab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { if (tab != t) feel.tick(); tab = t }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = 56.dp, height = 30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (selected) Accent.copy(alpha = 0.25f) else Color.Transparent),
                    ) {
                        Icon(t.icon, contentDescription = null, tint = if (selected) Accent else Color.White)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(t.label, color = if (selected) Accent else Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    if (askText) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askText = false; tool = Tool.PEN },
            title = { Text("Add text") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = false, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    marks.add(Mark.TextMark(text.trim(), 0.5f, 0.5f, penColor.toArgb(), 0.07f))
                    askText = false
                    tool = Tool.TEXT
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { askText = false; tool = Tool.PEN }) { Text("Cancel") } },
        )
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Discard edits?") },
            text = { Text("Your changes haven't been saved.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Keep editing") } },
        )
    }
}

/** Largest centered crop rect with the given pixel aspect ratio. */
private fun fitAspect(ratio: Float, imageAspect: Float): Rect01 {
    // In normalized units, width/height = ratio / imageAspect.
    val nr = ratio / imageAspect
    return if (nr >= 1f) {
        val h = 1f / nr
        Rect01(0f, (1 - h) / 2, 1f, (1 + h) / 2)
    } else {
        val w = nr
        Rect01((1 - w) / 2, 0f, (1 + w) / 2, 1f)
    }
}

@Composable
private fun CropOverlay(
    rect: Rect,
    crop: Rect01,
    ratio: Float?,
    imageAspect: Float,
    onCrop: (Rect01) -> Unit,
) {
    val handle = with(LocalDensity.current) { 28.dp.toPx() }
    var current by remember { mutableStateOf(crop) }
    LaunchedEffect(crop) { current = crop }
    var mode by remember { mutableIntStateOf(0) }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(rect, ratio) {
                detectDragGestures(
                    onDragStart = { p ->
                        val c = current
                        val l = rect.left + c.l * rect.width
                        val t = rect.top + c.t * rect.height
                        val r = rect.left + c.r * rect.width
                        val b = rect.top + c.b * rect.height
                        fun near(x: Float, y: Float) = abs(p.x - x) < handle && abs(p.y - y) < handle
                        mode = when {
                            near(l, t) -> 2
                            near(r, t) -> 3
                            near(l, b) -> 4
                            near(r, b) -> 5
                            ratio == null && abs(p.x - l) < handle && p.y in t..b -> 6
                            ratio == null && abs(p.y - t) < handle && p.x in l..r -> 7
                            ratio == null && abs(p.x - r) < handle && p.y in t..b -> 8
                            ratio == null && abs(p.y - b) < handle && p.x in l..r -> 9
                            p.x in l..r && p.y in t..b -> 1
                            else -> 0
                        }
                    },
                    onDragEnd = { onCrop(current); mode = 0 },
                    onDragCancel = { onCrop(current); mode = 0 },
                    onDrag = { change, d ->
                        change.consume()
                        current = dragCrop(current, mode, d.x / rect.width, d.y / rect.height, ratio, imageAspect)
                    },
                )
            }
    ) {
        val c = current
        val l = rect.left + c.l * rect.width
        val t = rect.top + c.t * rect.height
        val r = rect.left + c.r * rect.width
        val b = rect.top + c.b * rect.height
        val dim = Color.Black.copy(alpha = 0.55f)
        drawRect(dim, Offset(rect.left, rect.top), Size(rect.width, t - rect.top))
        drawRect(dim, Offset(rect.left, b), Size(rect.width, rect.bottom - b))
        drawRect(dim, Offset(rect.left, t), Size(l - rect.left, b - t))
        drawRect(dim, Offset(r, t), Size(rect.right - r, b - t))
        // Rule of thirds
        val gridColor = Color.White.copy(alpha = if (mode != 0) 0.6f else 0.3f)
        for (i in 1..2) {
            val x = l + (r - l) * i / 3
            val y = t + (b - t) * i / 3
            drawLine(gridColor, Offset(x, t), Offset(x, b), strokeWidth = 1.dp.toPx())
            drawLine(gridColor, Offset(l, y), Offset(r, y), strokeWidth = 1.dp.toPx())
        }
        drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(1.5.dp.toPx()))
        val len = 18.dp.toPx()
        val w = 4.dp.toPx()
        listOf(Offset(l, t) to Offset(1f, 1f), Offset(r, t) to Offset(-1f, 1f), Offset(l, b) to Offset(1f, -1f), Offset(r, b) to Offset(-1f, -1f))
            .forEach { (p, dir) ->
                drawLine(Color.White, p, Offset(p.x + len * dir.x, p.y), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(Color.White, p, Offset(p.x, p.y + len * dir.y), strokeWidth = w, cap = StrokeCap.Round)
            }
    }
}

private fun dragCrop(c: Rect01, mode: Int, dx: Float, dy: Float, ratio: Float?, imageAspect: Float): Rect01 {
    val minS = 0.08f
    if (mode == 1) {
        val nl = (c.l + dx).coerceIn(0f, 1f - c.w)
        val nt = (c.t + dy).coerceIn(0f, 1f - c.h)
        return Rect01(nl, nt, nl + c.w, nt + c.h)
    }
    var l = c.l; var t = c.t; var r = c.r; var b = c.b
    when (mode) {
        2 -> { l += dx; t += dy }
        3 -> { r += dx; t += dy }
        4 -> { l += dx; b += dy }
        5 -> { r += dx; b += dy }
        6 -> l += dx
        7 -> t += dy
        8 -> r += dx
        9 -> b += dy
        else -> return c
    }
    l = l.coerceIn(0f, c.r - minS); r = r.coerceIn(c.l + minS, 1f)
    t = t.coerceIn(0f, c.b - minS); b = b.coerceIn(c.t + minS, 1f)
    if (ratio != null && mode in 2..5) {
        // Keep the aspect: derive height from width, anchored at the opposite corner.
        val nr = ratio / imageAspect
        var w = r - l
        var h = w / nr
        val maxH = if (mode == 2 || mode == 3) c.b else 1f - c.t
        if (h > maxH) { h = maxH; w = h * nr }
        when (mode) {
            2 -> { l = c.r - w; t = c.b - h; r = c.r; b = c.b }
            3 -> { r = c.l + w; t = c.b - h; l = c.l; b = c.b }
            4 -> { l = c.r - w; b = c.t + h; r = c.r; t = c.t }
            5 -> { r = c.l + w; b = c.t + h; l = c.l; t = c.t }
        }
        if (l < 0f || r > 1f || t < 0f || b > 1f) return c
    }
    return Rect01(l, t, r, b)
}

@Composable
private fun MarkupLayer(
    rect: Rect,
    marks: MutableList<Mark>,
    drawing: Boolean,
    tool: Tool,
    color: Color,
    penSize: Float,
    densityScale: Float,
) {
    var live by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .then(
                    if (drawing) Modifier.pointerInput(rect, tool, color, penSize) {
                        fun norm(o: Offset) = ((o.x - rect.left) / rect.width).coerceIn(0f, 1f) to
                            ((o.y - rect.top) / rect.height).coerceIn(0f, 1f)
                        detectDragGestures(
                            onDragStart = { live = listOf(norm(it)) },
                            onDrag = { change, _ ->
                                change.consume()
                                live = live + norm(change.position)
                            },
                            onDragEnd = {
                                if (live.isNotEmpty()) {
                                    val hl = tool == Tool.HIGHLIGHTER
                                    marks.add(Mark.Stroke(live, color.toArgb(), if (hl) penSize * 2.5f else penSize, hl))
                                }
                                live = emptyList()
                            },
                            onDragCancel = { live = emptyList() },
                        )
                    } else Modifier
                )
        ) {
            fun drawStroke(points: List<Pair<Float, Float>>, c: Color, widthFrac: Float, highlighter: Boolean) {
                if (points.isEmpty()) return
                val path = Path()
                points.forEachIndexed { i, (x, y) ->
                    val px = rect.left + x * rect.width
                    val py = rect.top + y * rect.height
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                if (points.size == 1) path.lineTo(rect.left + points[0].first * rect.width + 0.1f, rect.top + points[0].second * rect.height)
                drawPath(
                    path,
                    c.copy(alpha = if (highlighter) 0.43f else 1f),
                    style = Stroke(widthFrac * rect.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            marks.forEach { m ->
                if (m is Mark.Stroke) drawStroke(m.points, Color(m.color), m.widthFrac, m.highlighter)
            }
            if (live.isNotEmpty()) {
                val hl = tool == Tool.HIGHLIGHTER
                drawStroke(live, color, if (hl) penSize * 2.5f else penSize, hl)
            }
        }

        // Text marks can be dragged around.
        marks.forEachIndexed { index, m ->
            if (m is Mark.TextMark) {
                val fontPx = m.sizeFrac * rect.width
                Text(
                    m.text,
                    style = TextStyle(
                        color = Color(m.color),
                        fontSize = with(density) { fontPx.toSp() },
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, fontPx * 0.03f), fontPx * 0.06f),
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = rect.left + m.x * rect.width - size.width / 2
                            translationY = rect.top + m.y * rect.height - size.height / 2
                        }
                        .pointerInput(index, rect) {
                            detectDragGestures { change, d ->
                                change.consume()
                                val cur = marks.getOrNull(index) as? Mark.TextMark ?: return@detectDragGestures
                                marks[index] = cur.copy(
                                    x = (cur.x + d.x / rect.width).coerceIn(0f, 1f),
                                    y = (cur.y + d.y / rect.height).coerceIn(0f, 1f),
                                )
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun CropPanel(
    geometry: Geometry,
    aspect: Aspect,
    onAspect: (Aspect) -> Unit,
    onRotate: () -> Unit,
    onFlip: () -> Unit,
    onStraighten: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Straighten", color = Color.White, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Text(
                String.format(java.util.Locale.US, "%+.1f°", geometry.straighten),
                color = Accent,
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRotate) {
                Icon(Icons.Outlined.Rotate90DegreesCcw, contentDescription = "Rotate", tint = Color.White)
            }
            IconButton(onClick = onFlip) {
                Icon(Icons.Outlined.Flip, contentDescription = "Flip", tint = Color.White)
            }
        }
        Slider(
            value = geometry.straighten,
            onValueChange = { onStraighten((it * 2).roundToInt() / 2f) },
            valueRange = -45f..45f,
            colors = editorSliderColors(),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            Aspect.entries.forEach { a ->
                FilterChip(selected = a == aspect, onClick = { onAspect(a) }, label = { Text(a.label) })
            }
        }
    }
}

@Composable
private fun AdjustPanel(
    adjust: Adjust,
    kind: AdjustKind,
    onKind: (AdjustKind) -> Unit,
    onAdjust: (Adjust) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        val value = kind.get(adjust)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(kind.label, color = Color.White, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text("${(value * 100).roundToInt()}", color = Accent, style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            value = value,
            onValueChange = { onAdjust(kind.set(adjust, if (abs(it) < 0.03f) 0f else it)) },
            valueRange = kind.min..1f,
            colors = editorSliderColors(),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            AdjustKind.entries.forEach { k ->
                val changed = k.get(adjust) != 0f
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onKind(k) }.padding(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (k == kind) Accent else Color.White.copy(alpha = 0.1f))
                            .then(if (changed && k != kind) Modifier.border(2.dp, Accent, CircleShape) else Modifier),
                    ) {
                        Text(
                            if (changed) "${(k.get(adjust) * 100).roundToInt()}" else k.label.take(2),
                            color = if (k == kind) Color.Black else Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(k.label, color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun FilterPanel(selected: Filter, thumbs: Map<Filter, Bitmap>, onFilter: (Filter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Filter.entries.forEach { f ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onFilter(f) }) {
                val thumb = thumbs[f]
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.1f))
                        .then(if (f == selected) Modifier.border(3.dp, Accent, RoundedCornerShape(12.dp)) else Modifier),
                ) {
                    if (thumb != null) {
                        Image(thumb.asImageBitmap(), contentDescription = f.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(f.label, color = if (f == selected) Accent else Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MarkupPanel(
    tool: Tool,
    onTool: (Tool) -> Unit,
    color: Color,
    onColor: (Color) -> Unit,
    size: Float,
    onSize: (Float) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(
                Triple(Tool.PEN, Icons.Outlined.Brush, "Pen"),
                Triple(Tool.HIGHLIGHTER, Icons.Outlined.Highlight, "Highlighter"),
                Triple(Tool.TEXT, Icons.Outlined.FormatColorText, "Text"),
            ).forEach { (t, icon, label) ->
                FilterChip(
                    selected = tool == t,
                    onClick = { onTool(t) },
                    label = { Text(label) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (canUndo) Color.White else Color.Gray)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        ) {
            PALETTE.forEach { c ->
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(if (c == color) 3.dp else 1.dp, if (c == color) Accent else Color.White.copy(alpha = 0.4f), CircleShape)
                        .clickable { onColor(c) }
                )
            }
        }
        Slider(
            value = size,
            onValueChange = onSize,
            valueRange = 0.004f..0.04f,
            colors = editorSliderColors(),
        )
    }
}

@Composable
private fun editorSliderColors() = SliderDefaults.colors(
    thumbColor = Accent,
    activeTrackColor = Accent,
    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
)
