package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.viewmodel.JellyfinMusicCategory

@Composable
internal fun JellyfinMusicHome(
    recent: List<JellyfinVodItem>, albums: List<JellyfinVodItem>,
    artists: List<JellyfinVodItem>, playlists: List<JellyfinVodItem>,
    browse: (JellyfinMusicCategory) -> Unit,
    open: (JellyfinVodItem, Int) -> Unit,
    artwork: @Composable (JellyfinVodItem, Modifier) -> Unit,
    actions: @Composable (JellyfinVodItem) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val categories = listOf(
                    JellyfinMusicCategory.TRACKS to Icons.Outlined.MusicNote,
                    JellyfinMusicCategory.FAVORITES to Icons.Outlined.FavoriteBorder,
                    JellyfinMusicCategory.FAVORITES_WITH_LYRICS to Icons.Outlined.Lyrics,
                )
                items(categories.size) { i ->
                    val (category, icon) = categories[i]
                    Surface(onClick = { browse(category) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(icon, null, Modifier.size(20.dp))
                            Text(stringResource(category.label), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (recent.isNotEmpty()) item {
            MusicShelf(stringResource(R.string.mobile_recent_music), recent, null, open, artwork, actions)
        }
        listOf(
            JellyfinMusicCategory.ALBUMS to albums,
            JellyfinMusicCategory.ARTISTS to artists,
            JellyfinMusicCategory.PLAYLISTS to playlists,
        ).forEach { (category, items) ->
            item {
                MusicShelf(stringResource(category.label), items, { browse(category) }, open, artwork, actions)
            }
        }
    }
}

@Composable
private fun MusicShelf(
    title: String, entries: List<JellyfinVodItem>, browse: (() -> Unit)?,
    open: (JellyfinVodItem, Int) -> Unit,
    artwork: @Composable (JellyfinVodItem, Modifier) -> Unit,
    actions: @Composable (JellyfinVodItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().then(if (browse != null) Modifier.clickable(onClick = browse) else Modifier)
                .padding(horizontal = 16.dp).heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (browse != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.mobile_more))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(entries.size) { index ->
                val item = entries[index]
                Box(Modifier.width(if (browse == null) 168.dp else 136.dp)) {
                    JellyfinTile(item, false, { open(item, index) }, artwork, actions)
                }
            }
        }
    }
}

@Composable
internal fun JellyfinTile(
    item: JellyfinVodItem, poster: Boolean, open: () -> Unit,
    artwork: @Composable (JellyfinVodItem, Modifier) -> Unit,
    actions: @Composable (JellyfinVodItem) -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
        artwork(item, Modifier.fillMaxWidth().aspectRatio(if (poster) 2f / 3f else 1f)
            .clip(if (item.isMusicArtist) CircleShape else RoundedCornerShape(12.dp)))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = if (poster) 2 else 1, overflow = TextOverflow.Ellipsis)
                val detail = if (poster) item.productionYear?.toString().orEmpty() else item.displayArtist
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions(item)
        }
    }
}
