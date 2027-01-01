package moe.huggy.honorebi.ui.mobile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector
import com.beeregg2001.komorebi.ui.setting.OssLibrary
import com.beeregg2001.komorebi.ui.setting.ossLibraries
import com.beeregg2001.komorebi.util.AppRestart
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun MobileAbout(settings: SettingsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val receiveBetaUpdates by settings.receiveBetaUpdates.collectAsStateWithLifecycle()
    val debugMenuEnabled by settings.debugMenuEnabled.collectAsStateWithLifecycle()
    val updateState by settings.updateState.collectAsStateWithLifecycle()

    var versionPresses by remember { mutableIntStateOf(0) }
    var onFire by remember { mutableStateOf(false) }
    var debugPresses by remember { mutableIntStateOf(0) }

    var showCapabilities by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showRestartConfirm by remember { mutableStateOf(false) }
    var manualCheckPending by remember { mutableStateOf(false) }

    LaunchedEffect(updateState, manualCheckPending) {
        if (!manualCheckPending) return@LaunchedEffect
        when (val state = updateState) {
            is UpdateState.UpToDate -> {
                Toast.makeText(context, context.getString(R.string.setting_text_10e6fbef0c2d), Toast.LENGTH_SHORT).show()
                manualCheckPending = false
            }
            is UpdateState.Error -> {
                Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                manualCheckPending = false
            }
            is UpdateState.UpdateAvailable,
            is UpdateState.Cancelled -> {
                manualCheckPending = false
            }
            else -> Unit
        }
    }

    val isUpdateBusy = updateState is UpdateState.Checking ||
        updateState is UpdateState.Downloading ||
        updateState is UpdateState.ReadyToInstall ||
        updateState is UpdateState.AwaitingInstallConfirmation ||
        updateState is UpdateState.Installing

    val checkStatusText = when (val state = updateState) {
        is UpdateState.Checking -> stringResource(R.string.setting_text_03fc655d6daf)
        is UpdateState.UpToDate -> stringResource(R.string.setting_text_10e6fbef0c2d)
        is UpdateState.UpdateAvailable -> stringResource(R.string.setting_text_a0388a116647) + " (v${state.versionName})"
        is UpdateState.Downloading -> "${stringResource(R.string.components_downloading_update)} (${state.progressPercentage}%)"
        is UpdateState.ReadyToInstall -> stringResource(R.string.components_opening_installer)
        is UpdateState.Installing -> stringResource(R.string.setting_text_1d60be741277)
        is UpdateState.AwaitingInstallConfirmation -> stringResource(R.string.setting_text_93db3844ad11)
        is UpdateState.Cancelled -> stringResource(R.string.setting_text_1ee4d285e1fc)
        else -> stringResource(R.string.setting_text_8ac888c7718d)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (onFire) {
                    val flamePulse by rememberInfiniteTransition(label = "hono").animateFloat(
                        initialValue = 1f,
                        targetValue = 1.16f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(620, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "honoPulse",
                    )
                    Icon(
                        imageVector = Icons.Outlined.LocalFireDepartment,
                        contentDescription = null,
                        tint = Color(0xFFFF7A00),
                        modifier = Modifier
                            .size(92.dp)
                            .graphicsLayer {
                                scaleX = flamePulse
                                scaleY = flamePulse
                            },
                    )
                } else {
                    HonorebiMark(
                        contentDescription = "Honorebi",
                        modifier = Modifier.size(88.dp),
                    )
                }
            }

            Text(
                text = "Honorebi",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Version ${BuildConfig.VERSION_NAME}" + if (moe.huggy.honorebi.data.honolink.HonoLinkPlugin.installed.collectAsStateWithLifecycle().value) " · HonoLink" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))

            // Version & Update section
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Info, null) },
                        headlineContent = { Text("Version") },
                        supportingContent = { Text(BuildConfig.VERSION_NAME) },
                        modifier = Modifier.clickable {
                            if (!onFire) {
                                versionPresses += 1
                                when (versionPresses) {
                                    4 -> Toast.makeText(context, "🔥🔥🔥🔥", Toast.LENGTH_SHORT).show()
                                    5 -> onFire = true
                                }
                            } else if (!debugMenuEnabled) {
                                debugPresses += 1
                                if (debugPresses >= 2) {
                                    scope.launch { settings.actions.unlockDebugMenu() }
                                    Toast.makeText(context, context.getString(R.string.setting_text_c6d96e755ab3), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, context.getString(R.string.setting_text_3ec21ea74bbe), Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.SystemUpdate, null) },
                        headlineContent = { Text(stringResource(R.string.setting_text_faec4d714e44)) },
                        trailingContent = {
                            Switch(
                                checked = receiveBetaUpdates,
                                onCheckedChange = { enabled ->
                                    scope.launch { settings.actions.setReceiveBetaUpdates(enabled) }
                                },
                            )
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ListItem(
                        leadingContent = {
                            if (updateState is UpdateState.Checking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Icon(Icons.Outlined.Refresh, null)
                            }
                        },
                        headlineContent = { Text(stringResource(R.string.setting_text_60be28182169)) },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(checkStatusText)
                                (updateState as? UpdateState.Error)?.message?.let { errorMsg ->
                                    Text(
                                        text = errorMsg,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        modifier = Modifier.clickable(enabled = !isUpdateBusy) {
                            manualCheckPending = true
                            settings.checkForUpdates()
                        },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Device info, GitHub, Licenses, Restart
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Memory, null) },
                            headlineContent = { Text(stringResource(R.string.mobile_device_capabilities)) },
                            trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                            modifier = Modifier.clickable { showCapabilities = true },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Code, null) },
                        headlineContent = { Text(stringResource(R.string.appstrings_settings_item_project_github)) },
                        supportingContent = {
                            Text(
                                AppStrings.PROJECT_GITHUB_URL,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) },
                        modifier = Modifier.clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppStrings.PROJECT_GITHUB_URL)))
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Info, null) },
                        headlineContent = { Text(stringResource(R.string.appstrings_settings_item_oss_licenses)) },
                        trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                        modifier = Modifier.clickable { showLicenses = true },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.RestartAlt, null) },
                        headlineContent = { Text(stringResource(R.string.appstrings_settings_item_restart_app)) },
                        modifier = Modifier.clickable { showRestartConfirm = true },
                    )
                }
            }
        }
    }

    if (showCapabilities && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        MobileDeviceCapabilitiesDialog(onDismiss = { showCapabilities = false })
    }
    if (showLicenses) {
        MobileOssLicensesDialog(onDismiss = { showLicenses = false })
    }
    if (showRestartConfirm) {
        AlertDialog(
            onDismissRequest = { showRestartConfirm = false },
            title = { Text(stringResource(R.string.appstrings_dialog_restart_app_title)) },
            text = { Text(stringResource(R.string.appstrings_dialog_restart_app_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    showRestartConfirm = false
                    AppRestart.restart(context)
                }) { Text(stringResource(R.string.appstrings_button_restart)) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartConfirm = false }) {
                    Text(stringResource(R.string.components_cancel))
                }
            },
        )
    }
}

