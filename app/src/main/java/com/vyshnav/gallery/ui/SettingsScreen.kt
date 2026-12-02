@file:OptIn(ExperimentalMaterial3Api::class)

package com.vyshnav.gallery.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vyshnav.gallery.GalleryState
import com.vyshnav.gallery.GalleryViewModel
import com.vyshnav.gallery.data.ThemeMode
import com.vyshnav.gallery.util.MediaActions
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: GalleryViewModel, state: GalleryState, onBack: () -> Unit) {
    val context = LocalContext.current
    var canManage by remember { mutableStateOf(MediaActions.canManageMedia(context)) }
    LifecycleResumeEffect(Unit) {
        canManage = MediaActions.canManageMedia(context)
        onPauseOrDispose { }
    }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            SectionTitle("Theme")
            ThemeMode.entries.forEach { mode ->
                ListItem(
                    headlineContent = { Text(mode.label) },
                    leadingContent = { RadioButton(selected = state.themeMode == mode, onClick = null) },
                    modifier = Modifier.clickable { vm.setTheme(mode) },
                )
            }
            if (Build.VERSION.SDK_INT >= 31) {
                ListItem(
                    headlineContent = { Text("Material You colors") },
                    supportingContent = { Text("Match the app colors to your wallpaper") },
                    trailingContent = { Switch(checked = state.dynamicColor, onCheckedChange = null) },
                    modifier = Modifier.clickable { vm.setDynamicColor(!state.dynamicColor) },
                )
            }

            SectionTitle("Photos grid")
            ListItem(
                headlineContent = { Text("Columns: ${state.columns}") },
                supportingContent = {
                    Slider(
                        value = state.columns.toFloat(),
                        onValueChange = { vm.setColumns(it.roundToInt()) },
                        valueRange = MIN_COLUMNS.toFloat()..MAX_COLUMNS.toFloat(),
                        steps = MAX_COLUMNS - MIN_COLUMNS - 1,
                    )
                },
            )

            SectionTitle("Deleting and favorites")
            if (Build.VERSION.SDK_INT >= 31) {
                ListItem(
                    headlineContent = { Text("Skip system confirmation") },
                    supportingContent = {
                        Text(
                            if (canManage) "On. Delete, restore and favorite happen instantly."
                            else "Android asks before every delete. Tap to let Gallery manage media so it doesn't."
                        )
                    },
                    trailingContent = {
                        if (canManage) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable { MediaActions.requestManageMedia(context) },
                )
            }
            ListItem(
                headlineContent = { Text("Photo and video access") },
                supportingContent = { Text("Change which photos Gallery can see") },
                modifier = Modifier.clickable { MediaActions.openAppSettings(context) },
            )

            SectionTitle("About")
            ListItem(
                headlineContent = { Text("Gallery") },
                supportingContent = { Text("Version $version") },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
fun PermissionScreen(onGrant: () -> Unit, onOpenSettings: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(32.dp),
        ) {
            var bloom by remember { mutableStateOf(0) }
            GalleryLogo(
                modifier = Modifier.size(132.dp).bouncyClickable(pressedScale = 0.9f) { bloom++ },
                replayKey = bloom,
            )
            Spacer(Modifier.height(32.dp))
            Text("Your photos, all in one place", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Allow Gallery to access your photos and videos to browse, sort and share them.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onGrant) { Text("Allow access") }
            TextButton(onClick = onOpenSettings) { Text("Open app settings") }
        }
    }
}
