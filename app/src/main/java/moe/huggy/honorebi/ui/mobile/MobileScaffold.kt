package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.ui.Alignment
import moe.huggy.honorebi.data.BackendCapabilities
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay

internal class MobileRefreshAction(
    val owner: Any,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

internal class MobileTopBarActions {
    var refresh by mutableStateOf<MobileRefreshAction?>(null)
        private set
    var search by mutableStateOf<MobileRefreshAction?>(null)
        private set

    fun setRefresh(owner: Any, enabled: Boolean, onClick: () -> Unit) {
        refresh = MobileRefreshAction(owner, enabled, onClick)
    }

    fun clearRefresh(owner: Any) {
        if (refresh?.owner === owner) refresh = null
    }

    fun setSearch(owner: Any, active: Boolean, onClick: () -> Unit) {
        search = MobileRefreshAction(owner, active, onClick)
    }

    fun clearSearch(owner: Any) {
        if (search?.owner === owner) search = null
    }
}

private val LocalMobileTopBarActions = staticCompositionLocalOf<MobileTopBarActions?> { null }
internal val LocalOfflineActiveCount = staticCompositionLocalOf { 0 }

@Composable
internal fun RegisterMobileRefresh(enabled: Boolean, onClick: () -> Unit) {
    val actions = LocalMobileTopBarActions.current ?: return
    val owner = remember { Any() }
    val currentOnClick by rememberUpdatedState(onClick)
    LaunchedEffect(actions, owner, enabled) {
        actions.setRefresh(owner, enabled) { currentOnClick() }
    }
    DisposableEffect(actions, owner) {
        onDispose { actions.clearRefresh(owner) }
    }
}

@Composable
internal fun RegisterMobileSearch(active: Boolean, onToggle: () -> Unit) {
    val actions = LocalMobileTopBarActions.current ?: return
    val owner = remember { Any() }
    val currentOnToggle by rememberUpdatedState(onToggle)
    LaunchedEffect(actions, owner, active) {
        actions.setSearch(owner, active) { currentOnToggle() }
    }
    DisposableEffect(actions, owner) {
        onDispose { actions.clearSearch(owner) }
    }
}

internal enum class MobileDestination(@StringRes val title: Int, val icon: ImageVector) {
    HOME(R.string.home_tab_home, Icons.Outlined.Home),
    LIVE(R.string.home_tab_live, Icons.Outlined.LiveTv),
    GUIDE(R.string.home_tab_epg, Icons.Outlined.CalendarMonth),
    RECORDINGS(R.string.onair_recordings, Icons.Outlined.VideoLibrary),
    ON_AIR(R.string.home_tab_on_air, Icons.Outlined.CalendarToday),
    LIBRARY(R.string.mobile_library, Icons.Outlined.Folder),
    OFFLINE(R.string.mobile_offline_download, Icons.Outlined.Download),
    RESERVATIONS(R.string.mobile_schedule, Icons.Outlined.Schedule),
    REMOTE(R.string.mobile_remote, Icons.Outlined.Cast),
    SETTINGS(R.string.appstrings_settings_title, Icons.Outlined.Settings),
}

@Composable
internal fun MobileScaffold(
    capabilities: BackendCapabilities,
    content: @Composable (MobileDestination, (MobileDestination) -> Unit) -> Unit,
) {
    val tabs = buildList {
        if (capabilities.live) add(MobileDestination.HOME)
        if (capabilities.live) add(MobileDestination.LIVE)
        if (capabilities.extras) add(MobileDestination.ON_AIR)
        else if (capabilities.guide) add(MobileDestination.GUIDE)
        if (capabilities.recordings) add(MobileDestination.RECORDINGS)
        add(MobileDestination.LIBRARY)
    }
    val initial = if (capabilities.live || capabilities.library) tabs.first() else MobileDestination.SETTINGS
    var selected by rememberSaveable { mutableStateOf(initial) }
    var parent by rememberSaveable { mutableStateOf(initial) }
    val auxiliary = listOfNotNull(
        MobileDestination.GUIDE.takeIf { capabilities.guide && capabilities.extras },
        MobileDestination.OFFLINE,
        MobileDestination.RESERVATIONS.takeIf { capabilities.reservations },
        MobileDestination.REMOTE.takeIf { capabilities.honomi },
        MobileDestination.SETTINGS,
    )
    LaunchedEffect(capabilities) {
        if (selected !in tabs && selected !in auxiliary) selected = initial
        if (parent !in tabs) parent = initial
    }
    fun open(page: MobileDestination) {
        if (selected in tabs) parent = selected
        selected = page
    }
    fun back() { selected = if (selected in auxiliary && parent in tabs) parent else initial }
    val pages = rememberSaveableStateHolder()
    val topBarActions = remember { MobileTopBarActions() }
    val offlineActiveCount = LocalOfflineActiveCount.current
    val openDisplay = LocalOpenExternalDisplay.current
    val switchProfile = LocalSwitchProfile.current
    BackHandler(selected != initial || (selected in auxiliary && parent in tabs)) { back() }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    )) {
        val rail = maxWidth >= 600.dp
        val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        Row(if (rail) Modifier.fillMaxSize().windowInsetsPadding(bottom) else Modifier.fillMaxSize()) {
            if (rail) {
                NavigationRail(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    windowInsets = WindowInsets(0),
                ) {
                    tabs.forEach { page ->
                        NavigationRailItem(
                            selected = selected == page,
                            onClick = { open(page) },
                            icon = { Icon(page.icon, contentDescription = null) },
                            label = { Text(stringResource(page.title), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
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
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selected in auxiliary && parent in tabs) IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                    } else {
                        HonorebiMark(Modifier.padding(start = 12.dp).size(28.dp))
                    }
                    Text(
                        stringResource(selected.title),
                        Modifier.weight(1f).padding(start = if (selected in auxiliary && parent in tabs) 4.dp else 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    topBarActions.search?.let { action ->
                        IconButton(onClick = action.onClick) {
                            Icon(
                                Icons.Outlined.Search,
                                stringResource(R.string.mobile_search),
                                tint = if (action.enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                    }
                    topBarActions.refresh?.let { action ->
                        IconButton(onClick = action.onClick, enabled = action.enabled) {
                            Icon(Icons.Outlined.Refresh, stringResource(R.string.appstrings_button_retry))
                        }
                    }
                    IconButton(onClick = { open(MobileDestination.OFFLINE) }) {
                        BadgedBox(badge = { if (offlineActiveCount > 0) Badge { Text(offlineActiveCount.toString()) } }) {
                            Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download))
                        }
                    }
                    if (rail) {
                        if (switchProfile != null) IconButton(onClick = switchProfile) {
                            Icon(Icons.Outlined.AccountCircle, stringResource(R.string.profile_settings_switch))
                        }
                        auxiliary.filterNot { it == selected || it == MobileDestination.OFFLINE }.forEach { page ->
                            IconButton(onClick = { open(page) }) { Icon(page.icon, stringResource(page.title)) }
                        }
                    } else {
                        val menuPages = auxiliary.filterNot { it == selected }
                        val hasOverflow = menuPages.isNotEmpty() || switchProfile != null || openDisplay != null
                        if (hasOverflow) {
                            var menuOpen by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Outlined.MoreVert, stringResource(R.string.appstrings_settings_title))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    menuPages.forEach { page ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(page.title)) },
                                            leadingIcon = { Icon(page.icon, null) },
                                            onClick = { menuOpen = false; open(page) },
                                        )
                                    }
                                    if (switchProfile != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.profile_settings_switch)) },
                                            leadingIcon = { Icon(Icons.Outlined.AccountCircle, null) },
                                            onClick = { menuOpen = false; switchProfile() },
                                        )
                                    }
                                    if (openDisplay != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.output_start)) },
                                            leadingIcon = { Icon(Icons.Outlined.Tv, null) },
                                            onClick = { menuOpen = false; openDisplay() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CompositionLocalProvider(LocalMobileTopBarActions provides topBarActions) {
                        pages.SaveableStateProvider(selected.name) {
                            content(selected, ::open)
                        }
                    }
                }
                if (!rail) {
                    NavigationBar(windowInsets = bottom) {
                        tabs.forEach { page ->
                            NavigationBarItem(
                                selected = selected == page,
                                onClick = { open(page) },
                                icon = { Icon(page.icon, contentDescription = null) },
                                label = { Text(stringResource(page.title), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
        }
    }
}
