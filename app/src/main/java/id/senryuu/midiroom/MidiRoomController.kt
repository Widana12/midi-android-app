package id.senryuu.midiroom

import id.senryuu.midiroom.data.AppPrefs
import id.senryuu.midiroom.data.MidiApi
import id.senryuu.midiroom.data.MidiItem
import id.senryuu.midiroom.data.PlaylistSummary
import id.senryuu.midiroom.data.SiteNotices
import id.senryuu.midiroom.player.SynthPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

data class LibraryUiState(
    val items: List<MidiItem> = emptyList(),
    val genres: List<String> = emptyList(),
    val moods: List<String> = emptyList(),
    val total: Int = 0,
    val query: String = "",
    val genre: String = "",
    val mood: String = "",
    val sort: String = "newest",
    val favoritesOnly: Boolean = false,
    val favorites: Set<String> = emptySet(),
    val collections: List<PlaylistSummary> = emptyList(),
    val featured: List<MidiItem> = emptyList(),
    val notices: SiteNotices = SiteNotices(),
    val dismissedNotice: String = "",
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextPage: Int = 1,
    val error: String? = null,
    val downloaded: Set<String> = emptySet(),
) {
    val filtering: Boolean
        get() = query.isNotBlank() || genre.isNotBlank() || mood.isNotBlank() || favoritesOnly
}

