package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.text.contextmenu.data.TextContextMenuData
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

internal data class MobileQuickSearchActions(
    val searchRecordings: ((String) -> Unit)? = null,
    val searchGuide: ((String) -> Unit)? = null,
)

internal val LocalMobileQuickSearch = staticCompositionLocalOf { MobileQuickSearchActions() }

private object QuickSearchRecordingsKey
private object QuickSearchGuideKey

@Composable
internal fun QuickSearchSelectionContainer(
    onBeforeAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val actions = LocalMobileQuickSearch.current
    val baseProvider = LocalTextContextMenuToolbarProvider.current
    val hasActions = actions.searchRecordings != null || actions.searchGuide != null
    if (!hasActions || baseProvider == null) {
        SelectionContainer(content = content)
        return
    }
    val baseClipboard = LocalClipboard.current
    val recordingsLabel = stringResource(R.string.mobile_quick_search_recordings)
    val guideLabel = stringResource(R.string.mobile_quick_search_epg)
    val currentActions by rememberUpdatedState(actions)
    val currentBeforeAction by rememberUpdatedState(onBeforeAction)
    var pendingHandler by remember { mutableStateOf<((String) -> Unit)?>(null) }

    val clipboard = remember(baseClipboard) {
        object : Clipboard {
            override val nativeClipboard get() = baseClipboard.nativeClipboard
            override suspend fun getClipEntry(): ClipEntry? = baseClipboard.getClipEntry()
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val handler = pendingHandler
                if (handler != null) {
                    pendingHandler = null
                    val text = clipEntry?.clipData?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        currentBeforeAction?.invoke()
                        handler(text)
                    }
                } else {
                    baseClipboard.setClipEntry(clipEntry)
                }
            }
        }
    }

    val provider = remember(baseProvider, recordingsLabel, guideLabel) {
        object : TextContextMenuProvider {
            override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
                baseProvider.showTextContextMenu(object : TextContextMenuDataProvider {
                    override fun position(destinationCoordinates: LayoutCoordinates): Offset =
                        dataProvider.position(destinationCoordinates)

                    override fun contentBounds(destinationCoordinates: LayoutCoordinates): Rect =
                        dataProvider.contentBounds(destinationCoordinates)

                    override fun data(): TextContextMenuData {
                        val original = dataProvider.data()
                        val copyItem = original.components
                            .filterIsInstance<TextContextMenuItem>()
                            .firstOrNull { it.key == TextContextMenuKeys.CopyKey }
                            ?: return original
                        val extras = buildList {
                            currentActions.searchRecordings?.let { search ->
                                add(
                                    TextContextMenuItem(
                                        key = QuickSearchRecordingsKey,
                                        label = recordingsLabel,
                                    ) {
                                        pendingHandler = search
                                        copyItem.onClick(this)
                                    },
                                )
                            }
                            currentActions.searchGuide?.let { search ->
                                add(
                                    TextContextMenuItem(
                                        key = QuickSearchGuideKey,
                                        label = guideLabel,
                                    ) {
                                        pendingHandler = search
                                        copyItem.onClick(this)
                                    },
                                )
                            }
                        }
                        return if (extras.isEmpty()) original
                        else TextContextMenuData(original.components + extras)
                    }
                })
            }
        }
    }

    CompositionLocalProvider(
        LocalClipboard provides clipboard,
        LocalTextContextMenuToolbarProvider provides provider,
    ) {
        SelectionContainer(content = content)
    }
}
