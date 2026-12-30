package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import kotlin.math.abs

internal val LocalSwitchProfile = staticCompositionLocalOf<(() -> Unit)?> { null }

private val PROFILE_AVATAR_COLORS = listOf(
    Color(0xFF5C6BC0),
    Color(0xFFEC407A),
    Color(0xFF26A69A),
    Color(0xFFFF7043),
    Color(0xFF7E57C2),
    Color(0xFF42A5F5),
    Color(0xFF66BB6A),
)

internal fun avatarColorFor(profile: UserProfile): Color =
    PROFILE_AVATAR_COLORS[abs(profile.id.hashCode()) % PROFILE_AVATAR_COLORS.size]

@Composable
internal fun MobileProfileGate(profiles: ProfileViewModel, content: @Composable (UserProfile) -> Unit) {
    val state by profiles.uiState.collectAsStateWithLifecycle()
    var evaluated by remember { mutableStateOf(false) }
    var needsSelection by remember { mutableStateOf(false) }
    var switcher by remember { mutableStateOf(false) }
    BackHandler(switcher && !state.isGateLocked) {
        profiles.clearError()
        switcher = false
    }
    LaunchedEffect(profiles) {
        profiles.initializeStartupGate { locked ->
            needsSelection = locked
            evaluated = true
        }
    }
    if (!evaluated || state.isSwitching) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (!switcher && !needsSelection && !state.isGateLocked && state.errorMessage == null) {
        val open: (() -> Unit)? = if (state.profiles.size > 1 || state.registry.isGuestModeEnabled || state.activeProfile.isGuest) {
            { switcher = true }
        } else null
        CompositionLocalProvider(LocalSwitchProfile provides open) {
            key(state.activeProfile.id) { content(state.activeProfile) }
        }
        return
    }
    var pinTarget by remember { mutableStateOf<UserProfile?>(null) }
    fun unlock(profile: UserProfile) {
        profiles.unlockProfile(profile.id) { needsSelection = false; switcher = false }
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(148.dp),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HonorebiMark(Modifier.size(64.dp))
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.profile_picker_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            items(state.profiles, key = { it.id }) { profile ->
                val isActive = switcher && !state.isGateLocked && profile.id == state.activeProfile.id
                val avatarColor = avatarColorFor(profile)
                val initial = profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                Surface(
                    onClick = {
                        if (isActive) switcher = false
                        else if (profile.hasPin) pinTarget = profile else unlock(profile)
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (isActive) 2.dp else 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Box(Modifier.fillMaxWidth().padding(16.dp)) {
                        if (profile.hasPin) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.profile_pin_locked_badge),
                                modifier = Modifier.align(Alignment.TopEnd).size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (isActive) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(56.dp).clip(CircleShape).background(avatarColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    initial,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                            Text(
                                profile.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (state.registry.isGuestModeEnabled) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        OutlinedButton(
                            onClick = { profiles.enterGuestMode { needsSelection = false; switcher = false } },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.profile_guest_name))
                        }
                    }
                }
            }
            state.errorMessage?.let { message ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        }
    }
    pinTarget?.let { profile ->
        var pin by remember(profile.id) { mutableStateOf("") }
        var incorrect by remember(profile.id) { mutableStateOf(false) }
        val cooldown = state.pinCooldownRemainingSec
        AlertDialog(
            onDismissRequest = { pinTarget = null },
            title = { Text(profile.name) },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        pin = value.filter { it in '0'..'9' }.take(4)
                        incorrect = false
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    label = { Text(stringResource(R.string.profile_pin_enter_title)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = incorrect || cooldown > 0,
                    supportingText = {
                        if (cooldown > 0) Text(stringResource(R.string.profile_pin_error_cooldown, cooldown))
                        else if (incorrect) Text(stringResource(R.string.profile_pin_error_incorrect))
                    },
                )
            },
            confirmButton = {
                Button(enabled = cooldown == 0 && pin.length == 4, onClick = {
                    if (profiles.verifyPin(profile.id, pin)) {
                        pinTarget = null
                        unlock(profile)
                    } else {
                        incorrect = true
                        pin = ""
                    }
                }) { Text(stringResource(R.string.appstrings_button_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pinTarget = null }) { Text(stringResource(R.string.components_cancel)) }
            },
        )
    }
}
