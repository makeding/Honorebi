@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import kotlinx.coroutines.delay

@Composable
fun HomeShortcutChannelDialog(channels: List<Channel>, onSelect: (Channel) -> Unit, onDismiss: () -> Unit) {
    val colors = KomorebiTheme.colors
    val requester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }
    LaunchedEffect(channels) {
        if (channels.isNotEmpty()) {
            delay(80)
            requester.safeRequestFocusWithRetry("HomeShortcutChannel")
        }
    }
    RemoteDialog(
        onDismissRequest = {
            isClosing = true
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DialogBackdropScrim)
                .focusProperties {
                    exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
                }
                .focusGroup()
                .ignoreUnpairedConfirmKeyUp(),
            contentAlignment = Alignment.Center,
        ) {
            ThemedDialogSurface(width = 560.dp) {
                Text(
                    text = stringResource(R.string.home_ui_16),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(14.dp))
                if (channels.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_ui_13),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        itemsIndexed(channels, key = { _, channel -> channel.id }) { index, channel ->
                            ShortcutChannelOptionRow(
                                channel = channel,
                                onClick = {
                                    isClosing = true
                                    onSelect(channel)
                                },
                                modifier = if (index == 0) Modifier.focusRequester(requester) else Modifier,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onDismiss()
                        },
                    ) {
                        Text(stringResource(R.string.home_ui_4))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutChannelOptionRow(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvCardRadiusListRow)
    val channelBadge = channel.channelNumber.takeIf { it.isNotBlank() }
        ?: channel.displayChannelId.takeIf { it.isNotBlank() }
        ?: "—"

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isFocused) colors.accentSoft else colors.surface2)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = channelBadge,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isFocused) colors.accent else colors.textSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (channel.type.isNotBlank()) {
                Text(
                    text = channel.type,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun HomeShortcutEditDialog(
    slotIndex: Int,
    currentShortcut: HomeQuickShortcut?,
    allSlots: List<HomeQuickShortcut?>,
    availableShortcuts: List<HomeQuickShortcut>,
    showResetDefaults: Boolean,
    onSelectShortcut: (HomeQuickShortcut) -> Unit,
    onClearSlot: () -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val targetIndex = remember(availableShortcuts, currentShortcut) {
        availableShortcuts.indexOf(currentShortcut).coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = targetIndex)
    val initialFocusRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }
    var sawBackKeyDown by remember { mutableStateOf(false) }

    LaunchedEffect(slotIndex) {
        delay(80)
        initialFocusRequester.safeRequestFocusWithRetry("HomeShortcutEdit_$slotIndex")
    }

    val usedInOtherSlots = remember(allSlots, slotIndex) {
        allSlots.mapIndexedNotNull { idx, shortcut ->
            if (idx != slotIndex) shortcut else null
        }.toSet()
    }

    RemoteDialog(
        onDismissRequest = {
            isClosing = true
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DialogBackdropScrim)
                .focusProperties {
                    exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
                }
                .focusGroup()
                .ignoreUnpairedConfirmKeyUp()
                .onFocusChanged {
                    if (!it.hasFocus) sawBackKeyDown = false
                }
                .onPreviewKeyEvent { event ->
                    if (event.nativeKeyEvent.keyCode != AndroidKeyEvent.KEYCODE_BACK) {
                        return@onPreviewKeyEvent false
                    }
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                sawBackKeyDown = true
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            if (sawBackKeyDown) {
                                sawBackKeyDown = false
                                if (event.nativeKeyEvent.isCanceled) return@onPreviewKeyEvent true
                                isClosing = true
                                onDismiss()
                            }
                            true
                        }
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            ThemedDialogSurface(width = 520.dp) {
                Text(
                    text = if (currentShortcut == null) stringResource(R.string.home_detail_3) else stringResource(R.string.home_detail_4),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (currentShortcut == null) {
                        stringResource(R.string.home_shortcut_select, slotIndex + 1)
                    } else {
                        stringResource(R.string.home_shortcut_current, slotIndex + 1, stringResource(currentShortcut.titleRes))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(14.dp))

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .testTag("shortcut_options_list")
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                ) {
                    itemsIndexed(availableShortcuts, key = { _, item -> item.name }) { index, shortcut ->
                        val isSelected = shortcut == currentShortcut
                        val isUsedElsewhere = !isSelected && shortcut in usedInOtherSlots
                        ShortcutOptionRow(
                            shortcut = shortcut,
                            isSelected = isSelected,
                            isUsedElsewhere = isUsedElsewhere,
                            onClick = {
                                isClosing = true
                                onSelectShortcut(shortcut)
                            },
                            modifier = Modifier
                                .testTag("shortcut_option_${shortcut.name}")
                                .then(
                                    if (index == targetIndex) {
                                        Modifier.focusRequester(initialFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                ),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onDismiss()
                        },
                        modifier = Modifier.testTag("shortcut_edit_close"),
                    ) {
                        Text(stringResource(R.string.home_ui_4))
                    }
                    if (currentShortcut != null) {
                        DialogActionButton(
                            role = DialogActionRole.Destructive,
                            onClick = {
                                isClosing = true
                                onClearSlot()
                            },
                            modifier = Modifier.testTag("shortcut_edit_clear"),
                        ) {
                            Text(stringResource(R.string.home_ui_17))
                        }
                    }
                    if (showResetDefaults) {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = {
                                isClosing = true
                                onResetDefaults()
                            },
                            modifier = Modifier.testTag("shortcut_edit_reset"),
                        ) {
                            Text(stringResource(R.string.home_ui_18))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutOptionRow(
    shortcut: HomeQuickShortcut,
    isSelected: Boolean,
    isUsedElsewhere: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvCardRadiusListRow)

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) colors.accentSoft else Color.Transparent,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isSelected) {
                Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape)
            } else {
                Border.None
            },
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = homeShortcutIcon(shortcut),
                contentDescription = null,
                tint = if (isSelected || isFocused) colors.accent else colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(shortcut.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(shortcut.descriptionRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                isSelected -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.accentSoft)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_ui_19),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }
                isUsedElsewhere -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.surface2)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_ui_20),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
