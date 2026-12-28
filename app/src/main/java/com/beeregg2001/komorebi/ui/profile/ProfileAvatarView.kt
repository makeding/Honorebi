@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.profile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.ProfileAvatarManager
import com.beeregg2001.komorebi.data.profile.ProfileAvatarSource
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import java.io.File
import java.text.BreakIterator

internal fun resolveDefaultProfileAvatarFile(context: Context, profileId: String): File {
    val safeId = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { DEFAULT_OWNER_PROFILE_ID }
    return File(File(context.filesDir, "profile_avatars"), "$safeId.png")
}

internal fun resolvePresetIconVector(presetIconId: String): ImageVector? = when (presetIconId) {
    "tv" -> Icons.Default.Tv
    "film" -> Icons.Default.Movie
    "music" -> Icons.Default.MusicNote
    "star" -> Icons.Default.Star
    "cat" -> Icons.Default.Pets
    "leaf" -> Icons.Default.Eco
    "coffee" -> Icons.Default.LocalCafe
    "guest" -> Icons.Default.PersonOutline
    else -> null
}

private fun firstGraphemeOrEmpty(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(trimmed)
    val start = iterator.first()
    val end = iterator.next()
    if (start == BreakIterator.DONE || end == BreakIterator.DONE) {
        return trimmed.take(1).uppercase()
    }
    return trimmed.substring(start, end).uppercase()
}

private fun avatarContentColor(background: Color): Color =
    if (background.luminance() > 0.45f) Color(0xFF101318) else Color.White

/**
 * Renders a profile avatar from a cached local remote image when available and permitted by
 * [ProfileAvatarConfig.source], falling back cleanly to the preset solid color + icon or initial.
 */
@Composable
fun ProfileAvatarView(
    profile: UserProfile,
    size: Dp,
    modifier: Modifier = Modifier,
    avatarFile: File? = null,
    shape: Shape = CircleShape,
    showPinBadge: Boolean = false,
    showEditOverlay: Boolean = false,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val resolvedFile = avatarFile ?: remember(context, profile.id) {
        resolveDefaultProfileAvatarFile(context, profile.id)
    }

    val cacheKey = "${profile.id}_${profile.avatar.cachedUpdatedAtMs}"
    var imageLoadFailed by remember(resolvedFile.absolutePath, cacheKey, profile.avatar.source) {
        mutableStateOf(false)
    }

    val isDefaultPlaceholderFile = remember(resolvedFile.absolutePath, cacheKey, profile.avatar.source) {
        if (profile.avatar.source != ProfileAvatarSource.PRESET &&
            ProfileAvatarManager.isKonomiDefaultAvatarFile(resolvedFile)
        ) {
            runCatching { resolvedFile.delete() }
            true
        } else {
            false
        }
    }

    val shouldShowLocalFile = profile.avatar.source != ProfileAvatarSource.PRESET &&
        !imageLoadFailed &&
        !isDefaultPlaceholderFile &&
        resolvedFile.exists() &&
        resolvedFile.length() > 0L

    val presetColor = remember(profile.avatar.presetColorId) {
        Color(ProfileAvatarManager.resolvePresetColor(profile.avatar.presetColorId).colorHex)
    }
    val foregroundColor = remember(presetColor) { avatarContentColor(presetColor) }
    val presetIcon = remember(profile.avatar.presetIconId) {
        resolvePresetIconVector(profile.avatar.presetIconId)
    }
    val initialText = remember(profile.name) { firstGraphemeOrEmpty(profile.name) }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(presetColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (presetIcon != null) {
                Icon(
                    imageVector = presetIcon,
                    contentDescription = profile.name,
                    tint = foregroundColor,
                    modifier = Modifier.size(size * 0.46f),
                )
            } else if (initialText.isNotEmpty()) {
                Text(
                    text = initialText,
                    color = foregroundColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp,
                    maxLines = 1,
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = profile.name,
                    tint = foregroundColor,
                    modifier = Modifier.size(size * 0.48f),
                )
            }

            if (shouldShowLocalFile) {
                val request = remember(context, resolvedFile.absolutePath, cacheKey) {
                    ImageRequest.Builder(context)
                        .data(resolvedFile)
                        .memoryCacheKey(cacheKey)
                        .diskCacheKey(cacheKey)
                        .crossfade(120)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = profile.name,
                    contentScale = ContentScale.Crop,
                    onError = { imageLoadFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (showEditOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.54f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size((size * 0.30f).coerceAtLeast(14.dp)),
                    )
                }
            }
        }

        if (showPinBadge) {
            val badgeSize = (size * 0.28f).coerceIn(14.dp, 30.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(colors.overlay, CircleShape)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .padding((badgeSize * 0.18f).coerceAtLeast(2.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
