package com.beeregg2001.komorebi.ui.reserve
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.*
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.dialogForeground
import kotlinx.coroutines.delay

enum class NumberSelectType { START_HOUR, START_MINUTE, END_HOUR, END_MINUTE }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TimeSelectButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.textPrimary.copy(alpha = 0.05f),
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.accent,
            focusedContentColor = dialogForeground(colors.accent)
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun DayOfWeekSelectionDialog(
    initialSelection: Set<Int>,
    onConfirm: (Set<Int>) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KomorebiTheme.colors
    var selected by remember { mutableStateOf(initialSelection) }
    val dayOrder = listOf(1, 2, 3, 4, 5, 6, 0)
    val dayLabels = stringArrayResource(R.array.epg_weekdays_long)

    val firstItemRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { firstItemRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.9f))
            .zIndex(100f)
            .focusGroup()
            .focusProperties { exit = { FocusRequester.Cancel } }
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown &&
                    it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK
                ) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(360.dp)
                .background(colors.surface, RoundedCornerShape(16.dp))
                .border(1.dp, colors.textPrimary.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    stringResource(R.string.epg_select_weekday),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(
                    contentPadding = PaddingValues(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer { clip = false }
                ) {
                    items(dayOrder, key = { it }) { dayValue ->
                        val isSelected = selected.contains(dayValue)
                        val isFirst = dayValue == dayOrder.first()
                        Surface(
                            onClick = {
                                selected =
                                    if (isSelected) selected - dayValue else selected + dayValue
                            },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isSelected) colors.textPrimary.copy(alpha = 0.1f) else Color.Transparent,
                                contentColor = colors.textPrimary,
                                focusedContainerColor = MaterialTheme.colorScheme.primary,
                                focusedContentColor = dialogForeground(MaterialTheme.colorScheme.primary)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isFirst) Modifier.focusRequester(firstItemRequester) else Modifier
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    dayLabels[dayValue] ?: "",
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.Check, contentDescription = null,
                                        tint = LocalContentColor.current,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            DialogActionButton(DialogActionRole.Secondary, onDismiss, Modifier.weight(1f)) { Text(stringResource(R.string.epg_more_7)) }
                            DialogActionButton(DialogActionRole.Primary, { onConfirm(selected) }, Modifier.weight(1f)) { Text(stringResource(R.string.epg_confirm)) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun NumberSelectionDialog(
    title: String,
    range: IntRange,
    initialValue: Int,
    isHour: Boolean = false, // ★ 追加: 時刻を選択しているかのフラグ
    timeFormat: String = "24H", // ★ 追加: フォーマット指定
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KomorebiTheme.colors
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = range.indexOf(initialValue).coerceAtLeast(0)
    )

    val initialItemRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { initialItemRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.9f))
            .zIndex(100f)
            .focusGroup()
            .focusProperties { exit = { FocusRequester.Cancel } }
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown &&
                    it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK
                ) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(200.dp)
                .height(360.dp)
                .background(colors.surface, RoundedCornerShape(16.dp))
                .border(1.dp, colors.textPrimary.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier.padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer { clip = false }
                ) {
                    items(range.toList(), key = { it }) { num ->
                        val isInitial = num == initialValue

                        // ★ 修正: isHour と timeFormat に応じて表示テキストを生成
                        val displayText = if (isHour && timeFormat == "28H" && num < 4) {
                            (num + 24).toString().padStart(2, '0')
                        } else if (isHour && timeFormat == "12H") {
                            val amPm = stringResource(if (num < 12) R.string.epg_am else R.string.epg_pm)
                            val h12 = if (num % 12 == 0) 12 else num % 12
                            "$amPm $h12"
                        } else {
                            String.format("%02d", num)
                        }

                        Surface(
                            onClick = { onConfirm(num) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isInitial) colors.textPrimary.copy(alpha = 0.1f) else Color.Transparent,
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.accent,
                                focusedContentColor = dialogForeground(colors.accent)
                            ),
                            modifier = Modifier
                                .width(120.dp)
                                .then(
                                    if (isInitial) Modifier.focusRequester(initialItemRequester) else Modifier
                                )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = displayText,
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = if (isInitial) FontWeight.Bold else FontWeight.Normal,
                                )
                                if (isInitial) Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                ) else Spacer(Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
