package com.vyshnav.gallery

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.animation.DecelerateInterpolator
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import com.vyshnav.gallery.ui.CleanupHubScreen
import com.vyshnav.gallery.ui.GroupsScreen
import com.vyshnav.gallery.ui.LocalNavAnimatedScope
import com.vyshnav.gallery.ui.LocalSharedTransitionScope
import com.vyshnav.gallery.ui.PlacesScreen
import com.vyshnav.gallery.ui.StorageScreen
import com.vyshnav.gallery.ui.SwipeCleanupScreen
import com.vyshnav.gallery.ui.VaultScreen
import com.vyshnav.gallery.ui.editor.EditorScreen
import com.vyshnav.gallery.ui.editor.VideoEditorScreen
import com.vyshnav.gallery.ui.openSlideshow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vyshnav.gallery.data.PermissionState
import com.vyshnav.gallery.data.Source
import com.vyshnav.gallery.ui.CollectionScreen
import com.vyshnav.gallery.ui.MainScreen
import com.vyshnav.gallery.ui.PermissionScreen
import com.vyshnav.gallery.ui.SearchScreen
import com.vyshnav.gallery.ui.SettingsScreen
import com.vyshnav.gallery.ui.ViewerScreen
import com.vyshnav.gallery.ui.safePop
import com.vyshnav.gallery.ui.theme.GalleryTheme
import com.vyshnav.gallery.util.MediaActions
import com.vyshnav.gallery.util.requiredPermissions

class MainActivity : FragmentActivity() {
    private val vm: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        if (CrashReporter.pending(this) != null) {
            // Show what went wrong last time instead of risking the same crash again.
            setTheme(android.R.style.Theme_Material_NoActionBar)
            super.onCreate(savedInstanceState)
            startActivity(Intent(this, CrashReportActivity::class.java))
            finish()
            return
        }
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Keep the blooming logo up until the first photos are ready (at most ~1.2 s),
        // so the app opens straight onto a filled grid instead of a blank one.
        val start = SystemClock.uptimeMillis()
        splash.setKeepOnScreenCondition {
            val s = vm.state.value
            val waiting = s.permission == PermissionState.UNKNOWN ||
                ((s.permission == PermissionState.FULL || s.permission == PermissionState.PARTIAL) && s.loading)
            waiting && SystemClock.uptimeMillis() - start < 1200
        }
        splash.setOnExitAnimationListener { provider ->
            // Newer Android versions may not hand over the icon view, so only fade the
            // whole splash, and never let the animation itself crash the app.
            try {
                provider.view.animate()
                    .alpha(0f)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { runCatching { provider.remove() } }
                    .start()
            } catch (e: Exception) {
                runCatching { provider.remove() }
            }
        }
        enableEdgeToEdge()
        setContent {
            val vm: GalleryViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            GalleryTheme(state.themeMode, state.dynamicColor) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    GalleryRoot(vm, state)
                }
            }
        }
    }
}

@Composable
private fun GalleryRoot(vm: GalleryViewModel, state: GalleryState) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.onPermissionResult() }
    val requestAccess: () -> Unit = { permissionLauncher.launch(requiredPermissions()) }

    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }

    var askedOnce by rememberSaveable { mutableStateOf(false) }

    when (state.permission) {
        PermissionState.UNKNOWN -> Box(Modifier.fillMaxSize())
        PermissionState.DENIED -> {
            LaunchedEffect(Unit) {
                if (!askedOnce) {
                    askedOnce = true
                    requestAccess()
                }
            }
            PermissionScreen(onGrant = requestAccess, onOpenSettings = { MediaActions.openAppSettings(context) })
        }
        else -> GalleryNav(vm, state, requestAccess)
    }
}

private enum class Motion { AXIS, FADE }

private const val AXIS_MS = 300

