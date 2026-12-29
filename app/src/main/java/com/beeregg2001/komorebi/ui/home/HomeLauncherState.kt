package com.beeregg2001.komorebi.ui.home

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
