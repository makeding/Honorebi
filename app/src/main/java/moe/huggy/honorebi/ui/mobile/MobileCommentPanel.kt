package moe.huggy.honorebi.ui.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.ChapterInfo
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.smb.SmbItem
import com.beeregg2001.komorebi.media.live.LiveChannelSessionToken
import com.beeregg2001.komorebi.media.live.LiveComment
import com.beeregg2001.komorebi.ui.video.player.QuickSwitchSection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal data class MobileLiveCommentItem(
    val text: String,
    val time: String,
    val myPost: Boolean = false,
)

private val COMMENT_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private val NICO_COLOR_OPTIONS = listOf(
    "white" to Color(0xFFFFEAEA),
    "red" to Color(0xFFF02840),
    "pink" to Color(0xFFFD7E80),
    "orange" to Color(0xFFFDA708),
    "yellow" to Color(0xFFFFE133),
    "green" to Color(0xFF64DD17),
    "cyan" to Color(0xFF00D4F5),
    "blue" to Color(0xFF4763FF),
)

private val NICO_POSITION_OPTIONS = listOf(
    "ue" to "上",
    "naka" to "中",
    "shita" to "下",
)

private val NICO_SIZE_OPTIONS = listOf(
    "big" to "大",
    "medium" to "中",
    "small" to "小",
)

/** Owned by one viewing target, not by a particular tab or window size. */
internal class MobileWatchState {
    val details = LazyListState()
    val live = mutableStateListOf<MobileLiveCommentItem>()
    var firstLiveId by mutableLongStateOf(0)
        private set
    var archive by mutableStateOf<List<ArchivedComment>>(emptyList(), referentialEqualityPolicy())
        private set
    var series by mutableStateOf<List<RecordedProgram>>(emptyList())
        private set
    var related by mutableStateOf<List<RecordedProgram>>(emptyList())
        private set
    var position: () -> Long = { 0L }
        private set
    var seek: ((Long) -> Unit)? = null
        private set
    var postComment: (suspend (text: String, color: String, position: String, size: String) -> Result<Unit>)? by mutableStateOf(null)
        private set
    var jellyfinItem by mutableStateOf<JellyfinVodItem?>(null)
        private set
    var jellyfinEpisodes by mutableStateOf<List<JellyfinVodItem>>(emptyList())
        private set
    var jellyfinServerConfig by mutableStateOf<JellyfinServerConfig?>(null)
        private set
    var jellyfinImageUrl: ((itemId: String, imageType: String, maxWidth: Int, maxHeight: Int) -> String)? by mutableStateOf(null)
        private set
    var onSelectJellyfinEpisode: ((JellyfinVodItem) -> Unit)? by mutableStateOf(null)
        private set
    var onNextJellyfinEpisode: (() -> Unit)? by mutableStateOf(null)
        private set
    var smbItem by mutableStateOf<SmbItem?>(null)
        private set
    var smbTitle by mutableStateOf("")
        private set
    var smbLocation by mutableStateOf("")
        private set
    var smbSections by mutableStateOf<List<QuickSwitchSection>>(emptyList())
        private set
    var smbChapters by mutableStateOf<List<ChapterInfo>>(emptyList())
        private set
    var smbSeekToChapter: ((Long) -> Unit)? by mutableStateOf(null)
        private set
    var onNextSmbEpisode: (() -> Unit)? by mutableStateOf(null)
        private set

    @Composable
    fun LiveFeed(
        comments: SharedFlow<LiveComment>,
        token: LiveChannelSessionToken?,
        channelId: String,
        onPostComment: (suspend (text: String, color: String, position: String, size: String) -> Result<Unit>)? = null,
    ) {
        SideEffect {
            postComment = onPostComment
        }
        LaunchedEffect(this, token, channelId) {
            if (token == null || token.channelId != channelId) return@LaunchedEffect
            comments.collect { comment ->
                if (comment.sessionToken != token) return@collect
                if (live.size == 500) {
                    live.removeAt(0)
                    firstLiveId++
                }
                live.add(
                    MobileLiveCommentItem(
                        text = comment.text,
                        time = LocalTime.now().format(COMMENT_TIME_FORMATTER),
                        myPost = comment.myPost,
                    )
                )
            }
        }
    }

    @Composable
    fun RecordingFeed(
        comments: List<ArchivedComment>,
        episodes: List<RecordedProgram>,
        currentPosition: () -> Long,
        performSeek: (Long) -> Unit,
        relatedPrograms: List<RecordedProgram> = emptyList(),
    ) {
        SideEffect {
            archive = comments
            series = episodes
            related = relatedPrograms
            position = currentPosition
            seek = performSeek
            postComment = null
        }
    }

    @Composable
    fun JellyfinFeed(
        item: JellyfinVodItem,
        episodes: List<JellyfinVodItem>,
        serverConfig: JellyfinServerConfig,
        imageUrl: (itemId: String, imageType: String, maxWidth: Int, maxHeight: Int) -> String,
        onSelectEpisode: (JellyfinVodItem) -> Unit,
        onNextEpisode: (() -> Unit)?,
    ) {
        SideEffect {
            jellyfinItem = item
            jellyfinEpisodes = episodes
            jellyfinServerConfig = serverConfig
            jellyfinImageUrl = imageUrl
            onSelectJellyfinEpisode = onSelectEpisode
            onNextJellyfinEpisode = onNextEpisode
        }
    }

