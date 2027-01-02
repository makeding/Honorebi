package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import kotlinx.coroutines.flow.StateFlow
import moe.huggy.honorebi.data.BackendCapabilities
import moe.huggy.honorebi.data.honolink.LinkStage
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import moe.huggy.honorebi.ui.setting.honoLinkStageMessageRes

internal class MobileRefreshAction(
    val owner: Any,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

internal class MobileSearchAction(
    val active: Boolean,
    private val field: MutableState<TextFieldValue>,
    private val onQueryChange: (String) -> Unit,
    val onSubmit: (String) -> Unit,
    val onOpen: () -> Unit,
    val onClose: () -> Unit,
) {
    val input by field

    fun edit(value: TextFieldValue) {
        val changed = value.text != input.text
        // Keep IME composition and selection synchronous, even when the page uses a StateFlow.
        field.value = value
        if (changed) onQueryChange(value.text)
    }
}

internal class MobileTopBarActions {
    var refresh by mutableStateOf<MobileRefreshAction?>(null)
        private set
    var search by mutableStateOf<MobileSearchAction?>(null)
        private set

    fun setRefresh(owner: Any, enabled: Boolean, onClick: () -> Unit) {
        refresh = MobileRefreshAction(owner, enabled, onClick)
    }

    fun clearRefresh(owner: Any) {
        if (refresh?.owner === owner) refresh = null
    }

    fun registerSearch(action: MobileSearchAction) {
        search = action
    }

    fun clearSearch(action: MobileSearchAction) {
        if (search === action) search = null
    }
}

private val LocalMobileTopBarActions = staticCompositionLocalOf<MobileTopBarActions?> { null }
internal val LocalOfflineActiveCount = staticCompositionLocalOf { 0 }

@Composable
internal fun KeepScreenOnWhileLoading(loading: Boolean) {
    if (!loading) return
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onPauseOrDispose { view.keepScreenOn = previous }
    }
}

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
internal fun rememberMobileSearchInput(query: StateFlow<String>): MutableState<TextFieldValue> {
    fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))
    val field = remember(query) { mutableStateOf(atEnd(query.value)) }
    LaunchedEffect(query) {
        query.collect { text ->
            // Apply external changes (e.g. clearing a search), not echoes of our own edits.
            if (text != field.value.text) field.value = atEnd(text)
        }
    }
    return field
}

