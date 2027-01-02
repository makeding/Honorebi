package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.beeregg2001.komorebi.data.smb.SmbItem
import com.beeregg2001.komorebi.data.smb.SmbServer
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.video.smb.SmbConnectionTester
import com.beeregg2001.komorebi.common.userFacingFailure
import kotlinx.coroutines.launch
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import moe.huggy.honorebi.data.BackendCapabilities

@Composable
internal fun MobileLibrary(caps: BackendCapabilities, settings: SettingsViewModel, profile: UserProfile, playback: PlayerPresentationState, onQueuePages: (MusicQueuePages) -> Unit) {
    var jellyfin by rememberSaveable(caps.jellyfin) { mutableStateOf(caps.jellyfin || !caps.smb) }
    Column(Modifier.fillMaxSize()) {
        if (caps.jellyfin || !profile.isGuest) {
            val pagerState = rememberSyncedPagerState(2, if (jellyfin) 0 else 1) { jellyfin = it == 0 }
            WebTabStrip(listOf("Jellyfin", "SMB"), pagerState.currentPage) { jellyfin = it == 0 }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) { page ->
                Column(Modifier.fillMaxSize()) {
                    when {
                        page == 1 -> MobileSmb(settings, profile, playback, searchEnabled = pagerState.currentPage == page)
                        caps.jellyfin -> MobileJellyfin(playback, onQueuePages, searchEnabled = pagerState.currentPage == page)
                        else -> {
                            var signIn by rememberSaveable { mutableStateOf(false) }
                            Column(
                                Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                            ) {
                                Text(stringResource(R.string.jellyfin_connection_not_configured))
                                Button(onClick = { signIn = true }) {
                                    Text(stringResource(R.string.setting_text_f92e5c91ca76))
                                }
                            }
                            if (signIn) JellyfinSignIn(settings, profile.isOwner || !profile.jellyfinAccount.useSharedServer) {
                                signIn = false
                            }
                        }
                    }
                }
            }
        } else {
            MobileSmb(settings, profile, playback, searchEnabled = true)
        }
    }
}

@Composable
private fun MobileSmb(
    settings: SettingsViewModel,
    profile: UserProfile,
    playback: PlayerPresentationState,
    searchEnabled: Boolean,
    vm: SmbViewModel = hiltViewModel(),
) {
    val servers by settings.smbServerList.collectAsStateWithLifecycle()
    val drives by vm.drives.collectAsStateWithLifecycle()
    val pinned by vm.pinnedFolders.collectAsStateWithLifecycle()
    val privateFolders by vm.noHistoryFolders.collectAsStateWithLifecycle()
    val path by vm.currentPath.collectAsStateWithLifecycle()
    val files by vm.fileList.collectAsStateWithLifecycle()
    val busy by vm.isLoading.collectAsStateWithLifecycle()
    val error by vm.errorMessage.collectAsStateWithLifecycle()
    val search by vm.activeSearchQuery.collectAsStateWithLifecycle()
    val order by vm.sortOrder.collectAsStateWithLifecycle()
    val sort by vm.sortType.collectAsStateWithLifecycle()
    val externalDisplayCast = moe.huggy.honorebi.ui.display.LocalExternalDisplayCast.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf<SmbServer?>(null) }
    var manage by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    if (searchEnabled && servers.isNotEmpty()) {
        RegisterMobileRefresh(enabled = !busy) { vm.retryCurrentRequest() }
        RegisterMobileSearch(
            active = searchOpen || search.isNotEmpty(),
            field = rememberMobileSearchInput(vm.searchQuery),
            onQueryChange = vm::updateSearchQuery,
            onSubmit = vm::searchFiles,
            onOpen = { searchOpen = true },
            onClose = {
                searchOpen = false
                vm.clearSearch()
            },
        )
    }
    LaunchedEffect(servers) { if (servers.isNotEmpty()) vm.initSmb() }
    fun up() {
        if (search.isNotEmpty()) vm.clearSearch() else vm.navigateUp()
    }
    val canGoUp = path.isNotBlank() && (search.isNotBlank() || drives.none { it.path == path })
    BackHandler(canGoUp && !manage) { up() }
    if (servers.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(if (profile.isGuest) R.string.profile_guest_settings_readonly else R.string.mobile_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!profile.isGuest) {
                    FilledTonalButton(
                        onClick = {
                            editing = SmbServer(
                                name = "",
                                ip = "",
                                port = "445",
                                user = "",
                                password = "",
                                isShared = false,
                                ownerProfileId = profile.id,
                            )
                            manage = true
                        },
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.mobile_add_share))
                    }
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canGoUp) IconButton(onClick = ::up) { Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.mobile_back)) }
            Text(path.ifBlank { stringResource(R.string.mobile_smb) }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (!profile.isGuest) IconButton(onClick = { manage = true }) { Icon(Icons.Outlined.Dns, stringResource(R.string.mobile_smb)) }
        }
        val roots = (drives + pinned).distinctBy { it.path }
        ChoiceStrip(roots.map { it.name }, roots.indexOfFirst { it.path == path }) { vm.loadDirectory(roots[it].path) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ChoiceStrip(listOf(R.string.jellyfin_sort_name, R.string.mobile_date, R.string.mobile_size).map { stringResource(it) }, sort.ordinal) {
                    vm.setSort(SmbSortType.entries[it], order)
                }
            }
            IconButton(onClick = { vm.setSort(sort, if (order == SmbSortOrder.ASC) SmbSortOrder.DESC else SmbSortOrder.ASC) }) {
                Icon(if (order == SmbSortOrder.ASC) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward, stringResource(R.string.mobile_sort))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { MobileError(it, vm::retryCurrentRequest) }
        if (!busy && error == null && files.isEmpty()) Text(stringResource(R.string.mobile_empty), Modifier.padding(16.dp))
        LazyColumn {
            items(files, key = { it.path }) { file ->
                ListItem(
                    headlineContent = { Text(file.name) },
                    leadingContent = { Icon(if (file.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Movie, null) },
                    modifier = Modifier.clickable {
                        if (file.isDirectory) vm.loadDirectory(file.path)
                        else if (externalDisplayCast != null) {
                            val save = !profile.isGuest && !vm.isHistoryDisabledForPath(file.path)
                            val pos = if (save) vm.resumePositionMs(file.path) else 0L
                            externalDisplayCast.onHandoff(
                                moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot(
                                    target = com.beeregg2001.komorebi.media.session.PlaybackTarget.Smb(file, save),
                                    positionMs = pos,
                                    title = file.name,
                                ),
                            )
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        } else if (playback.smbPlayback?.item?.path == file.path) playback.exitMiniPlayer()
                        else {
                            val save = !profile.isGuest && !vm.isHistoryDisabledForPath(file.path)
                            playback.enterSmb(file, if (save) vm.resumePositionMs(file.path) else 0L, save)
                        }
                    },
                    trailingContent = {
                        if (file.isDirectory && !profile.isGuest) Row {
                            IconToggleButton(pinned.any { it.path == file.path }, { vm.togglePin(file) }) {
                                Icon(Icons.Outlined.PushPin, stringResource(R.string.mobile_pin_folder))
                            }
                            IconToggleButton(privateFolders.any { it.trimEnd('/') == file.path.trimEnd('/') }, { vm.toggleNoHistoryFolder(file) }) {
                                Icon(Icons.Outlined.VisibilityOff, stringResource(R.string.mobile_no_history))
                            }
                        }
                    },
                )
            }
        }
    }
    if (manage) {
        val server = editing
        if (server == null) MobileDialog(stringResource(R.string.mobile_smb), { manage = false }) {
            servers.forEach { item ->
                ListItem(headlineContent = { Text(item.name) }, supportingContent = { Text(item.ip) },
                    modifier = Modifier.clickable(enabled = profile.isOwner || !item.effectiveShared) { editing = item })
            }
            Button(onClick = { editing = SmbServer(name = "", ip = "", port = "445", user = "", password = "",
                isShared = false, ownerProfileId = profile.id) }) { Text(stringResource(R.string.mobile_add_share)) }
        } else SmbEditor(server, servers.any { it.id == server.id }, profile.isOwner, settings) {
            editing = null
            if (servers.isEmpty()) manage = false
        }
    }
}