    @Composable
    fun SmbFeed(
        item: SmbItem,
        title: String,
        location: String,
        sections: List<QuickSwitchSection>,
        chapters: List<ChapterInfo>,
        onSeekToChapter: (Long) -> Unit,
        onNextEpisode: (() -> Unit)?,
    ) {
        SideEffect {
            smbItem = item
            smbTitle = title
            smbLocation = location
            smbSections = sections
            smbChapters = chapters
            smbSeekToChapter = onSeekToChapter
            onNextSmbEpisode = onNextEpisode
        }
    }
}

@Composable
internal fun MobileCommentPanel(watch: MobileWatchState, recorded: Boolean) = key(watch) {
    val list = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    val count = if (recorded) watch.archive.size else watch.live.size
    var current by remember { mutableIntStateOf(-1) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false }
    }
    if (recorded) {
        LaunchedEffect(watch.archive) {
            while (true) {
                val seconds = watch.position() / 1000.0
                // The playback scheduler keeps the archive sorted, including chase updates.
                val index = watch.archive.binarySearchBy(seconds) { it.time }
                current = if (index < 0) -index - 2 else index
                delay(400)
            }
        }
    }
    val cursor = if (recorded) current else count - 1
    LaunchedEffect(follow, cursor, watch.firstLiveId) {
        if (follow && count > 0) list.scrollToItem(cursor.coerceIn(0, count - 1))
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (count == 0) {
                Text(
                    stringResource(R.string.mobile_empty_comments),
                    Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(top = 4.dp, bottom = if (follow) 8.dp else 64.dp),
            ) {
                if (recorded) {
                    items(count) { index ->
                        val comment = watch.archive[index]
                        val timeMs = (comment.time * 1000).toLong().coerceAtLeast(0)
                        val isCurrent = current == index
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (isCurrent) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f) else Color.Transparent)
                                .clickable { watch.seek?.invoke(timeMs); follow = true }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                clock(timeMs),
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SelectionContainer {
                                Text(
                                    comment.text,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                } else {
                    val first = watch.firstLiveId
                    items(count, key = { first + it }) { index ->
                        val item = watch.live[index]
                        Row(
                            Modifier.fillMaxWidth()
                                .background(
                                    if (item.myPost) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                item.time,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (item.myPost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                            SelectionContainer {
                                Text(
                                    item.text,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = if (item.myPost) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (item.myPost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            if (!follow) {
                FilledTonalButton(
                    onClick = { follow = true },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                ) {
                    Text(stringResource(if (recorded) R.string.mobile_follow_playback else R.string.mobile_latest_comments))
                }
            }
        }
        val postComment = watch.postComment
        if (!recorded && postComment != null) {
            LiveCommentComposer(
                onPost = { text, color, pos, size ->
                    postComment(text, color, pos, size).also { result ->
                        if (result.isSuccess) follow = true
                    }
                },
            )
        }
    }
}

@Composable
private fun LiveCommentComposer(
    onPost: suspend (text: String, color: String, position: String, size: String) -> Result<Unit>,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var colorKey by remember { mutableStateOf("white") }
    var posKey by remember { mutableStateOf("naka") }
    var sizeKey by remember { mutableStateOf("medium") }
    var styleOpen by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val notAllowedMsg = stringResource(R.string.mobile_comment_not_allowed)
    val notConnectedMsg = stringResource(R.string.mobile_comment_not_connected)
    val failedMsg = stringResource(R.string.mobile_comment_send_failed)
    val selectedSwatch = NICO_COLOR_OPTIONS.firstOrNull { it.first == colorKey }?.second ?: Color(0xFFFFEAEA)

    fun submit() {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || sending) return
        scope.launch {
            sending = true
            errorMessage = null
            val result = onPost(trimmed, colorKey, posKey, sizeKey)
            sending = false
            result.onSuccess {
                input = ""
            }.onFailure { err ->
                errorMessage = when (err.message) {
                    "COMMENT_POST_NOT_ALLOWED" -> notAllowedMsg
                    "NOT_CONNECTED" -> notConnectedMsg
                    else -> failedMsg
                }
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            AnimatedVisibility(visible = styleOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NICO_COLOR_OPTIONS.forEach { (key, swatch) ->
                        val active = key == colorKey
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f),
                                    shape = CircleShape,
                                )
                                .clickable { colorKey = key },
                        )
                    }
                    VerticalDivider(Modifier.height(20.dp))
                    NICO_POSITION_OPTIONS.forEach { (key, label) ->
                        StyleMiniChip(label, posKey == key) { posKey = key }
                    }
                    VerticalDivider(Modifier.height(20.dp))
                    NICO_SIZE_OPTIONS.forEach { (key, label) ->
                        StyleMiniChip(label, sizeKey == key) { sizeKey = key }
                    }
                }
            }
            errorMessage?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = { styleOpen = !styleOpen },
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Palette,
                            contentDescription = stringResource(R.string.mobile_comment_style),
                            modifier = Modifier.size(20.dp),
                            tint = if (styleOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(selectedSwatch)
                                .border(1.dp, MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (input.isEmpty()) {
                            Text(
                                stringResource(R.string.mobile_comment_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            )
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = { if (it.length <= 100) input = it; errorMessage = null },
                            singleLine = true,
                            enabled = !sending,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                IconButton(
                    onClick = ::submit,
                    enabled = input.isNotBlank() && !sending,
                    modifier = Modifier.size(36.dp),
                ) {
                    if (sending) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Outlined.Send,
                            contentDescription = stringResource(R.string.mobile_comment_send),
                            modifier = Modifier.size(20.dp),
                            tint = if (input.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleMiniChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