@Composable
internal fun MobileUpdateHost(
    settings: SettingsViewModel,
    isInOsPip: Boolean,
) {
    if (isInOsPip) return
    val updateState by settings.updateState.collectAsStateWithLifecycle()

    val available = updateState as? UpdateState.UpdateAvailable
    if (available != null) {
        AlertDialog(
            onDismissRequest = settings::dismissUpdate,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.components_update_title),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.components_update_available, available.versionName),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    if (available.releaseNotes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = available.releaseNotes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { settings.startUpdateDownload(available.apkUrl) }) {
                    Text(stringResource(R.string.components_download), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = settings::dismissUpdate) {
                    Text(stringResource(R.string.components_later))
                }
            },
        )
    }

    val honoLinkInstallState by settings.honoLinkInstaller.state.collectAsStateWithLifecycle()
    val showAppUpdateBanner = updateState is UpdateState.Downloading ||
        updateState is UpdateState.ReadyToInstall ||
        updateState is UpdateState.Installing ||
        updateState is UpdateState.AwaitingInstallConfirmation

    if (showAppUpdateBanner) {
        val isDownloading = updateState is UpdateState.Downloading
        val progress = (updateState as? UpdateState.Downloading)?.progressPercentage
        val title = when (updateState) {
            UpdateState.Installing -> stringResource(R.string.components_installing)
            is UpdateState.AwaitingInstallConfirmation -> stringResource(R.string.components_confirming_install)
            UpdateState.ReadyToInstall -> stringResource(R.string.components_opening_installer)
            else -> stringResource(R.string.components_downloading_update)
        }
        MobileUpdateProgressBanner(title = title, progress = progress, isDownloading = isDownloading)
    } else if (honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Resolving ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Preparing ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.AwaitingConfirmation ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Installing
    ) {
        val state = honoLinkInstallState
        val isDownloading = state is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading ||
            state is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Resolving
        val progress = (state as? moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading)?.progress
        val title = when (state) {
            is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading ->
                if (state.version.isNotBlank()) "HonoLink ${state.version}" else "HonoLink"
            moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Resolving ->
                stringResource(R.string.honolink_plugin_resolving)
            moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Preparing ->
                stringResource(R.string.components_opening_installer)
            is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.AwaitingConfirmation ->
                stringResource(R.string.components_confirming_install)
            else -> stringResource(R.string.components_installing)
        }
        MobileUpdateProgressBanner(title = title, progress = progress, isDownloading = isDownloading)
    }
}

