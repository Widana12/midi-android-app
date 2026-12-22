package id.senryuu.midiroom.data

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("midi_room", Context.MODE_PRIVATE)

    var sort: String
        get() = prefs.getString(KEY_SORT, SORT_NEWEST)?.takeIf { it in SORTS } ?: SORT_NEWEST
        set(value) {
            if (value in SORTS) prefs.edit().putString(KEY_SORT, value).apply()
        }

    var dismissedNotice: String
        get() = prefs.getString(KEY_DISMISSED_NOTICE, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_DISMISSED_NOTICE, value).apply()
        }

    fun downloadedIds(): Set<String> = prefs.getStringSet(KEY_DOWNLOADED, emptySet())?.toSet() ?: emptySet()

    fun markDownloaded(id: String) {
        val current = downloadedIds()
        if (id in current) return
        prefs.edit().putStringSet(KEY_DOWNLOADED, current + id).apply()
    }

    fun favoriteIds(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun setFavoriteIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, ids).apply()
    }

    companion object {
        const val SORT_NEWEST = "newest"
        val SORTS = listOf(SORT_NEWEST, "popular", "title", "bpm")
        private const val KEY_SORT = "sort"
        private const val KEY_DOWNLOADED = "downloaded_ids"
        private const val KEY_FAVORITES = "favorite_ids"
        private const val KEY_DISMISSED_NOTICE = "dismissed_notice"
    }
}
