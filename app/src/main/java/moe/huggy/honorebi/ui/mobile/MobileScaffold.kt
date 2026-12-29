package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay

internal enum class MobileDestination(@StringRes val title: Int, val icon: ImageVector) {
    HOME(R.string.home_tab_home, Icons.Outlined.Home),
    LIVE(R.string.home_tab_live, Icons.Outlined.LiveTv),
    RECORDINGS(R.string.onair_recordings, Icons.Outlined.VideoLibrary),
    SETTINGS(R.string.appstrings_settings_title, Icons.Outlined.Settings),
}

@Composable
internal fun MobileScaffold(
    initial: MobileDestination,
    content: @Composable (MobileDestination, (MobileDestination) -> Unit) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    val pages = rememberSaveableStateHolder()
    val openDisplay = LocalOpenExternalDisplay.current
    BackHandler(selected != initial) { selected = initial }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val rail = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize()) {
            if (rail) {
                NavigationRail(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    windowInsets = WindowInsets(0),
                ) {
                    MobileDestination.entries.forEach { page ->
                        NavigationRailItem(
                            selected = selected == page,
                            onClick = { selected = page },
                            icon = { Icon(page.icon, contentDescription = null) },
                            label = { Text(stringResource(page.title)) },
                        )
                    }
                    if (openDisplay != null) {
                        NavigationRailItem(
                            selected = false, onClick = openDisplay,
                            icon = { Icon(Icons.Outlined.Tv, contentDescription = null) },
                            label = { Text(stringResource(R.string.output_start)) },
                        )
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    pages.SaveableStateProvider(selected.name) {
                        content(selected) { selected = it }
                    }
                }
                if (!rail) {
                    NavigationBar(windowInsets = WindowInsets(0)) {
                        MobileDestination.entries.forEach { page ->
                            NavigationBarItem(
                                selected = selected == page,
                                onClick = { selected = page },
                                icon = { Icon(page.icon, contentDescription = null) },
                                label = { Text(stringResource(page.title)) },
                            )
                        }
                        if (openDisplay != null) {
                            NavigationBarItem(
                                selected = false, onClick = openDisplay,
                                icon = { Icon(Icons.Outlined.Tv, contentDescription = null) },
                                label = { Text(stringResource(R.string.output_start)) },
                            )
                        }
                    }
                }
            }
        }
    }
}