/**
 * Material "shared axis" for drilling into screens (slide + fade), a calm fade for
 * full-screen photo screens, where the shared photo transition does the work.
 */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    motion: Motion = Motion.AXIS,
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    val ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    composable(
        route,
        arguments = arguments,
        enterTransition = {
            if (motion == Motion.FADE) fadeIn(tween(260))
            else slideInHorizontally(tween(AXIS_MS, easing = ease)) { it / 5 } + fadeIn(tween(AXIS_MS, delayMillis = 60))
        },
        exitTransition = {
            if (motion == Motion.FADE) fadeOut(tween(200))
            else slideOutHorizontally(tween(AXIS_MS, easing = ease)) { -it / 10 } + fadeOut(tween(160))
        },
        popEnterTransition = {
            if (motion == Motion.FADE) fadeIn(tween(260))
            else slideInHorizontally(tween(AXIS_MS, easing = ease)) { -it / 10 } + fadeIn(tween(AXIS_MS, delayMillis = 40))
        },
        popExitTransition = {
            if (motion == Motion.FADE) fadeOut(tween(200))
            else slideOutHorizontally(tween(AXIS_MS, easing = ease)) { it / 5 } + fadeOut(tween(180))
        },
    ) { entry ->
        CompositionLocalProvider(LocalNavAnimatedScope provides this) { content(entry) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GalleryNav(vm: GalleryViewModel, state: GalleryState, requestAccess: () -> Unit) {
    val nav = rememberNavController()
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = nav,
                startDestination = "main",
            ) {
                screen("main") {
                    MainScreen(vm, state, nav, requestAccess)
                }
                screen(
                    "collection/{source}",
                    arguments = listOf(navArgument("source") { type = NavType.StringType }),
                ) { entry ->
                    val source = Source.decode(entry.arguments?.getString("source").orEmpty())
                    CollectionScreen(vm, state, source, nav)
                }
                screen(
                    "viewer/{source}/{id}?slide={slide}",
                    arguments = listOf(
                        navArgument("source") { type = NavType.StringType },
                        navArgument("id") { type = NavType.LongType },
                        navArgument("slide") { type = NavType.BoolType; defaultValue = false },
                    ),
                    motion = Motion.FADE,
                ) { entry ->
                    val source = Source.decode(entry.arguments?.getString("source").orEmpty())
                    val id = entry.arguments?.getLong("id") ?: -1L
                    val slide = entry.arguments?.getBoolean("slide") ?: false
                    ViewerScreen(
                        vm, state, source, id, slide,
                        onBack = { nav.safePop() },
                        onEdit = { item -> nav.navigate(if (item.isVideo) "trim/${item.id}" else "edit/${item.id}") },
                        onSlideshow = { nav.openSlideshow(vm, it) },
                    )
                }
                screen("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType }), motion = Motion.FADE) { entry ->
                    val item = state.itemById(entry.arguments?.getLong("id") ?: -1L)
                    if (item != null) EditorScreen(item, onClose = { nav.safePop() })
                    else LaunchedEffect(Unit) { nav.safePop() }
                }
                screen("trim/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType }), motion = Motion.FADE) { entry ->
                    val item = state.itemById(entry.arguments?.getLong("id") ?: -1L)
                    if (item != null) VideoEditorScreen(item, onClose = { nav.safePop() })
                    else LaunchedEffect(Unit) { nav.safePop() }
                }
                screen("search") { SearchScreen(vm, state, nav) }
                screen("settings") { SettingsScreen(vm, state, onBack = { nav.safePop() }) }
                screen("cleanup") { CleanupHubScreen(state, nav) }
                screen("groups/{kind}", arguments = listOf(navArgument("kind") { type = NavType.StringType })) { entry ->
                    GroupsScreen(vm, state, similar = entry.arguments?.getString("kind") == "similar", nav = nav)
                }
                screen("swipe") { SwipeCleanupScreen(vm, state, nav) }
                screen("storage") { StorageScreen(state, nav) }
                screen("places") { PlacesScreen(state, nav) }
                screen("vault") { VaultScreen(vm, state, nav) }
            }
        }
    }
}
