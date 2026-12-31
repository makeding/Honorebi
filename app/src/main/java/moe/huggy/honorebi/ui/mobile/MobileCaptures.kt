package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import com.beeregg2001.komorebi.common.userFacingFailure

@Composable
internal fun MobileCaptures(vm: RecordViewModel) {
    val images by vm.captures.collectAsStateWithLifecycle()
    val albums by vm.captureAlbums.collectAsStateWithLifecycle()
    val tags by vm.captureTags.collectAsStateWithLifecycle()
    val tag by vm.selectedCaptureTagId.collectAsStateWithLifecycle()
    val album by vm.selectedCaptureProgramId.collectAsStateWithLifecycle()
    val favorite by vm.captureFavoriteOnly.collectAsStateWithLifecycle()
    val busy by vm.isCapturesLoading.collectAsStateWithLifecycle()
    val more by vm.isLoadingMoreCaptures.collectAsStateWithLifecycle()
    val cursor by vm.capturesNextCursor.collectAsStateWithLifecycle()
    val failure by vm.capturesError.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Int?>(null) }
    val searchInput = rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(vm.captureSearchQuery.value))
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun report(t: Throwable?) { error = t?.let { userFacingFailure(it, "CAPTURES").message } }
    RegisterMobileRefresh(enabled = !busy) { vm.loadCaptures() }
    RegisterMobileSearch(
        active = searchOpen || searchInput.value.text.isNotEmpty(),
        field = searchInput,
        onSubmit = vm::setCaptureSearchQuery,
        onOpen = { searchOpen = true },
        onClose = {
            searchOpen = false
            searchInput.value = TextFieldValue()
            vm.resetCaptureFilters()
        },
    )
    ChoiceStrip(listOf(stringResource(R.string.mobile_all)) + albums.map { it.title }, albums.indexOfFirst { it.id == album } + 1) {
        vm.selectCaptureProgram(albums.getOrNull(it - 1)?.id)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconToggleButton(checked = favorite, onCheckedChange = { vm.toggleCaptureFavoriteFilter() }) {
            Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, stringResource(R.string.video_category_favorites))
        }
        Box(Modifier.weight(1f)) { ChoiceStrip(tags.map { it.name }, tags.indexOfFirst { it.id == tag }) { vm.selectCaptureTag(tags[it].id) } }
    }
    failure?.let { MobileError(it.message) { vm.loadCaptures() } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(images, key = { it.id }) { image ->
            Surface(
                onClick = { selected = image.id },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    CaptureImage(image, vm, Modifier.fillMaxSize())
                    if (image.isFavorite == true) {
                        Icon(
                            Icons.Outlined.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp),
                        )
                    }
                }
            }
        }
        if (cursor != null) item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = vm::loadMoreCaptures, enabled = !more) { Text(stringResource(R.string.mobile_more)) }
        }
    }
    images.find { it.id == selected }?.let { image ->
        var name by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf(false) }
        MobileDialog(image.capturedAt, { selected = null; error = null }) {
            CaptureImage(image, vm, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            image.captionText?.let { Text(it) }
            ToggleRow(stringResource(R.string.video_category_favorites), image.isFavorite == true) {
                vm.toggleCaptureFavorite(image) { report(it.exceptionOrNull()) }
            }
            tags.forEach { entry ->
                ToggleRow(entry.name, entry.id in image.tagIds.orEmpty()) {
                    vm.toggleCaptureTag(image, entry.id) { report(it.exceptionOrNull()) }
                }
            }
            MobileField(name, stringResource(R.string.mobile_tag)) { name = it }
            TextButton(enabled = name.isNotBlank(), onClick = {
                vm.createCaptureTag(name, image.id) { report(it.exceptionOrNull()); if (it.isSuccess) name = "" }
            }) { Text(stringResource(R.string.components_save)) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = {
                if (!confirm) confirm = true else vm.deleteCapture(image.id) {
                    report(it.exceptionOrNull())
                    if (it.isSuccess) selected = null
                }
            }) { Text(stringResource(if (confirm) R.string.appstrings_button_confirm else R.string.appstrings_button_delete)) }
        }
    }
}

@Composable
private fun CaptureImage(item: CaptureItem, vm: RecordViewModel, modifier: Modifier) {
    val url by produceState<String?>(null, item.id, item.fileHash) { value = vm.getCaptureImageUrl(item.id, item.fileHash) }
    AsyncImage(url, item.captionText, modifier.clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
}
