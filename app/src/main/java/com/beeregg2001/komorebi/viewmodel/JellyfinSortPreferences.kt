package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JellyfinSortPreferences @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("jellyfin_library_sort", Context.MODE_PRIVATE)

    private fun key(config: JellyfinServerConfig, mode: JellyfinLibraryMode, filterId: String, category: JellyfinMusicCategory?): String =
        "${config.normalizedUrl}|${config.userId}|${mode.name}|$filterId|${category?.name.orEmpty()}"

    fun read(config: JellyfinServerConfig, mode: JellyfinLibraryMode, filterId: String, category: JellyfinMusicCategory?): Pair<JellyfinVodSortBy, JellyfinVodSortOrder> {
        val key = key(config, mode, filterId, category)
        val sort = JellyfinVodSortBy.entries.firstOrNull { it.name == preferences.getString("$key.sort", null) } ?: JellyfinVodSortBy.NAME
        val order = JellyfinVodSortOrder.entries.firstOrNull { it.name == preferences.getString("$key.order", null) } ?: JellyfinVodSortOrder.ASC
        return sort to order
    }

    fun write(config: JellyfinServerConfig, mode: JellyfinLibraryMode, filterId: String, category: JellyfinMusicCategory?, sort: JellyfinVodSortBy, order: JellyfinVodSortOrder) {
        val key = key(config, mode, filterId, category)
        preferences.edit().putString("$key.sort", sort.name).putString("$key.order", order.name).apply()
    }
}
