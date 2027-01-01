package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import java.time.OffsetDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
internal fun MobileReservations(
    stations: List<Channel>, logos: Map<String, String>, ranking: Boolean, play: (Channel) -> Unit,
    chase: (RecordedProgram) -> Unit,
    home: HomeViewModel? = null,
    vm: ReserveViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val items by vm.reserves.collectAsStateWithLifecycle()
    val rules by vm.conditions.collectAsStateWithLifecycle()
    val pending by vm.isRefreshing.collectAsStateWithLifecycle()
    val busy by vm.isLoading.collectAsStateWithLifecycle()
    val error by vm.reservesError.collectAsStateWithLifecycle()
    val ruleError by vm.conditionsError.collectAsStateWithLifecycle()
    val ranked by vm.toruRankingPrograms.collectAsStateWithLifecycle()
    val rankFilter by vm.toruRankingFilter.collectAsStateWithLifecycle()
    val rankError by vm.toruRankingError.collectAsStateWithLifecycle()
    val rankLoading by vm.isToruRankingLoading.collectAsStateWithLifecycle()
    val picks = home?.genrePickupPrograms?.collectAsStateWithLifecycle()?.value.orEmpty()
    var editing by remember { mutableStateOf<ReserveItem?>(null) }
    var rule by remember { mutableStateOf<ReservationCondition?>(null) }
    var selected by remember { mutableStateOf<Pair<EpgProgram, String?>?>(null) }
    val rankTabIndex = if (ranking) 2 else -1
    val picksTabIndex = if (home != null) (if (ranking) 3 else 2) else -1
    val labels = buildList {
        add(stringResource(R.string.mobile_schedule))
        add(stringResource(R.string.mobile_rules))
        if (ranking) add(stringResource(R.string.mobile_rank))
        if (home != null) add(stringResource(R.string.mobile_picks))
    }
    LaunchedEffect(vm) { vm.refreshAll() }
    LaunchedEffect(tab, ranking) { if (ranking && tab == rankTabIndex) vm.refreshToruRanking() }
    LaunchedEffect(tab, home) { if (home != null && tab == picksTabIndex) home.refreshHomeDataIfStale() }
    RegisterMobileRefresh(
        enabled = !(pending || busy || rankLoading),
        onClick = {
            when (tab) {
                rankTabIndex -> vm.refreshToruRanking()
                picksTabIndex -> home?.refreshHomeData()
                else -> vm.refreshAll()
            }
        },
    )
    Column(Modifier.fillMaxSize()) {
        val pagerState = rememberSyncedPagerState(labels.size, tab) { tab = it }
        WebTabStrip(labels, pagerState.currentPage) { tab = it }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(Modifier.fillMaxSize()) {
        val linkConnecting = LocalHonoLinkState.current is LinkState.Connecting
        val failure = when (page) {
            0 -> error?.message
            1 -> ruleError?.message
            rankTabIndex -> rankError
            else -> null
        }
        val showSkeleton = when (page) {
            0 -> items.isEmpty() && (busy || pending || linkConnecting)
            1 -> rules.isEmpty() && (busy || pending || linkConnecting)
            rankTabIndex -> ranked.isEmpty() && (rankLoading || linkConnecting)
            picksTabIndex -> picks.isEmpty() && linkConnecting
            else -> false
        }
        if (failure != null && !showSkeleton) MobileError(failure) { if (page == rankTabIndex) vm.refreshToruRanking() else vm.refreshAll() }
        if (ranking && page == rankTabIndex) {
            val filters = ToruRankingFilterOption.entries
            ChoiceStrip(filters.map { it.genre ?: it.channelType ?: stringResource(R.string.mobile_all) }, rankFilter.ordinal) {
                vm.selectToruRankingFilter(filters[it])
            }
        }
        if (showSkeleton) {
            MobileReservationsSkeleton()
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (page) {
                0 -> items(items, key = { it.id }) { item ->
                    val isIptv = item.channel.type.equals("IPTV", ignoreCase = true)
                    val isConflict = item.recordingAvailability in listOf("Partial", "Partially", "None", "Unavailable")
                    val cardBg = MaterialTheme.colorScheme.surfaceContainer
                    Surface(
                        onClick = { vm.refreshReserveItem(item.id) { current -> editing = current ?: item } },
                        shape = RoundedCornerShape(8.dp),
                        color = cardBg,
                    ) {
                        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            item.gguideImageUrl?.let { url ->
                                ImmersiveMediaCardBackdrop(url, cardBg)
                            }
                            Column(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ChannelLogoBox(
                                        logoUrl = logos[item.channel.id].orEmpty(),
                                        isIptv = isIptv,
                                        fallbackText = item.channel.channelNumber,
                                        width = 36.dp,
                                        height = 20.dp,
                                        cornerRadius = 3.dp,
                                    )
                                    Text(
                                        if (isIptv) item.channel.name else "Ch: ${item.channel.channelNumber} ${item.channel.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                DecoratedProgramText(
                                    item.program.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val startStr = item.program.startTime.takeIf { it.isNotBlank() }?.let(::mobileTime).orEmpty()
                                val endClock = item.program.endTime.takeIf { it.isNotBlank() }?.let {
                                    mobileProgramTimeRange(it, it).substringBefore(" -").takeIf { c -> c.isNotBlank() }
                                }
                                val timeStr = when {
                                    startStr.isNotEmpty() && !endClock.isNullOrBlank() -> "$startStr - $endClock"
                                    else -> startStr
                                }
                                if (timeStr.isNotEmpty()) {
                                    Text(timeStr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (item.isRecordingInProgress || isConflict || item.comment.isNotBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (item.isRecordingInProgress) {
                                            Surface(shape = RoundedCornerShape(4.dp), color = Color(0xFFD32F2F)) {
                                                Text(
                                                    stringResource(R.string.appstrings_status_recording),
                                                    fontSize = 10.sp,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        if (isConflict) {
                                            Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.errorContainer) {
                                                Text(
                                                    stringResource(R.string.mobile_conflict),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        val statusNote = listOfNotNull(
                                            if (item.isRecordingInProgress && !endClock.isNullOrBlank()) {
                                                stringResource(R.string.mobile_recording_ends_at, endClock)
                                            } else null,
                                            item.comment.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                        if (statusNote.isNotEmpty()) {
                                            Text(
                                                statusNote,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> items(rules, key = { it.id }) { entry ->
                    Surface(
                        onClick = { rule = entry },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    entry.programSearchCondition.keyword,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.programSearchCondition.note.isNotBlank()) {
                                    Text(
                                        entry.programSearchCondition.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    "${entry.reservationCount}件",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                rankTabIndex -> items(ranked.indices.toList()) { idx ->
                    val program = ranked[idx]
                    Surface(
                        onClick = { selected = program to null },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (idx < 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    "#${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (idx < 3) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                DecoratedProgramText(
                                    program.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    mobileTime(program.start_time),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                picksTabIndex -> items(picks) { (program, channelName) ->
                    val cardBg = MaterialTheme.colorScheme.surfaceContainer
                    Surface(
                        onClick = { selected = program to channelName },
                        shape = RoundedCornerShape(8.dp),
                        color = cardBg,
                    ) {
                        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            program.gguideImageUrl?.let { url ->
                                ImmersiveMediaCardBackdrop(url, cardBg)
                            }
                            Column(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    listOfNotNull(channelName.takeIf { it.isNotBlank() }, mobileTime(program.start_time).takeIf { it.isNotBlank() }).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                DecoratedProgramText(
                                    program.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (program.description.isNotBlank()) {
                                    Text(
                                        program.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!busy && !pending && !rankLoading && failure == null &&
                when (page) {
                    0 -> items.isEmpty()
                    1 -> rules.isEmpty()
                    rankTabIndex -> ranked.isEmpty()
                    picksTabIndex -> picks.isEmpty()
                    else -> false
                }
            ) item { Text(stringResource(R.string.mobile_empty), Modifier.padding(20.dp)) }
        }
            }
        }
    }
    editing?.let { item ->
        MobileDialog(item.program.title, { editing = null }) {
            item.program.description?.let { Text(it) }
            SingleEditor(item.program.id, item, vm) { editing = null }
        }
    }
    rule?.let { entry ->
        MobileDialog(stringResource(R.string.mobile_rules), { rule = null }) {
            RuleEditor(vm, entry, null, null) { rule = null }
            val related = items.filter { it.comment == "EPG自動予約(" + entry.programSearchCondition.keyword + ")" }
            related.forEach { item ->
                TextButton(onClick = { editing = item; rule = null }) { Text(item.program.title) }
            }
        }
    }
    selected?.let { (p, chName) ->
        ProgrammeDialog(p, null, stations, logos, true, vm, play, chase, channelName = chName) { selected = null }
    }
}

@Composable
private fun BoxScope.ImmersiveMediaCardBackdrop(imageUrl: String, surfaceColor: Color) {
    AsyncImage(
        model = imageUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxWidth(0.58f)
            .fillMaxHeight()
            .alpha(0.75f),
    )
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(
                Brush.horizontalGradient(
                    0.0f to surfaceColor,
                    0.42f to surfaceColor,
                    0.66f to surfaceColor.copy(alpha = 0.72f),
                    1.0f to surfaceColor.copy(alpha = 0.18f),
                )
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProgrammeDialog(
    program: EpgProgram, channel: EpgChannel?, stations: List<Channel>, logos: Map<String, String>, canReserve: Boolean,
    reservations: ReserveViewModel, play: (Channel) -> Unit, chase: (RecordedProgram) -> Unit,
    channelName: String? = null,
    close: () -> Unit,
) {
    val station = stations.find { it.id == program.channel_id || it.displayChannelId == channel?.display_channel_id }
    val reserved by reservations.reserves.collectAsStateWithLifecycle()
    val item = reserved.find { it.program.id == program.id }
    val now = OffsetDateTime.now()
    val upcoming = runCatching { OffsetDateTime.parse(program.end_time).isAfter(now) }.getOrDefault(false)
    val live = upcoming && runCatching { !OffsetDateTime.parse(program.start_time).isAfter(now) }.getOrDefault(false)
    var page by remember(program.id) { mutableIntStateOf(0) }
    var chaseError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val unavailable = stringResource(R.string.mobile_empty)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    val sheetScrollConnection = rememberBottomSheetScrollConnection { scrollState.value == 0 }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .nestedScroll(sheetScrollConnection)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (page != 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { page = 0 }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                    }
                    Text(
                        stringResource(if (page == 1) (if (item == null) R.string.mobile_record else R.string.mobile_edit) else R.string.mobile_rules),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            when (page) {
                1 -> SingleEditor(program.id, item, reservations, close)
                2 -> RuleEditor(reservations, null, program, channel, close)
                else -> QuickSearchSelectionContainer(onBeforeAction = close) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val logoId = station?.id ?: channel?.id ?: program.channel_id
                    val chNumber = station?.channelNumber ?: channel?.channel_number.orEmpty()
                    val chName = station?.name ?: channel?.name ?: channelName.orEmpty()
                    val isIptv = (station?.type ?: channel?.type).equals("IPTV", ignoreCase = true)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChannelLogoBox(
                            logoUrl = logos[logoId].orEmpty(),
                            isIptv = isIptv,
                            fallbackText = chNumber,
                            width = 44.dp,
                            height = 26.dp,
                            cornerRadius = 3.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            if (chName.isNotBlank()) {
                                Text(
                                    if (!isIptv && chNumber.isNotBlank()) "Ch: $chNumber $chName" else chName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                mobileTime(program.start_time) + " – " + mobileTime(program.end_time).substringAfter(" "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    DecoratedProgramText(
                        text = program.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    (program.gguideImageUrl ?: item?.gguideImageUrl)?.let {
                        AsyncImage(
                            it, null,
                            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    val reservable = canReserve && upcoming && !program.source.equals("Jellyfin", true) &&
                        (channel?.capabilities?.recording == true || station?.capabilities?.recording == true ||
                            (channel == null && program.source == "Broadcast") || item != null)
                    if ((live && station != null) || reservable) {
                        DisableSelection {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (live && station != null) {
                                Button(onClick = { close(); play(station) }, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.video_play))
                                }
                                if (canReserve && item?.isRecordingInProgress == true) {
                                    val records: RecordViewModel = hiltViewModel()
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            when (val result = records.fetchCurrentRecordingForChannel(station)) {
                                                is ChaseRecordingLookupResult.Found -> { close(); chase(result.program) }
                                                is ChaseRecordingLookupResult.Failure -> chaseError = result.failure.message
                                                ChaseRecordingLookupResult.Unavailable -> chaseError = unavailable
                                            }
                                        }
                                    }) { Text(stringResource(R.string.mobile_play_chase)) }
                                }
                            }
                            if (reservable) {
                                if (live && station != null) {
                                    OutlinedButton(onClick = { page = 1 }) {
                                        Text(stringResource(if (item == null) R.string.mobile_record else R.string.mobile_edit))
                                    }
                                } else {
                                    Button(onClick = { page = 1 }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(if (item == null) R.string.mobile_record else R.string.mobile_edit))
                                    }
                                    OutlinedButton(onClick = { page = 2 }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.mobile_rules))
                                    }
                                }
                            }
                        }
                        if (reservable && live && station != null) {
                            TextButton(onClick = { page = 2 }) { Text(stringResource(R.string.mobile_rules)) }
                        }
                        }
                        chaseError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                    if (program.description.isNotBlank()) {
                        LinkedText(program.description, fontSize = 13.5.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    program.detail?.forEach { (title, text) ->
                        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            LinkedText(text, fontSize = 13.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SingleEditor(id: String, item: ReserveItem?, vm: ReserveViewModel, done: () -> Unit) {
    var options by remember { mutableStateOf(item?.recordSettings ?: ReserveRecordSettings()) }
    var before by remember { mutableStateOf(options.startMargin.toString()) }
    var after by remember { mutableStateOf(options.endMargin.toString()) }
    var confirm by remember { mutableStateOf(false) }
    val busy by vm.isSingleReservationSubmitting.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    fun result(outcome: SingleReservationResult) {
        when (outcome) {
            SingleReservationResult.Success -> done()
            is SingleReservationResult.Failure -> error = outcome.failure.message
            SingleReservationResult.AlreadySubmitting -> Unit
        }
    }
    ToggleRow(stringResource(R.string.mobile_enabled), options.isEnabled) { options = options.copy(isEnabled = it) }
    Text(stringResource(R.string.mobile_priority))
    ChoiceStrip((1..5).map(Int::toString), options.priority - 1) { options = options.copy(priority = it + 1) }
    val modes = listOf("SpecifiedService", "AllServices", "View")
    Text(stringResource(R.string.mobile_record_mode))
    ChoiceStrip(listOf(R.string.mobile_one_service, R.string.mobile_all_services, R.string.mobile_view_only).map { stringResource(it) },
        modes.indexOf(options.recordingMode)) { options = options.copy(recordingMode = modes[it]) }
    MobileField(before, stringResource(R.string.mobile_start_margin)) { before = it }
    MobileField(after, stringResource(R.string.mobile_end_margin)) { after = it }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(enabled = !busy && before.toIntOrNull() != null && after.toIntOrNull() != null, onClick = {
        val data = options.copy(startMargin = before.toInt(), endMargin = after.toInt())
        if (item == null) vm.addReserveWithSettings(id, data, ::result) else vm.updateReservation(item, data, ::result)
    }) { Text(stringResource(R.string.components_save)) }
    if (item != null) TextButton(enabled = !busy, onClick = {
        if (confirm) vm.deleteReservation(item.id, ::result) else confirm = true
    }) { Text(stringResource(if (confirm) R.string.appstrings_button_delete else R.string.mobile_cancel_record)) }
}

@Composable
private fun RuleEditor(
    vm: ReserveViewModel, rule: ReservationCondition?, program: EpgProgram?, channel: EpgChannel?, done: () -> Unit,
) {
    val previous = rule?.programSearchCondition
    val times = previous?.dateRanges.orEmpty()
    var keyword by remember { mutableStateOf(previous?.keyword ?: program?.title.orEmpty()) }
    var exclude by remember { mutableStateOf(previous?.excludeKeyword.orEmpty()) }
    var enabled by remember { mutableStateOf(previous?.isEnabled ?: true) }
    var titleOnly by remember { mutableStateOf(previous?.isTitleOnly ?: false) }
    var fuzzy by remember { mutableStateOf(previous?.isFuzzySearchEnabled ?: false) }
    var priority by remember { mutableIntStateOf(rule?.recordSettings?.priority ?: 3) }
    var days by remember { mutableStateOf(if (times.isEmpty()) (0..6).toSet() else times.map { it.startDayOfWeek }.toSet()) }
    var start by remember { mutableStateOf(times.firstOrNull()?.let { LocalTime.of(it.startHour, it.startMinute).toString() } ?: "00:00") }
    var end by remember { mutableStateOf(times.firstOrNull()?.let { LocalTime.of(it.endHour, it.endMinute).toString() } ?: "23:59") }
    var error by remember { mutableStateOf<String?>(null) }
    var related by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val busy by vm.isLoading.collectAsStateWithLifecycle()
    val fail: (UserFacingFailure) -> Unit = { error = it.message }
    if (rule != null) ToggleRow(stringResource(R.string.mobile_enabled), enabled) { enabled = it }
    MobileField(keyword, stringResource(R.string.mobile_keyword)) { keyword = it }
    MobileField(exclude, stringResource(R.string.mobile_exclude)) { exclude = it }
    ToggleRow(stringResource(R.string.mobile_title_only), titleOnly) { titleOnly = it }
    ToggleRow(stringResource(R.string.mobile_fuzzy), fuzzy) { fuzzy = it }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        stringArrayResource(R.array.epg_weekdays_short).forEachIndexed { index, day ->
            FilterChip(index in days, { days = if (index in days) days - index else days + index }, label = { Text(day) })
        }
    }
    MobileField(start, stringResource(R.string.mobile_start) + " (HH:mm)") { start = it }
    MobileField(end, stringResource(R.string.mobile_end) + " (HH:mm)") { end = it }
    Text(stringResource(R.string.mobile_priority))
    ChoiceStrip((1..5).map(Int::toString), priority - 1) { priority = it + 1 }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val pattern = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
    Button(enabled = !busy && keyword.isNotBlank() && days.isNotEmpty() && pattern.matches(start) && pattern.matches(end), onClick = {
        val from = LocalTime.parse(start)
        val until = LocalTime.parse(end)
        if (rule != null) {
            vm.updateEpgReserve(rule, enabled, keyword, days, from.hour, from.minute, until.hour, until.minute,
                exclude, titleOnly, rule.programSearchCondition.broadcastType, fuzzy, rule.programSearchCondition.duplicateTitleCheckScope,
                priority, rule.recordSettings.isEventRelayFollowEnabled, rule.recordSettings.isExactRecordingEnabled, fail, done)
        } else {
            val network = channel?.network_id ?: program?.network_id ?: 0
            val ts = channel?.transport_stream_id ?: if (network in 32736..32742) network else 0
            vm.addEpgReserve(keyword, network, ts, channel?.service_id ?: program?.service_id ?: 0,
                days, from.hour, from.minute, until.hour, until.minute, exclude, titleOnly, "All", fuzzy, "None", priority,
                true, false, fail, done)
        }
    }) { Text(stringResource(R.string.components_save)) }
    if (rule != null) {
        if (deleting) ToggleRow(stringResource(R.string.mobile_related), related) { related = it }
        TextButton(enabled = !busy, onClick = {
            if (deleting) vm.deleteConditionWithCleanup(rule, related, fail, done) else deleting = true
        }) { Text(stringResource(if (deleting) R.string.appstrings_button_confirm else R.string.appstrings_button_delete)) }
    }
}
