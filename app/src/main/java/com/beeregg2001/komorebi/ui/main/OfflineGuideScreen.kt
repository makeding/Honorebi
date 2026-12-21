@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.components.ConnectionFailureReason
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

@Composable
fun OfflineGuideScreen(
    hasOfflineCache: Boolean,
    isDeviceOffline: Boolean,
    onContinueOffline: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    reason: String? = null,
) {
    val colors = KomorebiTheme.colors
    val primaryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(hasOfflineCache) {
        delay(250)
        primaryFocusRequester.safeRequestFocus("OfflineGuide")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.26f else 0.08f))
            .padding(horizontal = 72.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.width(620.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(colors.surface.copy(alpha = 0.72f), CircleShape)
                    .border(1.dp, colors.textPrimary.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = colors.textPrimary.copy(alpha = 0.92f),
                    modifier = Modifier.size(40.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(if (isDeviceOffline) R.string.components_device_offline else R.string.components_server_offline),
                color = colors.textPrimary,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (hasOfflineCache) {
                    stringResource(R.string.components_offline_cache_description)
                } else {
                    stringResource(R.string.components_offline_settings_description)
                },
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier.fillMaxWidth().height(64.dp)
                    .padding(top = 4.dp).testTag("offline-guide-reason"),
                contentAlignment = Alignment.Center,
            ) {
                if (!reason.isNullOrBlank()) {
                    ConnectionFailureReason(reason, Modifier.fillMaxWidth().height(60.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(360.dp)
            ) {
                if (hasOfflineCache) {
                    OfflineGuideButton(
                        text = stringResource(R.string.components_continue_cache),
                        icon = Icons.Default.Storage,
                        isPrimary = true,
                        modifier = Modifier.focusRequester(primaryFocusRequester),
                        onClick = onContinueOffline
                    )
                }

                OfflineGuideButton(
                    text = stringResource(R.string.components_open_connection_settings),
                    icon = Icons.Default.Settings,
                    isPrimary = !hasOfflineCache,
                    modifier = if (!hasOfflineCache) Modifier.focusRequester(primaryFocusRequester) else Modifier,
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun OfflineGuideButton(
    text: String,
    icon: ImageVector,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = KomorebiTheme.colors
    Button(
        onClick = onClick,
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ButtonDefaults.colors(
            containerColor = if (isPrimary) colors.accent else colors.textPrimary.copy(alpha = 0.12f),
            contentColor = if (isPrimary && colors.isDark) Color.Black else colors.textPrimary,
            focusedContainerColor = colors.textPrimary,
            focusedContentColor = if (colors.isDark) Color.Black else Color.White
        ),
        modifier = modifier.width(360.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = text, fontWeight = FontWeight.SemiBold)
        }
    }
}
