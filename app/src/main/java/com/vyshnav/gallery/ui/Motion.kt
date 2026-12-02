package com.vyshnav.gallery.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Small, consistent haptics. Uses the richer Android 14+ effects when available. */
class Haptics(private val view: View) {
    /** A light tick, for things like each photo added while drag-selecting. */
    fun tick() {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            else HapticFeedbackConstants.CLOCK_TICK
        )
    }

    /** A crisper click, for crossing a threshold or changing a setting. */
    fun click() {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
            else HapticFeedbackConstants.CONTEXT_CLICK
        )
    }

    fun longPress() {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** An action finished (deleted, saved, favorited). */
    fun confirm() {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    fun reject() {
        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}

/** Scales an element down slightly while it is pressed, with a soft spring back. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressedScale: Float = 0.95f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Clickable with ripple, a press-down scale, and an optional long press with haptics. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bouncyClickable(
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    return this
        .pressScale(interaction, pressedScale)
        .combinedClickable(
            interactionSource = interaction,
            indication = ripple(),
            onClick = onClick,
            onLongClick = onLongClick?.let { lc -> { haptics.longPress(); lc() } },
        )
}

// ---------------- Logo ----------------

/** The petal shape, pointing up, in a 108x108 box centered on (54, 54). Same as the launcher icon. */
private const val PETAL_PATH =
    "M53.90,50.77 L47.87,32.64 Q46.41,28.27 50.82,26.94 L58.03,24.76 Q62.43,23.42 63.98,27.75 " +
        "L67.72,38.18 Q68.87,41.38 66.13,43.40 L55.47,51.27 Q54.35,52.10 53.90,50.77 Z"

private val PETAL_COLORS = listOf(
    Color(0xFFFF6A88) to Color(0xFFFF3D2E),
    Color(0xFFFF8A3D) to Color(0xFFFFD23F),
    Color(0xFF2BD67B) to Color(0xFF12B886),
    Color(0xFF25D0F0) to Color(0xFF2E6BFF),
    Color(0xFFD35CFF) to Color(0xFF7B4DFF),
)

/**
 * The Gallery logo. Petals bloom in one after another; change [replayKey] to play it again
 * (for example when the logo is tapped).
 */
@Composable
fun GalleryLogo(modifier: Modifier = Modifier, animate: Boolean = true, replayKey: Any? = Unit) {
    val petals = remember { List(5) { Animatable(if (animate) 0f else 1f) } }
    val turn = remember { Animatable(if (animate) -40f else 0f) }
    LaunchedEffect(replayKey) {
        if (!animate) return@LaunchedEffect
        launch {
            turn.snapTo(-40f)
            turn.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 120f))
        }
        petals.forEachIndexed { i, a ->
            launch {
                a.snapTo(0f)
                delay(i * 70L)
                a.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 320f))
            }
        }
    }
    val path = remember { PathParser().parsePathString(PETAL_PATH).toPath() }
    val center = Offset(54f, 54f)
    Canvas(modifier) {
        // The petals fill roughly 64 of the 108 units; scale so they fill this box.
        val s = size.minDimension / 66f
        withTransform({
            translate(size.width / 2 - 54f * s, size.height / 2 - 54f * s)
            scale(s, s, pivot = Offset.Zero)
            rotate(turn.value, pivot = center)
        }) {
            PETAL_COLORS.forEachIndexed { i, (a, b) ->
                val p = petals[i].value
                withTransform({
                    rotate(i * 72f, pivot = center)
                    scale(p, p, pivot = center)
                }) {
                    drawPath(path, Brush.linearGradient(listOf(a, b), start = Offset(42f, 40f), end = Offset(68f, 30f)))
                }
            }
        }
    }
}
