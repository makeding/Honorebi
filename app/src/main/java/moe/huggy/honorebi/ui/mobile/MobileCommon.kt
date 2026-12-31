package moe.huggy.honorebi.ui.mobile

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.huggy.honorebi.data.honolink.HonoLinkRoute
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.viewmodel.*
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ChoiceStrip(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected, options.size) {
        if (selected in options.indices) listState.animateScrollToItem(selected)
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(options) { index, title ->
            FilterChip(selected == index, { onSelect(index) }, label = { Text(title, maxLines = 1) })
        }
    }
}

/**
 * HonomiTV Web-style horizontal underlined tab strip (mirrors `.channels-tab` in TV/Home.vue).
 */
@Composable
internal fun WebTabStrip(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    if (options.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(selected, options.size) {
        if (selected in options.indices) listState.animateScrollToItem(selected)
    }
    Column(Modifier.fillMaxWidth()) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().height(42.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(options) { index, title ->
                val isSelected = selected == index
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .defaultMinSize(minWidth = 56.dp)
                        .semantics { this.selected = isSelected }
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true),
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    }
}

@Composable
internal fun rememberSyncedPagerState(
    pageCount: Int,
    selectedPage: Int,
    onPageSelected: (Int) -> Unit,
): PagerState {
    val safeCount = pageCount.coerceAtLeast(1)
    val safeSelected = selectedPage.coerceIn(0, safeCount - 1)
    val pagerState = rememberPagerState(initialPage = safeSelected) { safeCount }
    val latestOnPageSelected by rememberUpdatedState(onPageSelected)
    var lastReportedPage by remember { mutableIntStateOf(safeSelected) }
    LaunchedEffect(pagerState.settledPage, safeCount) {
        val page = pagerState.settledPage.coerceIn(0, safeCount - 1)
        lastReportedPage = page
        latestOnPageSelected(page)
    }
    LaunchedEffect(safeSelected, safeCount) {
        if (safeSelected != lastReportedPage && safeSelected != pagerState.currentPage && !pagerState.isScrollInProgress) {
            lastReportedPage = safeSelected
            pagerState.animateScrollToPage(safeSelected)
        }
    }
    return pagerState
}

@Composable
internal fun MobileSearch(query: String, change: (String) -> Unit, search: (String) -> Unit, clear: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        placeholder = { Text(stringResource(R.string.mobile_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search(query) }),
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = clear) {
                Icon(Icons.Outlined.Clear, stringResource(R.string.components_close))
            }
        },
    )
}

/**
 * Channel logo rendered to match HonomiTV Web (`TV/Home.vue` + `App.vue`):
 * - Broadcast logos use 69x40 (1.725:1) rounded-4dp box with center-crop (`ContentScale.Crop`).
 * - IPTV logos use `#707070` background and `ContentScale.Fit` so transparent white logos stay legible.
 */
