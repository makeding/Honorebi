package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.beeregg2001.komorebi.ui.components.SeriesEpisodeMatrixSkeleton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.maskSpoilerSubtitle
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.rememberChannelLogoImageLoader
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.player.policy.selectPreferredEpisodeRecording
import com.beeregg2001.komorebi.viewmodel.ExpandedSeriesState

data class SeriesEpisodeSlot(
    val key: String,
    val label: String,
    val sortOrder: Double,
)

data class SeriesEpisodeChannelRow(
    val channelId: String?,
    val channelName: String,
    val programCount: Int,
    val programs: List<RecordedProgram?>,
)

data class SeriesEpisodeMatrix(
    val slots: List<SeriesEpisodeSlot>,
    val rows: List<SeriesEpisodeChannelRow>,
)

private val episodeRangeRegex = Regex("^(\\d+)-(\\d+)$")

private fun getEpisodeSlots(context: android.content.Context, program: RecordedProgram): List<SeriesEpisodeSlot> {
    val episodeNumber = program.episodeNumber
    if (!episodeNumber.isNullOrBlank()) {
        val range = episodeRangeRegex.matchEntire(episodeNumber)
        val numbers = if (range != null) {
            val start = range.groupValues[1].toInt()
            val end = range.groupValues[2].toInt()
            if (end >= start) (start..end).map(Int::toString) else listOf(episodeNumber)
        } else {
            episodeNumber.split('・')
        }
        return numbers.map { number ->
            SeriesEpisodeSlot("episode:$number", context.getString(R.string.video_episode_number, number), number.toDoubleOrNull() ?: Double.MAX_VALUE)
        }
    }

    val date = program.startTime.substringBefore('T')
    return listOf(SeriesEpisodeSlot("date:$date", date, Double.MAX_VALUE))
}

/** 話数セルの判定（未録画・部分録画の強調）から参照するため公開する。 */
internal fun episodeSlotsFor(context: android.content.Context, program: RecordedProgram): List<SeriesEpisodeSlot> = getEpisodeSlots(context, program)

private val integerEpisodeSlotKey = Regex("^episode:(\\d+)$")

fun buildSeriesEpisodeMatrix(context: android.content.Context, programs: List<RecordedProgram>): SeriesEpisodeMatrix {
    val observed = programs
        .flatMap { getEpisodeSlots(context, it) }
        .distinctBy(SeriesEpisodeSlot::key)
    // HonomiTV と同じく、連続する自然話数の間の欠番も列として並べて欠けていることを見せる。
    val integerSlots = observed.filter { integerEpisodeSlotKey.matchEntire(it.key) != null }
    val slots = if (integerSlots.isEmpty()) {
        observed.sortedWith(compareBy({ it.sortOrder }, { it.key }))
    } else {
        val numbers = integerSlots.map { it.key.removePrefix("episode:").toInt() }
        val filled = (numbers.min()..numbers.max()).map { number ->
            SeriesEpisodeSlot("episode:$number", context.getString(R.string.video_episode_number, number), number.toDouble())
        }
        (filled + observed.filter { integerEpisodeSlotKey.matchEntire(it.key) == null })
            .sortedWith(compareBy({ it.sortOrder }, { it.key }))
    }
    val rows = programs.groupBy { it.channel?.id ?: "unknown" }.values.map { channelPrograms ->
        val programsBySlot = mutableMapOf<String, RecordedProgram>()
        channelPrograms.forEach { program ->
            getEpisodeSlots(context, program).forEach { slot ->
                programsBySlot[slot.key] = selectPreferredEpisodeRecording(
                    listOfNotNull(programsBySlot[slot.key], program),
                ) ?: program
            }
        }
        SeriesEpisodeChannelRow(
            channelId = channelPrograms.first().channel?.id,
            channelName = channelPrograms.first().channel?.name ?: context.getString(R.string.video_no_channel_info),
            programCount = channelPrograms.size,
            programs = slots.map { programsBySlot[it.key] },
        )
    }
    return SeriesEpisodeMatrix(slots, rows)
}

