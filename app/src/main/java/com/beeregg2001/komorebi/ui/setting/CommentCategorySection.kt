@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.player.DanmakuEngineMode
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.CommentCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequesters = controller.focusRequesters

    val openCommentLayerDialog = {
        controller.activeDialog = SettingDialogState.Selection(
            context.getString(R.string.appstrings_dialog_layer_order_title),
            listOf(
                context.getString(R.string.appstrings_dialog_layer_comment_top) to "CommentOnTop",
                context.getString(R.string.appstrings_dialog_layer_subtitle_top) to "SubtitleOnTop",
            ),
            prefs.subtitleCommentLayer,
        ) {
            scope.launch {
                repository.saveString(
                    SettingsRepository.SUBTITLE_COMMENT_LAYER,
                    it,
                )
            }
        }
    }

    val openCommentEngineDialog = {
        controller.activeDialog = SettingDialogState.Selection(
            context.getString(R.string.appstrings_dialog_comment_engine_title),
            listOf(
                context.getString(R.string.appstrings_dialog_comment_engine_dfm_hardware) to "DFM_HARDWARE",
                context.getString(R.string.appstrings_dialog_comment_engine_gles) to "GLES",
                context.getString(R.string.appstrings_dialog_comment_engine_dfm) to "DFM",
            ),
            DanmakuEngineMode.fromId(prefs.commentEngine).id,
        ) {
            scope.launch {
                repository.saveString(
                    SettingsRepository.COMMENT_ENGINE,
                    it,
                )
            }
        }
    }

    CommentSettingsContent(
        prefs.commentDefaultDisplay,
        prefs.commentSpeed,
        prefs.commentFontSize,
        prefs.commentOpacity,
        prefs.commentMaxLines,
        prefs.subtitleCommentLayer,
        prefs.commentEngine,
        openCommentLayerDialog,
        openCommentEngineDialog,
        { t, v ->
            controller.activeDialog = SettingDialogState.Input(t, v) {
                scope.launch {
                    repository.saveString(
                        when (t) {
                            context.getString(R.string.appstrings_settings_input_comment_speed) -> SettingsRepository.COMMENT_SPEED
                            context.getString(R.string.appstrings_settings_input_comment_size) -> SettingsRepository.COMMENT_FONT_SIZE
                            context.getString(R.string.appstrings_settings_input_comment_opacity) -> SettingsRepository.COMMENT_OPACITY
                            else -> SettingsRepository.COMMENT_MAX_LINES
                        },
                        it,
                    )
                }
            }
        },
        {
            scope.launch {
                repository.saveString(
                    SettingsRepository.COMMENT_DEFAULT_DISPLAY,
                    if (prefs.commentDefaultDisplay == "ON") "OFF" else "ON",
                )
            }
        },
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.DEFAULT_DISPLAY],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.SPEED],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.FONT_SIZE],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.OPACITY],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.MAX_LINES],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.LAYER_ORDER],
        focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.COMMENT_ENGINE],
        focusRequesters.categoryRequester(SettingsCategory.COMMENT),
    ) { controller.recordRestoreTarget(it, SettingsCategory.COMMENT) }
}
