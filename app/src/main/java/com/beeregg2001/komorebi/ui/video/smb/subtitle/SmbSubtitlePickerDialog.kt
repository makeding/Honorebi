@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.smb.subtitle

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.smb.SmbDirectoryReader
import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import com.beeregg2001.komorebi.viewmodel.SmbServer
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos

@Composable
fun SmbSubtitlePickerDialog(
    initialDirectory: String,
    servers: List<SmbServer>,
    onSubtitleLoaded: (SmbSubtitleTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = remember { SmbDirectoryReader() }
    val shareRoot = remember(initialDirectory) {
        val afterScheme = initialDirectory.removePrefix("smb://")
        val hostPort = afterScheme.substringBefore('/')
        val firstShare = afterScheme.substringAfter('/', "").substringBefore('/')
        if (firstShare.isNotEmpty()) "smb://$hostPort/$firstShare/" else "smb://$hostPort/"
    }
    var currentDir by remember(initialDirectory) { mutableStateOf(initialDirectory) }
    var items by remember { mutableStateOf<List<SmbItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val listFocusRequester = remember { FocusRequester() }

    BackHandler { onDismiss() }

    fun loadDirectory(dir: String) {
        currentDir = dir
        isLoading = true
        errorMessage = null
        scope.launch {
            runCatching {
                reader.read(dir, servers)
                    .filter { it.isDirectory || SmbSubtitleParser.isSupportedSubtitleFile(it.name) }
                    .sortedWith(compareByDescending<SmbItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            }.onSuccess {
                items = it
                isLoading = false
            }.onFailure {
                items = emptyList()
                errorMessage = context.getString(R.string.video_folder_load_error)
                isLoading = false
            }
        }
    }

    LaunchedEffect(initialDirectory) {
        loadDirectory(initialDirectory)
    }

    LaunchedEffect(isLoading) {
        if (!isLoading) {
            withFrameNanos { }
            listFocusRequester.safeRequestFocusWithRetry(tag = "SmbSubtitlePickerDialog")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .onPreviewKeyEvent {
                val code = it.nativeKeyEvent.keyCode
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    if (it.type == KeyEventType.KeyDown) onDismiss()
                    true
                } else false
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .height(480.dp)
                .background(colors.surface.copy(alpha = 0.96f), RoundedCornerShape(20.dp))
                .border(1.dp, colors.textPrimary.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.video_ui_0326b28138f0),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Button(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.textPrimary.copy(alpha = 0.08f),
                        contentColor = colors.textPrimary,
                        focusedContainerColor = colors.textPrimary,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_f6c244f98893))
                }
            }

            Text(
                text = currentDir,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val canGoUp = currentDir.length > shareRoot.length
            if (canGoUp) {
                PickerItemRow(
                    title = stringResource(R.string.video_ui_aa9aa5178de9),
                    badge = "",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = {
                        val trimmed = currentDir.trimEnd('/')
                        val parent = trimmed.substringBeforeLast('/') + "/"
                        loadDirectory(if (parent.length >= shareRoot.length) parent else shareRoot)
                    },
                    modifier = Modifier.focusRequester(listFocusRequester),
                )
            }

            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.video_text_6dc96d99ab72), color = colors.textSecondary)
                    }
                }
                errorMessage != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(errorMessage.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                }
                items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.video_text_060196ad8646), color = colors.textSecondary)
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(items, key = { it.path }) { entry ->
                            val extBadge = if (entry.isDirectory) stringResource(R.string.video_folder) else entry.name.substringAfterLast('.', "").uppercase()
                            PickerItemRow(
                                title = entry.name,
                                badge = extBadge,
                                icon = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Subtitles,
                                modifier = if (!canGoUp && items.firstOrNull()?.path == entry.path) {
                                    Modifier.focusRequester(listFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    if (entry.isDirectory) {
                                        loadDirectory(entry.path)
                                    } else {
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            runCatching {
                                                SmbSubtitleLoader.loadTrack(entry.path, entry.name, servers)
                                            }.onSuccess { track ->
                                                onSubtitleLoaded(track)
                                            }.onFailure {
                                                errorMessage = context.getString(R.string.video_subtitle_load_error)
                                                isLoading = false
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerItemRow(
    title: String,
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        colors = ButtonDefaults.colors(
            containerColor = colors.textPrimary.copy(alpha = 0.06f),
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.textPrimary,
            focusedContentColor = Color.Black,
        ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (badge.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                )
            }
        }
    }
}
