package com.beeregg2001.komorebi.ui.home

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import com.beeregg2001.komorebi.viewmodel.HomeViewModel

/**
 * ランチャー左ナビゲーションレールのタブ定義。タブ数とフォーカス要求リストのサイズを
 * 一致させるため、[LauncherTab] から導出する単一ソースを共有する。
 */
internal val HOME_TAB_TITLES = LauncherTab.entries.map { it.title }

/**
 * 設定でアプリタブを無効化したときに、ランチャーとルート画面で同じタブ構成を
 * 使うためのフィルタ。索引のズレを防ぐため必ずこの関数を経由する。
 */
internal fun visibleHomeTabs(hideAppsTab: Boolean, jellyfin: Boolean = false): List<String> =
    LauncherTab.visibleTabs(hideAppsTab, jellyfin = jellyfin).map { it.title }

/** Rapid D-pad tab changes share one render; only the latest quiet target is committed. */
internal const val TAB_RENDER_COALESCE_MS = 400L

@Stable
internal class HomeTabRenderState(initialIndex: Int, initialContentKey: String) {
    var activeIndex by mutableIntStateOf(initialIndex)
        private set

    var activeContentKey by mutableStateOf(initialContentKey)
        private set

    var generation by mutableLongStateOf(0L)
        private set

    var readyGeneration by mutableLongStateOf(-1L)
        private set

    fun commit(index: Int, contentKey: String) {
        if (activeIndex == index && activeContentKey == contentKey) return
        activeIndex = index
        activeContentKey = contentKey
        generation += 1L
        readyGeneration = -1L
    }

    fun markContentReady(generation: Long): Boolean {
        if (generation != this.generation) return false
        if (readyGeneration == generation) return false
        readyGeneration = generation
        return true
    }

    fun isContentReadyFor(index: Int, contentKey: String = activeContentKey): Boolean =
        activeIndex == index && activeContentKey == contentKey && readyGeneration == generation
}

/**
 * HomeLauncherScreen の UI状態とビジネスロジックを管理する State Holder
 */
@Stable
class HomeLauncherState(
    initialTabIndex: Int,
) {
    // --- 内部UI状態 ---
    var selectedTabIndex by mutableIntStateOf(initialTabIndex)
    var internalLastPlayerChannelId by mutableStateOf<String?>(null)
    var isEpgJumping by mutableStateOf(false)
    var topNavHasFocus by mutableStateOf(false)

    var openedSeriesTitle by mutableStateOf<String?>(null)

    // タブ定義とサイズを一致させ、魔法の数字(10)による索引ズレを防ぐ。
    val tabFocusRequesters = List(HOME_TAB_TITLES.size) { FocusRequester() }
    val contentFirstItemRequesters = List(HOME_TAB_TITLES.size) { FocusRequester() }
    val settingsFocusRequester = FocusRequester()

    val safeHouseRequester = FocusRequester()

    @RequiresApi(Build.VERSION_CODES.O)
    fun onTabSelected(
        index: Int,
        onTabChange: (Int) -> Unit,
        homeViewModel: HomeViewModel,
    ) {
        onTabChange(index)
        homeViewModel.clearFocusMemory()
    }

    fun handleBackNavigation(
        defaultTabIndex: Int,
        onTabChange: (Int) -> Unit,
        onBackTriggered: () -> Unit,
        requestTopNavFocus: (Int) -> Unit,
        escapeToSafeHouse: () -> Unit
    ) {
        val target = if (topNavHasFocus) defaultTabIndex else selectedTabIndex
        if (!topNavHasFocus || target != selectedTabIndex) {
            escapeToSafeHouse()
            if (target != selectedTabIndex) {
                selectedTabIndex = target
                onTabChange(target)
            }
            requestTopNavFocus(target)
        }
        onBackTriggered()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun rememberHomeLauncherState(initialTabIndex: Int): HomeLauncherState {

    val state = rememberSaveable(
        saver = Saver(
            save = {
                listOf(
                    it.selectedTabIndex,
                    it.internalLastPlayerChannelId,
                    it.openedSeriesTitle,
                )
            },
            restore = {
                @Suppress("UNCHECKED_CAST")
                val list = it as List<Any?>
                HomeLauncherState(list[0] as Int).apply {
                    internalLastPlayerChannelId = list[1] as String?
                    openedSeriesTitle = list[2] as String?
                }
            }
        )
    ) {
        HomeLauncherState(initialTabIndex)
    }

    LaunchedEffect(initialTabIndex) {
        state.selectedTabIndex = initialTabIndex
    }

    return state
}
