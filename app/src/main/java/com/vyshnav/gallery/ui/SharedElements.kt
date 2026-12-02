@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.vyshnav.gallery.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/** Provided around the NavHost so a photo can fly between the grid and the viewer. */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** Provided by each navigation destination. */
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun Modifier.sharedPhoto(id: Long, enabled: Boolean = true): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val animated = LocalNavAnimatedScope.current ?: return this
    if (!enabled) return this
    return with(shared) {
        this@sharedPhoto.sharedElement(
            rememberSharedContentState(key = "photo-$id"),
            animatedVisibilityScope = animated,
        )
    }
}