class MidiRoomController(
    private val scope: CoroutineScope,
    private val prefs: AppPrefs,
) {
    private val _state = MutableStateFlow(
        LibraryUiState(
            sort = prefs.sort,
            favorites = prefs.favoriteIds(),
            dismissedNotice = prefs.dismissedNotice,
            downloaded = prefs.downloadedIds(),
        )
    )
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    val player = SynthPlayer()

    private var searchJob: Job? = null
    private var moreJob: Job? = null
    private var requestToken = 0

    init {
        refresh()
    }

    fun dispose() {
        player.release()
        scope.coroutineContext[Job]?.cancel()
    }

    private fun friendlyError(error: Exception): String =
        if (error is IOException) "Couldn't reach midi.senryuu.my.id. Check your connection and try again."
        else error.message ?: "Something went wrong."

    private fun launchFirst(debounceMs: Long) {
        searchJob?.cancel()
        moreJob?.cancel()
        requestToken++
        val token = requestToken
        _state.value = _state.value.copy(error = null, loadingMore = false)
        searchJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            if (token != requestToken) return@launch
            val snapshot = _state.value
            if (snapshot.favoritesOnly && snapshot.favorites.isEmpty()) {
                _state.value = _state.value.copy(
                    items = emptyList(),
                    total = 0,
                    hasMore = false,
                    nextPage = 2,
                    loading = false,
                    error = null,
                )
                return@launch
            }
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val page = MidiApi.library(
                    page = 1,
                    query = snapshot.query,
                    genre = snapshot.genre,
                    mood = snapshot.mood,
                    sort = snapshot.sort,
                    ids = if (snapshot.favoritesOnly) snapshot.favorites else null,
                )
                if (token != requestToken) return@launch
                _state.value = _state.value.copy(
                    items = page.items,
                    genres = page.genres,
                    moods = page.moods,
                    total = page.total,
                    hasMore = page.hasMore,
                    nextPage = 2,
                    loading = false,
                    error = null,
                )
            } catch (e: Exception) {
                if (token != requestToken) return@launch
                _state.value = _state.value.copy(loading = false, error = friendlyError(e))
            }
        }
    }

    fun refresh() {
        launchFirst(0)
        loadExtras()
    }

    private fun loadExtras() {
        scope.launch {
            try {
                _state.value = _state.value.copy(collections = MidiApi.playlists())
            } catch (_: Exception) {
            }
        }
        scope.launch {
            try {
                val featured = MidiApi.library(page = 1, pageSize = 12, sort = "newest", featured = true)
                _state.value = _state.value.copy(featured = featured.items)
            } catch (_: Exception) {
            }
        }
        scope.launch {
            try {
                _state.value = _state.value.copy(notices = MidiApi.notices())
            } catch (_: Exception) {
            }
        }
    }

    fun setQuery(query: String) {
        if (_state.value.query == query) return
        _state.value = _state.value.copy(query = query)
        launchFirst(350)
    }

    fun setGenre(genre: String) {
        if (_state.value.genre == genre) return
        _state.value = _state.value.copy(genre = genre)
        launchFirst(0)
    }

    fun setMood(mood: String) {
        if (_state.value.mood == mood) return
        _state.value = _state.value.copy(mood = mood)
        launchFirst(0)
    }

    fun setFavoritesOnly(enabled: Boolean) {
        if (_state.value.favoritesOnly == enabled) return
        _state.value = _state.value.copy(favoritesOnly = enabled)
        launchFirst(0)
    }

    fun setSort(sort: String) {
        if (_state.value.sort == sort) return
        prefs.sort = sort
        _state.value = _state.value.copy(sort = sort)
        launchFirst(0)
    }

    fun resetFilters() {
        val s = _state.value
        if (!s.filtering) return
        _state.value = s.copy(query = "", genre = "", mood = "", favoritesOnly = false)
        launchFirst(0)
    }

    fun toggleFavorite(id: String) {
        val s = _state.value
        val next = if (id in s.favorites) s.favorites - id else s.favorites + id
        prefs.setFavoriteIds(next)
        _state.value = s.copy(favorites = next)
        if (s.favoritesOnly) launchFirst(0)
    }

    fun dismissNotice(text: String) {
        prefs.dismissedNotice = text
        _state.value = _state.value.copy(dismissedNotice = text)
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        if (s.favoritesOnly && s.favorites.isEmpty()) return
        val token = requestToken
        _state.value = s.copy(loadingMore = true)
        moreJob = scope.launch {
            try {
                val page = MidiApi.library(
                    page = s.nextPage,
                    query = s.query,
                    genre = s.genre,
                    mood = s.mood,
                    sort = s.sort,
                    ids = if (s.favoritesOnly) s.favorites else null,
                )
                if (token != requestToken) return@launch
                val cur = _state.value
                val known = cur.items.mapTo(HashSet()) { it.id }
                val merged = cur.items + page.items.filter { known.add(it.id) }
                _state.value = cur.copy(
                    items = merged,
                    total = page.total,
                    hasMore = page.hasMore,
                    nextPage = s.nextPage + 1,
                    loadingMore = false,
                )
            } catch (_: Exception) {
                if (token == requestToken) _state.value = _state.value.copy(loadingMore = false)
            }
        }
    }

    fun togglePlay(item: MidiItem) {
        val current = player.state.value
        if (current.itemId == item.id) {
            if (current.ready) {
                player.toggle()
                return
            }
            if (current.loading) return
        }
        player.setLoading(item.id, item.title, item.composer)
        scope.launch {
            try {
                val bytes = MidiApi.previewBytes(item.id)
                val cur = player.state.value
                if (cur.itemId == item.id && cur.loading) {
                    player.loadAndPlay(item.id, item.title, item.composer, bytes)
                }
            } catch (_: Exception) {
                val cur = player.state.value
                if (cur.itemId == item.id && cur.loading) {
                    player.setError(item.id, item.title, item.composer, "Couldn't load this MIDI. Check your connection.")
                }
            }
        }
    }

    // Plays a generated sheet through the same mini player; the id is not a library uuid.
    fun playSheet(bytes: ByteArray, subtitle: String) {
        player.setLoading(SHEET_PLAYBACK_ID, "Sheet preview", subtitle)
        try {
            player.loadAndPlay(SHEET_PLAYBACK_ID, "Sheet preview", subtitle, bytes)
        } catch (_: Exception) {
            player.setError(SHEET_PLAYBACK_ID, "Sheet preview", subtitle, "Couldn't play this sheet.")
        }
    }

    fun stopSheetIfCurrent() {
        val current = player.state.value
        if (current.itemId == SHEET_PLAYBACK_ID) player.stop()
    }

    fun toggleCurrent() = player.toggle()

    fun stopPlayback() = player.stop()

    fun onDownloadStarted(itemId: String) {
        prefs.markDownloaded(itemId)
        val s = _state.value
        val downloaded = s.downloaded + itemId
        val idx = s.items.indexOfFirst { it.id == itemId }
        if (idx < 0) {
            _state.value = s.copy(downloaded = downloaded)
            return
        }
        val updated = s.items.toMutableList()
        val cur = updated[idx]
        updated[idx] = cur.copy(downloadCount = cur.downloadCount + 1)
        _state.value = s.copy(items = updated, downloaded = downloaded)
    }

    companion object {
        const val SHEET_PLAYBACK_ID = "sheet-preview"
    }
}
