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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import kotlinx.coroutines.delay

enum class HomeActionRole { PRIMARY, DEFAULT, DESTRUCTIVE }

data class HomeActionItem(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val role: HomeActionRole = HomeActionRole.DEFAULT,
    val onClick: () -> Unit,
)

/**
 * TV remote-friendly vertical action menu dialog for Home section cards.
 * Guards against unpaired KeyUp from long-pressing DPAD_CENTER/ENTER and owns Back dismissal.
 */
@Composable
fun HomeActionDialog(
    title: String,
    subtitle: String? = null,
    actions: List<HomeActionItem>,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val initialFocusRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }
    var sawBackKeyDown by remember { mutableStateOf(false) }

    LaunchedEffect(title, actions.size) {
        delay(80)
        initialFocusRequester.safeRequestFocusWithRetry("HomeActionDialog")
    }

    Dialog(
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
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .testTag("home_action_options_list")
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    itemsIndexed(actions, key = { _, item -> item.id }) { index, item ->
                        HomeActionOptionRow(
                            item = item,
                            onClick = {
                                isClosing = true
                                item.onClick()
                            },
                            modifier = Modifier
                                .testTag("home_action_${item.id}")
                                .then(
                                    if (index == 0) Modifier.focusRequester(initialFocusRequester)
                                    else Modifier
                                ),
                        )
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
                        modifier = Modifier
                            .testTag("home_action_close")
                            .then(
                                if (actions.isEmpty()) Modifier.focusRequester(initialFocusRequester)
                                else Modifier
                            ),
                    ) {
                        Text(stringResource(R.string.home_ui_4))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeActionOptionRow(
    item: HomeActionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvCardRadiusListRow)

    val isPrimary = item.role == HomeActionRole.PRIMARY
    val isDestructive = item.role == HomeActionRole.DESTRUCTIVE

    val containerColor = when {
        isPrimary -> colors.accentSoft
        isDestructive -> colors.danger.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    val focusedContainerColor = when {
        isDestructive -> colors.danger.copy(alpha = 0.22f)
        else -> colors.surface2
    }
    val borderColor = when {
        isDestructive -> colors.danger.copy(alpha = 0.35f)
        isPrimary -> colors.borderSubtle
        else -> Color.Transparent
    }
    val focusedBorderColor = if (isDestructive) colors.danger else colors.accent
    val iconTint = when {
        isDestructive -> colors.danger
        isPrimary || isFocused -> colors.accent
        else -> colors.textSecondary
    }
    val labelColor = when {
        isDestructive && !isFocused -> colors.danger
        else -> colors.textPrimary
    }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            focusedContainerColor = focusedContainerColor,
            contentColor = labelColor,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (borderColor != Color.Transparent) {
                Border(BorderStroke(1.dp, borderColor), shape = shape)
            } else {
                Border.None
            },
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, focusedBorderColor), shape = shape),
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
                imageVector = item.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = labelColor,
                    fontWeight = if (isPrimary || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
