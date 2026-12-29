package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel

internal val LocalSwitchProfile = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun MobileProfileGate(profiles: ProfileViewModel, content: @Composable (UserProfile) -> Unit) {
    val state by profiles.uiState.collectAsStateWithLifecycle()
    var evaluated by remember { mutableStateOf(false) }
    var needsSelection by remember { mutableStateOf(false) }
    var switcher by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(switcher && !state.isGateLocked) {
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
        LazyColumn(Modifier.widthIn(max = 480.dp).fillMaxWidth(), contentPadding = PaddingValues(24.dp)) {
            item { Text(stringResource(R.string.profile_picker_title), style = MaterialTheme.typography.headlineSmall) }
            items(state.profiles, key = { it.id }) { profile ->
                ListItem(
                    headlineContent = { Text(profile.name) },
                    leadingContent = { Icon(Icons.Outlined.AccountCircle, null) },
                    trailingContent = { if (profile.hasPin) Icon(Icons.Outlined.Lock, stringResource(R.string.profile_pin_locked_badge)) },
                    modifier = Modifier.clickable {
                        if (switcher && !state.isGateLocked && profile.id == state.activeProfile.id) switcher = false
                        else if (profile.hasPin) pinTarget = profile else unlock(profile)
                    },
                )
            }
            if (state.registry.isGuestModeEnabled) item {
                TextButton(onClick = { profiles.enterGuestMode { needsSelection = false; switcher = false } }) {
                    Text(stringResource(R.string.profile_guest_name))
                }
            }
            state.errorMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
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
                TextButton(enabled = cooldown == 0 && pin.length == 4, onClick = {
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