@Composable
internal fun RegisterMobileSearch(
    active: Boolean,
    field: MutableState<TextFieldValue>,
    onQueryChange: (String) -> Unit = {},
    onSubmit: (String) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val actions = LocalMobileTopBarActions.current ?: return
    val latestQueryChange by rememberUpdatedState(onQueryChange)
    val latestSubmit by rememberUpdatedState(onSubmit)
    val latestOpen by rememberUpdatedState(onOpen)
    val latestClose by rememberUpdatedState(onClose)
    val action = remember(active, field) {
        MobileSearchAction(
            active = active,
            field = field,
            onQueryChange = { latestQueryChange(it) },
            onSubmit = { latestSubmit(it) },
            onOpen = { latestOpen() },
            onClose = { latestClose() },
        )
    }
    DisposableEffect(actions, action) {
        actions.registerSearch(action)
        onDispose { actions.clearSearch(action) }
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
    CONNECTION_SETTINGS(R.string.mobile_connection_title, Icons.Outlined.Dns),
    HEADER_PROFILES(R.string.mobile_header_profiles_title, Icons.Outlined.VpnKey),
    HONOLINK(R.string.mobile_honolink_title, Icons.Outlined.Link),
    ABOUT(R.string.appstrings_settings_category_app_info, Icons.Outlined.Info),
}

@Composable
internal fun MobileScaffold(
    capabilities: BackendCapabilities,
    openOfflineTick: Int = 0,
    navigateRequest: Pair<Int, MobileDestination>? = null,
    showMusicBar: Boolean,
    canConnectLibrary: Boolean,
    connecting: Boolean = false,
    isCastConnected: Boolean = false,
    castBar: (@Composable ((MobileDestination) -> Unit) -> Unit)? = null,
    content: @Composable (MobileDestination, (MobileDestination) -> Unit) -> Unit,
) {
    // Keep the media library accessible alongside broadcast destinations.
    val tabs = buildList {
        if (capabilities.live) add(MobileDestination.LIVE)
        if (capabilities.recordings) add(MobileDestination.RECORDINGS)
        if (capabilities.reservations) add(MobileDestination.RESERVATIONS)
        if (capabilities.extras) add(MobileDestination.ON_AIR)
        else if (capabilities.guide) add(MobileDestination.GUIDE)
        if (capabilities.library || canConnectLibrary) add(MobileDestination.LIBRARY)
        add(MobileDestination.MY_PAGE)
    }
    val initial = tabs.first()
    var stack by rememberSaveable { mutableStateOf(listOf(initial)) }
    val selected = stack.lastOrNull() ?: initial
    val rootTab = stack.firstOrNull()?.takeIf { it in tabs } ?: initial
    val canPop = stack.size > 1
    val isAuxiliary = canPop || selected !in tabs
    LaunchedEffect(capabilities) {
        if (stack.isEmpty() || (stack.first() !in tabs && selected in tabs)) {
            stack = listOf(initial)
        }
    }
    fun open(page: MobileDestination) {
        stack = when {
            page in tabs -> listOf(page)
            page == selected -> stack
            else -> {
                val existingIndex = stack.indexOf(page)
                if (existingIndex >= 0) stack.take(existingIndex + 1) else stack + page
            }
        }
    }
    LaunchedEffect(openOfflineTick) {
        if (openOfflineTick > 0) open(MobileDestination.OFFLINE)
    }
    LaunchedEffect(navigateRequest) {
        navigateRequest?.second?.let(::open)
    }
    fun back() {
        stack = if (stack.size > 1) stack.dropLast(1) else listOf(initial)
    }
    val pages = rememberSaveableStateHolder()
    val topBarActions = remember { MobileTopBarActions() }
    val offlineActiveCount = LocalOfflineActiveCount.current
    val openDisplay = LocalOpenExternalDisplay.current
    BackHandler(canPop || selected != initial) { back() }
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
                        val active = selected == page || (isAuxiliary && rootTab == page)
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
                // Mirrors classic Material Design / HonomiTV SPHeaderBar.vue:
                // tapping search transforms the entire top bar into an inline search input.
                val searchAction = topBarActions.search
                if (searchAction != null && searchAction.active) {
                    val focusRequester = remember { FocusRequester() }
                    LaunchedEffect(searchAction) {
                        runCatching { focusRequester.requestFocus() }
                    }
                    BackHandler { searchAction.onClose() }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = searchAction.onClose) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                                }
                                Box(
                                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (searchAction.input.text.isEmpty()) {
                                        Text(
                                            stringResource(R.string.mobile_search),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        )
                                    }
                                    BasicTextField(
                                        value = searchAction.input,
                                        onValueChange = searchAction::edit,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 16.sp,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { searchAction.onSubmit(searchAction.input.text) }),
                                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (searchAction.input.text.isNotEmpty()) searchAction.edit(TextFieldValue())
                                        else searchAction.onClose()
                                    },
                                ) {
                                    Icon(Icons.Outlined.Close, stringResource(R.string.components_close))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isAuxiliary) {
                            IconButton(onClick = ::back) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                            }
                        } else {
                            HonorebiMark(Modifier.padding(start = 14.dp).size(26.dp))
                        }
                        Text(
                            stringResource(selected.title),
                            Modifier.weight(1f).padding(start = if (isAuxiliary) 4.dp else 10.dp),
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
                                    if (isCastConnected) Icons.Filled.CastConnected else Icons.Outlined.Cast,
                                    stringResource(if (directDisplayOnly) R.string.output_start else R.string.mobile_remote),
                                    tint = if (isCastConnected || openDisplay != null) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                )
                            }
                        }
                        searchAction?.let { action ->
                            IconButton(onClick = action.onOpen) {
                                Icon(
                                    Icons.Outlined.Search,
                                    stringResource(R.string.mobile_search),
                                )
                            }
                        }
                    }
                }
                val refreshAction = topBarActions.refresh
                val linkState = LocalHonoLinkState.current
                val isLinkConnecting = linkState is LinkState.Connecting
                var lastConnectingStage by remember { mutableStateOf(LinkStage.SIGNAL) }
                if (linkState is LinkState.Connecting) {
                    lastConnectingStage = linkState.stage
                }
                KeepScreenOnWhileLoading(connecting || refreshAction?.enabled == false)
                @OptIn(ExperimentalMaterial3Api::class)
                val pullState = rememberPullToRefreshState()
                val showPullIndicator = refreshAction != null && !refreshAction.enabled && !isLinkConnecting
                @OptIn(ExperimentalMaterial3Api::class)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pullToRefresh(
                            isRefreshing = showPullIndicator,
                            state = pullState,
                            enabled = refreshAction != null,
                            onRefresh = { refreshAction?.onClick?.invoke() },
                        ),
                ) {
                    CompositionLocalProvider(LocalMobileTopBarActions provides topBarActions) {
                        pages.SaveableStateProvider(selected.name) {
                            content(selected, ::open)
                        }
                    }
                    if (isLinkConnecting) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(2.dp),
                        )
                    }
                    if (refreshAction != null) {
                        PullToRefreshDefaults.Indicator(
                            state = pullState,
                            isRefreshing = showPullIndicator,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isLinkConnecting,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            shadowElevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(honoLinkStageMessageRes(lastConnectingStage)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (selected != MobileDestination.REMOTE && castBar != null) {
                    castBar(::open)
                }
                if (showMusicBar) Spacer(Modifier.height(MusicBarHeight))
                if (!rail) {
                    WebStyleBottomNavigation(
                        tabs = tabs,
                        selected = if (isAuxiliary) rootTab else selected,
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
                modifier = Modifier.fillMaxWidth().height(MobileNavigationHeight).padding(horizontal = 4.dp),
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
