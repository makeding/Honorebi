package moe.huggy.honorebi.data.smb

import android.content.Context
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import org.json.JSONArray

internal class SmbProfilePreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences(SMB_PREF_NAME, Context.MODE_PRIVATE)

    init {
        if (prefs.contains(SMB_KEY_PINNED_LEGACY)) {
            val defaultKey = pinnedKey(DEFAULT_OWNER_PROFILE_ID)
            val editor = prefs.edit().remove(SMB_KEY_PINNED_LEGACY)
            if (!prefs.contains(defaultKey)) {
                prefs.getStringSet(SMB_KEY_PINNED_LEGACY, null)?.let {
                    editor.putStringSet(defaultKey, it.toSet())
                }
            }
            editor.apply()
        }
        val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
        if (historyPrefs.contains(SMB_KEY_HISTORY_LEGACY)) {
            val defaultKey = searchHistoryKey(DEFAULT_OWNER_PROFILE_ID)
            val editor = historyPrefs.edit().remove(SMB_KEY_HISTORY_LEGACY)
            if (!historyPrefs.contains(defaultKey)) {
                historyPrefs.getString(SMB_KEY_HISTORY_LEGACY, null)?.let {
                    editor.putString(defaultKey, it)
                }
            }
            editor.apply()
        }
    }

    fun pinnedPaths(profileId: String): Set<String> =
        prefs.getStringSet(pinnedKey(profileId), emptySet()) ?: emptySet()

    fun savePinnedPaths(profileId: String, paths: Set<String>) {
        prefs.edit().putStringSet(pinnedKey(profileId), paths).apply()
    }

    fun searchHistory(profileId: String): List<String> {
        return try {
            val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
            val jsonString = historyPrefs.getString(searchHistoryKey(profileId), "[]")
            val jsonArray = JSONArray(jsonString)
            val list = ArrayList<String>()
            for (i in 0 until jsonArray.length()) list.add(jsonArray.getString(i))
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveSearchHistory(profileId: String, currentList: List<String>) {
        try {
            val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
            val jsonArray = JSONArray(currentList)
            historyPrefs.edit().putString(searchHistoryKey(profileId), jsonArray.toString()).apply()
        } catch (e: Exception) {
        }
    }

    companion object {
        private const val SMB_PREF_NAME = "smb_prefs"
        private const val SMB_KEY_PINNED_LEGACY = "pinned_paths"
        private const val SMB_KEY_PINNED_PREFIX = "pinned_paths_"
        private const val SMB_HISTORY_PREF = "smb_search_history_pref"
        private const val SMB_KEY_HISTORY_LEGACY = "smb_history_list"
        private const val SMB_KEY_HISTORY_PREFIX = "smb_history_list_"

        private fun pinnedKey(profileId: String): String =
            "$SMB_KEY_PINNED_PREFIX${profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }}"

        private fun searchHistoryKey(profileId: String): String =
            "$SMB_KEY_HISTORY_PREFIX${profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }}"

        fun clear(context: Context, profileId: String) {
            val target = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
            context.getSharedPreferences(SMB_PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(pinnedKey(target))
                .apply()
            context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
                .edit()
                .remove(searchHistoryKey(target))
                .apply()
        }
    }
}
