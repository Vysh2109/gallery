package com.vyshnav.gallery

import android.os.Bundle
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
import androidx.compose.animation.core.tween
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(route, arguments = arguments) { entry ->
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
                enterTransition = { fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.97f) },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.97f) },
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
                screen("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val item = state.itemById(entry.arguments?.getLong("id") ?: -1L)
                    if (item != null) EditorScreen(item, onClose = { nav.safePop() })
                    else LaunchedEffect(Unit) { nav.safePop() }
                }
                screen("trim/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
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
