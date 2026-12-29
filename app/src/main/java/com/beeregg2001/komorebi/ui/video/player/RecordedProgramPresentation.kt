package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.api.interceptor.BackendApiException
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.player.PlayerChannelStatus
import com.beeregg2001.komorebi.ui.player.PlayerProgramPanel
import com.beeregg2001.komorebi.viewmodel.VideoPlayerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Request identity fences feedback as well as data when a recording is changed. */
data class ProgramDetailRequest(val programId: Int? = null, val loading: Boolean = false, val error: String? = null)

fun programDetailFailureMessage(context: android.content.Context, error: Throwable): String = when (error) {
    is kotlinx.coroutines.TimeoutCancellationException, is java.net.SocketTimeoutException ->
        context.getString(R.string.video_detail_timeout)
    is BackendApiException ->
        context.getString(R.string.video_detail_backend_error, error.safeCode, error.status)
    is retrofit2.HttpException -> context.getString(R.string.video_detail_http_error, error.code())
    is java.io.IOException -> context.getString(R.string.video_detail_network_error)
    else -> context.getString(R.string.video_detail_read_error)
}

internal data class RecordedProgramPresentation(
    val logoUrl: String = "",
    val cropLogo: Boolean = false,
    val request: ProgramDetailRequest = ProgramDetailRequest(),
    val retry: () -> Unit = {}
)

@Composable
internal fun rememberRecordedProgramPresentation(
    program: RecordedProgram,
    viewModel: VideoPlayerViewModel,
    backend: String,
): RecordedProgramPresentation {
    val request by viewModel.programDetailRequest.collectAsStateWithLifecycle()
    val logo by produceState("", program.channel, backend) {
        value = ""
        val channel = program.channel ?: return@produceState
        try { value = viewModel.recordedChannelLogo(channel) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { /* Fixed logo slot displays the saved channel name. */ }
    }
    return RecordedProgramPresentation(logo, backend == "KONOMITV",
        request.takeIf { it.programId == program.id } ?: ProgramDetailRequest(),
        retry = { viewModel.fetchProgramDetail(program.id) })
}

@Composable
internal fun RecordedProgramStatus(program: RecordedProgram, timeFormat: String, presentation: RecordedProgramPresentation) {
    val unknownSchedule = stringResource(R.string.video_info_no_schedule)
    val schedule = remember(program.startTime, program.endTime, timeFormat, unknownSchedule) {
        formatBroadcastTime(program.startTime, program.endTime, timeFormat) ?: unknownSchedule
    }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.End) {
        PlayerChannelStatus(
            channelName = program.channel?.name.orEmpty(),
            logoUrl = presentation.logoUrl,
            shouldCropLogo = presentation.cropLogo,
            modifier = Modifier.testTag("recorded-channel-status"),
            nameModifier = Modifier.testTag("recorded-channel-name"),
        )
        Text(schedule, color = Color.White, modifier = Modifier.width(380.dp).height(52.dp)
            .testTag("recorded-status-time").padding(top = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 2)
    }
}

@Composable
internal fun ProgramInfoOverlay(
    program: RecordedProgram,
    timeFormat: String,
    presentation: RecordedProgramPresentation,
    onClose: () -> Unit
) {
    val requester = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    BackHandler { onClose() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        requester.safeRequestFocusWithRetry("ProgramInfoOverlay")
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val rows = remember(program, timeFormat, localeConfig) { PlaybackProgramInfoFormatter.format(context, program, timeFormat) }
    PlayerProgramPanel(
        channelName = program.channel?.name.orEmpty(), logoUrl = presentation.logoUrl,
        shouldCropLogo = presentation.cropLogo, title = program.title,
        description = program.description, detail = program.detail,
        metadata = rows.map { it.label to it.value }, scrollState = scroll,
        modifier = Modifier.focusRequester(requester).onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                Key.DirectionUp, Key.DirectionDown -> {
                    val delta = if (it.key == Key.DirectionDown) 160 else -160
                    scope.launch { scroll.animateScrollTo((scroll.value + delta).coerceIn(0, scroll.maxValue)) }
                    true
                }
                Key.Back, Key.Escape -> { onClose(); true }
                else -> false
            }
        }.focusable(),
        feedback = {
            val request = presentation.request
            Text(when {
                request.loading -> stringResource(R.string.video_info_loading)
                request.error != null -> stringResource(R.string.video_info_error, request.error)
                program.detail.isNullOrEmpty() -> stringResource(R.string.video_info_empty_help)
                else -> stringResource(R.string.video_info_help)
            }, color = Color.White.copy(0.8f), modifier = Modifier.weight(1f))
            Box(Modifier.width(120.dp)) {
                if (request.error != null && !request.loading) {
                    Button(onClick = presentation.retry, modifier = Modifier.width(120.dp)) {
                        Text(context.getString(R.string.appstrings_button_retry_tv))
                    }
                }
            }
        }
    )
}
