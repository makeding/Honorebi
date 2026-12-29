package com.beeregg2001.komorebi.ui.setting

import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.common.safeRequestFocus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ScreensaverImageGallery(
    imageUris: List<String>,
    onDelete: suspend (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var selectedUri by remember { mutableStateOf<String?>(null) }
    var lastSelected by remember { mutableIntStateOf(0) }
    val previewIndex = imageUris.indexOf(selectedUri).takeIf { it >= 0 }
    val tileFocus = remember(imageUris) { imageUris.map { FocusRequester() } }
    val deleteFocus = remember(imageUris) { imageUris.map { FocusRequester() } }
    val backFocus = remember { FocusRequester() }
    val clearFocus = remember { FocusRequester() }
    val previewDeleteFocus = remember { FocusRequester() }
    var returnFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var deletion by remember { mutableStateOf<List<String>?>(null) }
    var deletionLabel by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var deleteFailure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val configuration = LocalConfiguration.current
    val width = minOf(960, configuration.screenWidthDp - 64).coerceAtLeast(280).dp
    val height = minOf(560, configuration.screenHeightDp - 64).coerceAtLeast(280).dp
    val scale = ButtonDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    val goBack = { if (previewIndex != null) selectedUri = null else onDismiss() }
    fun askDelete(uris: List<String>, label: String, focus: FocusRequester) {
        returnFocus = focus
        deletionLabel = label
        deleteFailure = null
        deletion = uris
    }
    BackHandler(enabled = deletion == null) { goBack() }

    RemoteDialog(onDismissRequest = { if (deletion == null) goBack() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(previewIndex != null, imageUris, deletion == null) {
            if (deletion != null) return@LaunchedEffect
            withFrameNanos { }
            val target = returnFocus
            returnFocus = null
            if (target != null) {
                target.safeRequestFocus("ScreensaverGallery_DeleteReturn")
            } else if (previewIndex == null && imageUris.isNotEmpty()) {
                val index = lastSelected.coerceIn(imageUris.indices)
                gridState.scrollToItem(index)
                withFrameNanos { }
                tileFocus[index].safeRequestFocus("ScreensaverGallery_Thumbnail")
            } else {
                backFocus.safeRequestFocus("ScreensaverGallery_Back")
            }
        }
        Surface(Modifier.width(width).height(height).testTag("screensaver-gallery"), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (previewIndex == null) context.getString(R.string.setting_text_0322a74e688a , imageUris.size) else context.getString(R.string.setting_text_eb39a66c82f2 , previewIndex + 1, imageUris.size),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    if (previewIndex != null) {
                        Button({ selectedUri = imageUris[previewIndex - 1]; lastSelected = previewIndex - 1 }, enabled = previewIndex > 0, scale = scale) { Text(stringResource(R.string.setting_text_09eab5614e07)) }
                        Button({ selectedUri = imageUris[previewIndex + 1]; lastSelected = previewIndex + 1 }, enabled = previewIndex < imageUris.lastIndex, scale = scale) { Text(stringResource(R.string.setting_text_e572295bb224)) }
                        Button({ askDelete(listOf(imageUris[previewIndex]), context.getString(R.string.setting_text_28c28633da54 , previewIndex + 1), previewDeleteFocus) }, Modifier.focusRequester(previewDeleteFocus), scale = scale) { Text(stringResource(R.string.setting_text_5cbdf1fd7082)) }
                    } else {
                        Button({ askDelete(imageUris.toList(), context.getString(R.string.setting_text_5a0f79cd0d1d , imageUris.size), clearFocus) }, Modifier.focusRequester(clearFocus), enabled = imageUris.isNotEmpty(), scale = scale) { Text(stringResource(R.string.setting_text_27ecc67be15c)) }
                    }
                    Button(goBack, Modifier.focusRequester(backFocus), scale = scale) { Text(if (previewIndex == null) context.getString(R.string.setting_text_3da5c1855151) else context.getString(R.string.setting_text_a9b7fced1415)) }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (previewIndex != null) {
                        key(imageUris[previewIndex]) {
                            SavedScreensaverImage(imageUris[previewIndex], Modifier.fillMaxSize().testTag("saved-image-preview"), preview = true)
                        }
                    } else if (imageUris.isEmpty()) {
                        Text(stringResource(R.string.setting_text_751e9acfb503), Modifier.align(Alignment.Center))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(180.dp),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            itemsIndexed(imageUris, key = { _, uri -> uri }) { index, uri ->
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { lastSelected = index; selectedUri = uri },
                                        modifier = Modifier.fillMaxWidth().height(152.dp).focusRequester(tileFocus[index]).testTag("saved-image-$index"),
                                        scale = scale,
                                        contentPadding = PaddingValues(8.dp),
                                        shape = ButtonDefaults.shape(shape = RoundedCornerShape(12.dp)),
                                    ) {
                                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SavedScreensaverImage(uri, Modifier.weight(1f).fillMaxWidth(), preview = false)
                                            Text(context.getString(R.string.setting_text_a806cdbf39fa , index + 1), maxLines = 1)
                                        }
                                    }
                                    Button(
                                        { lastSelected = index; askDelete(listOf(uri), context.getString(R.string.setting_text_a806cdbf39fa , index + 1), deleteFocus[index]) },
                                        Modifier.fillMaxWidth().focusRequester(deleteFocus[index]).testTag("delete-image-$index"),
                                        scale = scale,
                                    ) { Text(stringResource(R.string.setting_text_5cbdf1fd7082)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deletion?.let { targets ->
        val cancelFocus = remember { FocusRequester() }
        val confirmFocus = remember { FocusRequester() }
        val cancel = { if (!deleting) deletion = null }
        RemoteDialog(onDismissRequest = cancel, properties = DialogProperties(dismissOnBackPress = !deleting, dismissOnClickOutside = !deleting)) {
            LaunchedEffect(Unit) { withFrameNanos { }; cancelFocus.safeRequestFocus("ScreensaverGallery_DeleteCancel") }
            Surface(Modifier.widthIn(max = 480.dp).testTag("delete-image-confirmation"), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(context.getString(R.string.setting_text_b450a9c4b3cb , deletionLabel), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.setting_text_e6be3a824937), style = MaterialTheme.typography.bodyMedium)
                    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.CenterStart) {
                        if (deleting) Text(stringResource(R.string.setting_text_8d2e5bd8540a))
                        else if (deleteFailure != null) Text(context.getString(R.string.setting_text_d06bd36b0e77 , deleteFailure), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End)) {
                        Button(cancel, Modifier.focusRequester(cancelFocus), enabled = !deleting, scale = scale) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                        Button(
                            onClick = {
                                if (!deleting) {
                                    deleting = true
                                    deleteFailure = null
                                    scope.launch {
                                        try {
                                            onDelete(targets)
                                            selectedUri = null
                                            returnFocus = null
                                            deletion = null
                                        } catch (failure: CancellationException) { throw failure }
                                        catch (failure: Exception) {
                                            deleteFailure = failure.localizedMessage ?: context.getString(R.string.setting_text_c5e38b92d27b)
                                        }
                                        finally { deleting = false }
                                        if (deleteFailure != null) {
                                            withFrameNanos { }
                                            confirmFocus.safeRequestFocus("ScreensaverGallery_DeleteRetry")
                                        }
                                    }
                                }
                            },
                            enabled = !deleting,
                            modifier = Modifier.focusRequester(confirmFocus).testTag("confirm-image-delete"),
                            scale = scale,
                        ) { Text(if (deleteFailure == null) context.getString(R.string.setting_text_5cbdf1fd7082) else context.getString(R.string.setting_text_5213848aa02c)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedScreensaverImage(uri: String, modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    var failure by remember(uri) { mutableStateOf<String?>(null) }
    var loading by remember(uri) { mutableStateOf(true) }
    var attempt by remember(uri) { mutableIntStateOf(0) }
    Box(modifier.background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        key(attempt) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onLoading = { loading = true; failure = null },
                onSuccess = { loading = false; failure = null },
                onError = { loading = false; failure = it.result.throwable.localizedMessage ?: context.getString(R.string.setting_text_60f053627d98) },
            )
        }
        if (loading) Text(stringResource(R.string.setting_text_7267ab51196c), style = MaterialTheme.typography.bodySmall)
        if (failure != null) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.setting_text_b8f8c175a765), style = MaterialTheme.typography.bodyMedium)
                if (preview) {
                    Text(failure.orEmpty(), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    Button({ loading = true; failure = null; attempt++ }, scale = ButtonDefaults.scale(focusedScale = 1f)) { Text(stringResource(R.string.setting_text_60c8aac01086)) }
                }
            }
        }
    }
}
