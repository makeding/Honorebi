@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

internal fun Modifier.settingItemFocus(
    requester: FocusRequester,
    sidebarR: FocusRequester,
    upR: FocusRequester = FocusRequester.Cancel,
    downR: FocusRequester = FocusRequester.Cancel,
): Modifier = this
    .focusRequester(requester)
    .focusProperties {
        left = sidebarR
        up = upR
        down = downR
    }

@Composable
internal fun SettingSectionNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontSize = 13.sp,
        color = KomorebiTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
internal fun SettingSubPageBackRow(
    title: String,
    requester: FocusRequester,
    sidebarR: FocusRequester,
    downR: FocusRequester,
    onClick: (FocusRequester) -> Unit,
    onBack: () -> Unit,
) {
    SettingItem(
        title = title,
        value = "",
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        modifier = Modifier.settingItemFocus(
            requester = requester,
            sidebarR = sidebarR,
            upR = FocusRequester.Cancel,
            downR = downR,
        ),
        onClick = {
            onClick(requester)
            onBack()
        },
    )
}

@Composable
internal fun SettingExpandRow(
    title: String,
    summary: String,
    expanded: Boolean,
    requester: FocusRequester,
    sidebarR: FocusRequester,
    upR: FocusRequester = FocusRequester.Cancel,
    downR: FocusRequester = FocusRequester.Cancel,
    onClick: (FocusRequester) -> Unit,
    onToggle: () -> Unit,
) {
    SettingItem(
        title = title,
        value = if (expanded) stringResource(R.string.setting_text_3da5c1855151) else summary,
        icon = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
        modifier = Modifier.settingItemFocus(
            requester = requester,
            sidebarR = sidebarR,
            upR = upR,
            downR = downR,
        ),
        onClick = {
            onClick(requester)
            onToggle()
        },
    )
}
