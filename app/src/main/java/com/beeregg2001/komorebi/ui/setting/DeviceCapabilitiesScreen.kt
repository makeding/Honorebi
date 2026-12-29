@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.getSeasonalBackgroundBrush
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun DeviceCapabilitiesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val report = remember(context) { DeviceCapabilityDetector.detect(context) }
    DeviceCapabilitiesScreen(report, onBack)
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun DeviceCapabilitiesScreen(report: DeviceCapabilityReport, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val closeRequester = remember { FocusRequester() }
    val detailScrollState = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val backgroundBrush = getSeasonalBackgroundBrush(KomorebiTheme.theme, remember { LocalTime.now() })

    LaunchedEffect(Unit) {
        delay(120)
        closeRequester.safeRequestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .background(backgroundBrush)
            .padding(horizontal = 56.dp, vertical = 38.dp)
            .handleSettingBackKey(usePreview = true) { onBack() }
            .onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.DirectionDown -> {
                        if (detailScrollState.canScrollForward) {
                            scope.launch {
                                detailScrollState.animateScrollTo(
                                    (detailScrollState.value + 220).coerceAtMost(detailScrollState.maxValue)
                                )
                            }
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (detailScrollState.canScrollBackward) {
                            scope.launch {
                                detailScrollState.animateScrollTo(
                                    (detailScrollState.value - 220).coerceAtLeast(0)
                                )
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Memory, null, tint = colors.accent, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(R.string.setting_text_3d47d39253a9), style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                Text("${report.deviceName} / ${report.androidVersion}", color = colors.textSecondary)
            }
        }

        Spacer(Modifier.height(28.dp))
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            CapabilityCard(context.getString(R.string.setting_text_af6bb6e90099), Modifier.weight(0.9f).fillMaxHeight()) {
                CapabilityVerdict(
                    title = "BS4K (3840×2160 / 59.94p)",
                    supported = report.supportsBs4kDirect,
                    supportedText = context.getString(R.string.setting_text_09f85ce4fcfc),
                    unsupportedText = context.getString(R.string.setting_text_c036b4fdd664)
                )
                Spacer(Modifier.height(22.dp))
                CapabilityVerdict(
                    title = "BS8K (7680×4320 / 59.94p)",
                    supported = report.supportsBs8kDirect,
                    supportedText = context.getString(R.string.setting_text_09f85ce4fcfc),
                    unsupportedText = stringResource(
                        if (report.supports8k30 && !report.supports8k60) R.string.setting_text_a861bcae2804
                        else R.string.setting_text_c036b4fdd664,
                    )
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.setting_text_a14497ab107f),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            CapabilityCard(context.getString(R.string.setting_text_3e503a45a33d), Modifier.weight(1.1f).fillMaxHeight()) {
                Column(
                    modifier = Modifier.verticalScroll(detailScrollState),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    CapabilityDetail(context.getString(R.string.setting_text_115d79905ba0),
                        report.maxReportedMode ?: stringResource(R.string.setting_text_23bc9a5c29f6))
                    CapabilityDetail("HEVC Main10", yesNo(context, report.supportsHevcMain10))
                    CapabilityDetail("4K / 60fps", yesNo(context, report.supports4k60))
                    CapabilityDetail("8K / 30fps", yesNo(context, report.supports8k30))
                    CapabilityDetail("8K / 60fps", yesNo(context, report.supports8k60))
                    CapabilityDetail(context.getString(R.string.setting_text_2beba6c3f55f), report.hdrTypes.ifEmpty { listOf(context.getString(R.string.setting_text_23bc9a5c29f6)) }.joinToString(" / "))
                    CapabilityDetail(
                        context.getString(R.string.setting_text_ed51453a7520),
                        report.maxReportedAudioChannels?.let { context.getString(R.string.setting_text_cd9f971d8e67 , it) } ?: context.getString(R.string.setting_text_75e9dd8f7631)
                    )
                    CapabilityDetail(
                        context.getString(R.string.setting_text_c05567bbe5a6),
                        context.getString(R.string.setting_text_d4944e984ba3)
                    )
                    CapabilityDetail(
                        context.getString(R.string.setting_text_58dacb0c450d),
                        report.hevcDecoders.ifEmpty { listOf(context.getString(R.string.setting_text_23bc9a5c29f6)) }.joinToString("\n")
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (detailScrollState.maxValue > 0) {
                Text(stringResource(R.string.setting_text_ddfe6afcb54d), color = colors.textSecondary)
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onBack,
                modifier = Modifier.width(180.dp).focusRequester(closeRequester)
            ) { Text(stringResource(R.string.setting_text_3da5c1855151)) }
        }
    }
}

@Composable
private fun CapabilityCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = KomorebiTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = SurfaceDefaults.colors(containerColor = colors.surface.copy(alpha = 0.92f))
    ) {
        Column(modifier = Modifier.padding(28.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            content()
        }
    }
}

@Composable
private fun CapabilityVerdict(
    title: String,
    supported: Boolean,
    supportedText: String,
    unsupportedText: String
) {
    val colors = KomorebiTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (supported) Icons.Default.CheckCircle else Icons.Default.Warning,
            null,
            tint = if (supported) androidx.compose.ui.graphics.Color(0xFF4CAF50) else androidx.compose.ui.graphics.Color(0xFFFFB300),
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(if (supported) supportedText else unsupportedText, color = colors.textSecondary)
        }
    }
}

@Composable
private fun CapabilityDetail(label: String, value: String) {
    val colors = KomorebiTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = colors.textSecondary, modifier = Modifier.weight(0.48f))
        Text(value, color = colors.textPrimary, modifier = Modifier.weight(0.52f), fontWeight = FontWeight.SemiBold)
    }
}

private fun yesNo(context: android.content.Context, value: Boolean): String = if (value) context.getString(R.string.setting_text_ec4a5ff3ec82) else context.getString(R.string.setting_text_12ea2ab16346)