@Composable
private fun SmbEditor(server: SmbServer, exists: Boolean, owner: Boolean, settings: SettingsViewModel, close: () -> Unit) {
    var item by remember(server.id) { mutableStateOf(server) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val valid = item.ip.isNotBlank() && item.port.toIntOrNull() in 1..65535
    fun save(remove: Boolean) {
        scope.launch {
            busy = true
            val result = if (remove) settings.deleteSmbServerResult(item.id) else settings.saveSmbServerResult(item)
            busy = false
            result.onSuccess { close() }.onFailure { message = userFacingFailure(it, "SMB").message }
        }
    }
    MobileDialog(stringResource(R.string.mobile_smb), close) {
        MobileField(item.name, stringResource(R.string.mobile_name)) { item = item.copy(name = it) }
        MobileField(item.ip, stringResource(R.string.appstrings_settings_item_address)) { item = item.copy(ip = it) }
        MobileField(item.port, stringResource(R.string.appstrings_settings_item_port)) { item = item.copy(port = it) }
        MobileField(item.user, stringResource(R.string.setting_text_7d25d9bcaa8b)) { item = item.copy(user = it) }
        OutlinedTextField(item.password, { item = item.copy(password = it) }, singleLine = true,
            label = { Text(stringResource(R.string.setting_text_a9694dc2e83b)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = PasswordVisualTransformation())
        if (owner) ToggleRow(stringResource(R.string.mobile_shared), item.effectiveShared) { item = item.copy(isShared = it) }
        message?.let { Text(it) }
        TextButton(enabled = !busy && valid, onClick = {
            scope.launch {
                busy = true
                message = SmbConnectionTester.test(item.ip, item.port, item.user, item.password).message
                busy = false
            }
        }) { Text(stringResource(R.string.mobile_test)) }
        Button(enabled = !busy && valid && item.name.isNotBlank(), onClick = { save(false) }) { Text(stringResource(R.string.components_save)) }
        if (exists) TextButton(enabled = !busy, onClick = { if (confirm) save(true) else confirm = true }) {
            Text(stringResource(if (confirm) R.string.appstrings_button_confirm else R.string.appstrings_button_delete))
        }
    }
}