@Composable
private fun MobileUpdateProgressBanner(
    title: String,
    progress: Int?,
    isDownloading: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 72.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (isDownloading) Icons.Outlined.Download else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (progress != null) {
                        Text(
                            text = "$progress%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { (progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun MobileDeviceCapabilitiesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = remember(context) { DeviceCapabilityDetector.detect(context) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 600.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Memory, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.mobile_device_capabilities),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${report.deviceName} / ${report.androidVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.components_close))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.setting_text_af6bb6e90099),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    MobileCapabilityVerdict(
                        title = "BS4K (3840×2160 / 59.94p)",
                        supported = report.supportsBs4kDirect,
                        detail = stringResource(
                            if (report.supportsBs4kDirect) R.string.setting_text_09f85ce4fcfc
                            else R.string.setting_text_c036b4fdd664,
                        ),
                    )
                    MobileCapabilityVerdict(
                        title = "BS8K (7680×4320 / 59.94p)",
                        supported = report.supportsBs8kDirect,
                        detail = stringResource(
                            when {
                                report.supportsBs8kDirect -> R.string.setting_text_09f85ce4fcfc
                                report.supports8k30 && !report.supports8k60 -> R.string.setting_text_a861bcae2804
                                else -> R.string.setting_text_c036b4fdd664
                            },
                        ),
                    )
                    Text(
                        stringResource(R.string.setting_text_a14497ab107f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        stringResource(R.string.setting_text_3e503a45a33d),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    MobileCapabilityRow(
                        stringResource(R.string.setting_text_115d79905ba0),
                        report.maxReportedMode ?: stringResource(R.string.setting_text_23bc9a5c29f6),
                    )
                    MobileCapabilityRow("HEVC Main10", mobileYesNo(context, report.supportsHevcMain10))
                    MobileCapabilityRow("4K / 60fps", mobileYesNo(context, report.supports4k60))
                    MobileCapabilityRow("8K / 30fps", mobileYesNo(context, report.supports8k30))
                    MobileCapabilityRow("8K / 60fps", mobileYesNo(context, report.supports8k60))
                    MobileCapabilityRow(
                        stringResource(R.string.setting_text_2beba6c3f55f),
                        report.hdrTypes.ifEmpty { listOf(context.getString(R.string.setting_text_23bc9a5c29f6)) }.joinToString(" / "),
                    )
                    MobileCapabilityRow(
                        stringResource(R.string.setting_text_ed51453a7520),
                        report.maxReportedAudioChannels?.let { context.getString(R.string.setting_text_cd9f971d8e67, it) }
                            ?: context.getString(R.string.setting_text_75e9dd8f7631),
                    )
                    MobileCapabilityRow(
                        stringResource(R.string.setting_text_c05567bbe5a6),
                        stringResource(R.string.setting_text_d4944e984ba3),
                    )
                    MobileCapabilityRow(
                        stringResource(R.string.setting_text_58dacb0c450d),
                        report.hevcDecoders.ifEmpty { listOf(context.getString(R.string.setting_text_23bc9a5c29f6)) }.joinToString("\n"),
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileCapabilityVerdict(title: String, supported: Boolean, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = if (supported) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
            contentDescription = null,
            tint = if (supported) Color(0xFF4CAF50) else Color(0xFFFFB300),
            modifier = Modifier.size(22.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MobileCapabilityRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.55f),
        )
    }
}

private fun mobileYesNo(context: Context, value: Boolean): String =
    context.getString(if (value) R.string.setting_text_ec4a5ff3ec82 else R.string.setting_text_12ea2ab16346)

@Composable
private fun MobileOssLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf<OssLibrary?>(null) }

    Dialog(
        onDismissRequest = { if (selected != null) selected = null else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 600.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected != null) {
                        IconButton(onClick = { selected = null }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        text = selected?.name ?: stringResource(R.string.appstrings_settings_item_oss_licenses),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.components_close))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                val current = selected
                if (current == null) {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(ossLibraries, key = { it.name }) { lib ->
                            ListItem(
                                headlineContent = { Text(lib.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text("${lib.author} · ${lib.licenseName}") },
                                trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                                modifier = Modifier.clickable { selected = lib },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        }
                    }
                } else {
                    val licenseBody = remember(current) {
                        current.licenseResource?.let { resId ->
                            runCatching {
                                context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
                            }.getOrNull()
                        } ?: current.licenseText
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${current.author} · ${current.licenseName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = licenseBody,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
