package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.live.LiveChannelSessionToken
import com.beeregg2001.komorebi.media.live.LiveComment
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

/** Owned by one viewing target, not by a particular tab or window size. */
internal class MobileWatchState {
    val details = LazyListState()
    val live = mutableStateListOf<String>()
    var firstLiveId by mutableLongStateOf(0)
        private set
    var archive by mutableStateOf<List<ArchivedComment>>(emptyList(), referentialEqualityPolicy())
        private set
    var series by mutableStateOf<List<RecordedProgram>>(emptyList())
        private set
    var position: () -> Long = { 0L }
        private set
    var seek: ((Long) -> Unit)? = null
        private set

    @Composable
    fun LiveFeed(comments: SharedFlow<LiveComment>, token: LiveChannelSessionToken?, channelId: String) {
        LaunchedEffect(this, token, channelId) {
            if (token == null || token.channelId != channelId) return@LaunchedEffect
            comments.collect { comment ->
                if (comment.sessionToken != token) return@collect
                if (live.size == 500) {
                    live.removeAt(0)
                    firstLiveId++
                }
                live.add(comment.text)
            }
        }
    }

    @Composable
    fun RecordingFeed(
        comments: List<ArchivedComment>, episodes: List<RecordedProgram>,
        currentPosition: () -> Long, performSeek: (Long) -> Unit,
    ) {
        SideEffect {
            archive = comments
            series = episodes
            position = currentPosition
            seek = performSeek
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
    Box(Modifier.fillMaxSize()) {
        if (count == 0) Text(stringResource(R.string.mobile_empty_comments), Modifier.align(Alignment.Center))
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = if (follow) 8.dp else 64.dp)) {
            if (recorded) {
                items(count) { index ->
                    val comment = watch.archive[index]
                    val timeMs = (comment.time * 1000).toLong().coerceAtLeast(0)
                    val isCurrent = current == index
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (isCurrent) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f) else Color.Transparent)
                            .clickable { watch.seek?.invoke(timeMs); follow = true }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            clock(timeMs),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            comment.text,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                val first = watch.firstLiveId
                items(count, key = { first + it }) { index ->
                    Text(
                        watch.live[index],
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }
        if (!follow) FilledTonalButton(
            onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
        ) {
            Text(stringResource(if (recorded) R.string.mobile_follow_playback else R.string.mobile_latest_comments))
        }
    }
}
