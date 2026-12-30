package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import moe.huggy.honorebi.data.BackendCapabilities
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
    LIVE(R.string.mobile_nav_tv, Icons.Outlined.Tv),
    GUIDE(R.string.home_tab_epg, Icons.Outlined.CalendarMonth),
    RECORDINGS(R.string.mobile_nav_videos, Icons.Outlined.VideoLibrary),
    ON_AIR(R.string.mobile_nav_on_air, Icons.Outlined.CalendarToday),
    LIBRARY(R.string.mobile_library, Icons.Outlined.Folder),
    OFFLINE(R.string.mobile_offline_download, Icons.Outlined.Download),
    RESERVATIONS(R.string.mobile_nav_reservations, Icons.Outlined.Schedule),
    REMOTE(R.string.mobile_remote, Icons.Outlined.Cast),
    MY_PAGE(R.string.mobile_my_page, Icons.Outlined.PersonOutline),
    SETTINGS(R.string.appstrings_settings_title, Icons.Outlined.Settings),
}

@Composable
internal fun MobileScaffold(
    capabilities: BackendCapabilities,
    content: @Composable (MobileDestination, (MobileDestination) -> Unit) -> Unit,
) {
    // Mirrors HonomiTV BottomNavigation.vue: TV / Videos / Reservations / On-Air (or Guide) / MyPage
    val tabs = buildList {
        if (capabilities.live) add(MobileDestination.LIVE)
        if (capabilities.recordings) add(MobileDestination.RECORDINGS)
        if (capabilities.reservations) add(MobileDestination.RESERVATIONS)
        if (capabilities.extras) add(MobileDestination.ON_AIR)
        else if (capabilities.guide) add(MobileDestination.GUIDE)
        if (!capabilities.live && capabilities.library) add(MobileDestination.LIBRARY)
        add(MobileDestination.MY_PAGE)
    }
    val initial = tabs.first()
    var selected by rememberSaveable { mutableStateOf(initial) }
    var parent by rememberSaveable { mutableStateOf(initial) }
    val auxiliary = remember(tabs) { MobileDestination.entries.filter { it !in tabs } }
    val isAuxiliary = selected in auxiliary
    LaunchedEffect(capabilities) {
        if (selected !in tabs && selected !in auxiliary) selected = initial
        if (parent !in tabs) parent = initial
    }
    fun open(page: MobileDestination) {
        if (selected in tabs) parent = selected
        selected = page
    }
    fun back() { selected = if (isAuxiliary && parent in tabs) parent else initial }
    val pages = rememberSaveableStateHolder()
    val topBarActions = remember { MobileTopBarActions() }
    val offlineActiveCount = LocalOfflineActiveCount.current
    val openDisplay = LocalOpenExternalDisplay.current
    BackHandler(selected != initial || (isAuxiliary && parent in tabs)) { back() }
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
                        val active = selected == page || (isAuxiliary && parent == page)
                        NavigationRailItem(
                            selected = active,
                            onClick = { open(page) },
                            icon = { Icon(page.icon, contentDescription = null) },
                            label = { Text(stringResource(page.title), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                    if (openDisplay != null) {
                        NavigationRailItem(
                            selected = false, onClick = openDisplay,
                            icon = { Icon(Icons.Outlined.Tv, contentDescription = null) },
                            label = { Text(stringResource(R.string.output_start), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // Mirrors HonomiTV SPHeaderBar.vue: clean logo + title + contextual actions, no cluttered overflow menu
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isAuxiliary && parent in tabs) {
                        IconButton(onClick = ::back) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                        }
                    } else {
                        HonorebiMark(Modifier.padding(start = 14.dp).size(26.dp))
                    }
                    Text(
                        stringResource(selected.title),
                        Modifier.weight(1f).padding(start = if (isAuxiliary && parent in tabs) 4.dp else 10.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected == MobileDestination.LIVE && capabilities.guide && MobileDestination.GUIDE !in tabs) {
                        IconButton(onClick = { open(MobileDestination.GUIDE) }) {
                            Icon(Icons.Outlined.CalendarMonth, stringResource(R.string.home_tab_epg))
                        }
                    }
                    topBarActions.search?.let { action ->
                        IconButton(onClick = action.onClick) {
                            Icon(
                                Icons.Outlined.Search,
                                stringResource(R.string.mobile_search),
                                tint = if (action.enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                    }
                    if (selected != MobileDestination.OFFLINE && offlineActiveCount > 0) {
                        IconButton(onClick = { open(MobileDestination.OFFLINE) }) {
                            BadgedBox(badge = { Badge { Text(offlineActiveCount.toString()) } }) {
                                Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download))
                            }
                        }
                    }
                    if ((capabilities.honomi || openDisplay != null) && selected != MobileDestination.REMOTE) {
                        val directDisplayOnly = !capabilities.honomi && openDisplay != null
                        IconButton(onClick = { if (directDisplayOnly) openDisplay() else open(MobileDestination.REMOTE) }) {
                            Icon(
                                Icons.Outlined.Cast,
                                stringResource(if (directDisplayOnly) R.string.output_start else R.string.mobile_remote),
                                tint = if (openDisplay != null) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                    }
                }
                val refreshAction = topBarActions.refresh
                if (refreshAction != null) {
                    @OptIn(ExperimentalMaterial3Api::class)
                    PullToRefreshBox(
                        isRefreshing = !refreshAction.enabled,
                        onRefresh = refreshAction.onClick,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        CompositionLocalProvider(LocalMobileTopBarActions provides topBarActions) {
                            pages.SaveableStateProvider(selected.name) {
                                content(selected, ::open)
                            }
                        }
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        CompositionLocalProvider(LocalMobileTopBarActions provides topBarActions) {
                            pages.SaveableStateProvider(selected.name) {
                                content(selected, ::open)
                            }
                        }
                    }
                }
                if (!rail) {
                    WebStyleBottomNavigation(
                        tabs = tabs,
                        selected = if (isAuxiliary && parent in tabs) parent else selected,
                        bottomInsets = bottom,
                        onSelect = ::open,
                    )
                }
            }
        }
    }
}

@Composable
private fun WebStyleBottomNavigation(
    tabs: List<MobileDestination>,
    selected: MobileDestination,
    bottomInsets: WindowInsets,
    onSelect: (MobileDestination) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(bottomInsets)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            Row(
                modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { page ->
                    val active = page == selected
                    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    val label = stringResource(page.title)
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { this.selected = active }
                            .clickable(
                                interactionSource = interaction,
                                indication = ripple(bounded = false, radius = 32.dp),
                                role = Role.Tab,
                                onClick = { onSelect(page) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            page.icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = tint,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            label,
                            fontSize = 10.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