@Composable
fun SeriesEpisodeMatrixContent(
    title: String,
    state: ExpandedSeriesState,
    konomiIp: String,
    konomiPort: String,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onOpenNavPane: () -> Unit,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val matrix = remember(state.programs, localeConfig) { buildSeriesEpisodeMatrix(context, state.programs) }
    val horizontalScrollState = rememberScrollState()
    val channelWidth = 148.dp
    val episodeWidth = 180.dp
    val rowHeight = 102.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        colors = SurfaceDefaults.colors(containerColor = colors.surface),
        shape = RoundedCornerShape(12.dp),
        border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.14f))),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    color = colors.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.video_episode_total, state.programs.size),
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(14.dp))

            when {
                state.isLoading -> SeriesEpisodeMatrixSkeleton()

                state.errorMessage != null -> Box(
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(state.errorMessage, color = colors.textSecondary) }

                matrix.slots.isEmpty() -> Box(
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.video_text_9cd4ab3e4e5b), color = colors.textSecondary) }

                else -> Row {
                    Column(modifier = Modifier.width(channelWidth)) {
                        MatrixHeader(stringResource(R.string.video_station), Modifier.height(28.dp), colors.textSecondary)
                        matrix.rows.forEach { row ->
                            ChannelHeader(
                                row = row,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                modifier = Modifier.height(rowHeight),
                            )
                        }
                    }
                    Column(modifier = Modifier.horizontalScroll(horizontalScrollState)) {
                        Row(modifier = Modifier.height(28.dp)) {
                            matrix.slots.forEach { slot ->
                                MatrixHeader(slot.label, Modifier.width(episodeWidth), colors.textSecondary)
                            }
                        }
                        matrix.rows.forEach { row ->
                            val firstProgramIndex = row.programs.indexOfFirst { it != null }
                            Row(
                                modifier = Modifier.height(rowHeight),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.programs.forEachIndexed { index, program ->
                                    if (program == null) {
                                        Spacer(
                                            modifier = Modifier
                                                .width(episodeWidth)
                                                .fillMaxHeight()
                                                .padding(vertical = 6.dp)
                                                .background(
                                                    colors.textPrimary.copy(alpha = 0.035f),
                                                    RoundedCornerShape(7.dp),
                                                ),
                                        )
                                    } else {
                                        EpisodeCell(
                                            program = program,
                                            onClick = { onProgramClick(program, null) },
                                            onOpenNavPane = onOpenNavPane,
                                            onBackPress = onBackPress,
                                            isFirstProgram = index == firstProgramIndex,
                                            modifier = Modifier.width(episodeWidth).fillMaxHeight().padding(vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixHeader(text: String, modifier: Modifier, color: Color) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        Text(text = text, color = color, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun ChannelHeader(
    row: SeriesEpisodeChannelRow,
    konomiIp: String,
    konomiPort: String,
    modifier: Modifier,
) {
    val colors = KomorebiTheme.colors
    val imageLoader = rememberChannelLogoImageLoader()
    Row(modifier = modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (row.channelId != null) {
            AsyncImage(
                model = UrlBuilder.getKonomiTvLogoUrl(konomiIp, konomiPort, row.channelId),
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 48.dp, height = 30.dp)
                    .background(Color.White, RoundedCornerShape(5.dp)),
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.channelName,
                color = colors.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = stringResource(R.string.video_episode_total, row.programCount), color = colors.textSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun EpisodeCell(
    program: RecordedProgram,
    onClick: () -> Unit,
    onOpenNavPane: () -> Unit,
    onBackPress: () -> Unit,
    isFirstProgram: Boolean,
    modifier: Modifier,
) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier
            .focusProperties { if (isFirstProgram) left = FocusRequester.Cancel }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when {
                    isFirstProgram && event.key == Key.DirectionLeft -> {
                        onOpenNavPane()
                        true
                    }
                    event.key == Key.Back || event.key == Key.Escape -> {
                        onBackPress()
                        true
                    }
                    else -> false
                }
            },
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(containerColor = colors.surface),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(7.dp)),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = program.apiThumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))),
                ),
            )
            val spoilerBlurEnabled = LocalSpoilerBlurEnabled.current
            val isWatched = program.playbackPosition > 5.0
            val caption = maskSpoilerSubtitle(androidx.compose.ui.platform.LocalContext.current, 
                subtitle = program.subtitle,
                episodeNumber = program.episodeNumber,
                enabled = spoilerBlurEnabled,
                isWatched = isWatched,
            ) ?: program.episodeNumber?.let { stringResource(R.string.video_episode_number, it) }
                ?: maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, program.title, enabled = spoilerBlurEnabled, isWatched = isWatched)
            Text(
                text = caption,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