@Composable
internal fun ChannelLogoBox(
    logoUrl: String,
    isIptv: Boolean,
    fallbackText: String = "",
    width: Dp = 69.dp,
    height: Dp = 40.dp,
    cornerRadius: Dp = 4.dp,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (isIptv) Color(0xFF707070) else MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier
            .size(width, height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        if (logoUrl.isNotBlank()) {
            val peer by HonoLinkRoute.active.collectAsStateWithLifecycle()
            key(peer?.takeIf { logoUrl.startsWith(it.session.origin + "/") }) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = if (isIptv) ContentScale.Fit else ContentScale.Crop,
                )
            }
        } else if (fallbackText.isNotBlank()) {
            Text(
                fallbackText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isIptv) Color.White else MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

internal fun jikkyoForceColor(force: Int?, defaultColor: Color): Color = when {
    force == null -> defaultColor
    force >= 500 -> Color(0xFFFF5252)
    force >= 200 -> Color(0xFFFFA726)
    force >= 100 -> Color(0xFFFFD54F)
    else -> defaultColor
}

@Composable
internal fun LiveChannelCard(
    channel: Channel,
    logoUrl: String,
    modifier: Modifier = Modifier,
    showNext: Boolean = false,
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    displayJikkyoForce: Int? = channel.jikkyoForce,
    displayViewerCount: Int? = channel.viewerCount,
    alternateChannels: List<Channel> = emptyList(),
    logoUrlFor: ((Channel) -> String)? = null,
    onAlternateClick: ((Channel) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val present = channel.programPresent
    val following = channel.programFollowing
    val progress = remember(present?.startTime, present?.endTime) {
        if (present != null) mobileProgramProgress(present.startTime, present.endTime) else 0f
    }
    val timeRange = remember(present?.startTime, present?.endTime) {
        if (present != null) mobileProgramTimeRange(present.startTime, present.endTime) else ""
    }
    val nextTimeRange = remember(following?.startTime, following?.endTime) {
        if (following != null) mobileProgramTimeRange(following.startTime, following.endTime) else ""
    }
    // Mirrors HonomiTV TV/Home.vue `.channel` card
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelLogoBox(
                        logoUrl = logoUrl,
                        isIptv = channel.type.equals("IPTV", ignoreCase = true),
                        fallbackText = channel.channelNumber,
                        width = 44.dp,
                        height = 25.dp,
                        cornerRadius = 4.dp,
                    )
                    Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
                        Text(
                            if (channel.type.equals("IPTV", ignoreCase = true)) channel.name else "Ch: ${channel.channelNumber} ${channel.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            displayJikkyoForce?.let { force ->
                                val forceColor = jikkyoForceColor(force, MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(
                                        Icons.Outlined.LocalFireDepartment,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = forceColor,
                                    )
                                    Text(
                                        "$force",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = forceColor,
                                        fontWeight = if (force >= 200) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                            displayViewerCount?.let { viewers ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(
                                        Icons.Outlined.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "$viewers",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    if (alternateChannels.isNotEmpty() && onAlternateClick != null) {
                        Row(
                            modifier = Modifier.padding(end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            alternateChannels.take(2).forEach { alt ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { onAlternateClick(alt) },
                                ) {
                                    ChannelLogoBox(
                                        logoUrl = logoUrlFor?.invoke(alt).orEmpty(),
                                        isIptv = alt.type.equals("IPTV", ignoreCase = true),
                                        fallbackText = alt.channelNumber,
                                        width = 38.dp,
                                        height = 22.dp,
                                        cornerRadius = 4.dp,
                                    )
                                }
                            }
                        }
                    }
                    if (onTogglePin != null) {
                        IconButton(onClick = onTogglePin, modifier = Modifier.size(34.dp)) {
                            Icon(
                                if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = null,
                                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
                DecoratedProgramText(
                    text = present?.let { decorateLiveProgramTitle(it.title, it, channel.hasPaidProgram) }
                        ?: stringResource(R.string.appstrings_program_info_none),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    minLines = if (showNext) 1 else 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (timeRange.isNotEmpty()) {
                    Text(
                        timeRange,
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (showNext && present != null && present.description.isNotBlank()) {
                    Text(
                        present.description,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showNext && following != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                "NEXT",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DecoratedProgramText(
                            text = decorateLiveProgramTitle(following.title, following, channel.hasPaidProgram),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (nextTimeRange.isNotEmpty()) {
                            Text(
                                nextTimeRange.substringBefore(" -"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp)),
                trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
internal fun MobileError(message: String, retry: () -> Unit) {
    ListItem(
        headlineContent = { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) },
        trailingContent = { TextButton(onClick = retry) { Text(stringResource(R.string.home_retry)) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun rememberBottomSheetScrollConnection(isAtTop: () -> Boolean): NestedScrollConnection {
    val currentIsAtTop by rememberUpdatedState(isAtTop)
    return remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = when {
                available.y < 0f || source != NestedScrollSource.UserInput -> available.copy(x = 0f)
                consumed.y != 0f || !currentIsAtTop() -> available.copy(x = 0f)
                else -> Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = when {
                available.y < 0f -> available.copy(x = 0f)
                available.y > 0f && (consumed.y != 0f || !currentIsAtTop()) -> available.copy(x = 0f)
                else -> Velocity.Zero
            }
        }
    }
}

@Composable
internal fun MobileDialog(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { DecoratedProgramText(title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = body) },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.components_close)) } },
    )
}

@Composable
internal fun ToggleRow(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onCheckedChange = change)
    }
}

@Composable
internal fun MobileField(value: String, label: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

internal fun mobileTime(iso: String): String = runCatching {
    OffsetDateTime.parse(iso)
        .atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M/d HH:mm"))
}.getOrDefault("")

internal fun mobileProgramTimeRange(startIso: String, endIso: String): String = runCatching {
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("HH:mm")
    val start = OffsetDateTime.parse(startIso).atZoneSameInstant(zone).format(formatter)
    val end = OffsetDateTime.parse(endIso).atZoneSameInstant(zone).format(formatter)
    "$start - $end"
}.getOrDefault("")

internal fun mobileProgramProgress(startIso: String, endIso: String): Float = runCatching {
    val start = OffsetDateTime.parse(startIso).toInstant()
    val end = OffsetDateTime.parse(endIso).toInstant()
    val totalMs = Duration.between(start, end).toMillis()
    if (totalMs <= 0L) 0f
    else (Duration.between(start, java.time.Instant.now()).toMillis().toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
}.getOrDefault(0f)

private val URL_REGEX = Regex("""https?://[^\s<>()「」『』【】、。]+""")

internal fun openInAppBrowser(context: android.content.Context, url: String) {
    val uri = Uri.parse(url)
    val customTabIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        putExtras(android.os.Bundle().apply {
            putBinder("android.support.customtabs.extra.SESSION", null)
        })
        putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
        putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true)
        if (context !is android.app.Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { context.startActivity(customTabIntent) }.onFailure {
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

/**
 * Renders text with clickable auto-linkified `http://` and `https://` URLs matching HonomiTV Web's `Utils.URLtoLink`.
 * Clicking a URL while playing video enters OS PiP automatically (if eligible) before opening the in-app browser tab.
 */
@Composable
internal fun LinkedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize: TextUnit = 13.sp,
    lineHeight: TextUnit = 21.sp,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? MainActivity
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(text, linkColor, activity, context) {
        buildAnnotatedString {
            var cursor = 0
            URL_REGEX.findAll(text).forEach { match ->
                val range = match.range
                if (range.first > cursor) append(text.substring(cursor, range.first))
                val url = match.value
                withLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                        ),
                        linkInteractionListener = {
                            activity?.enterPipIfEligible()
                            openInAppBrowser(context, url)
                        },
                    )
                ) {
                    append(url)
                }
                cursor = range.last + 1
            }
            if (cursor < text.length) append(text.substring(cursor))
        }
    }
    Text(
        text = annotated,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
    )
}
