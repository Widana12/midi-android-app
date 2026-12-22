package id.senryuu.midiroom.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.senryuu.midiroom.MidiRoomController
import id.senryuu.midiroom.data.MidiApi
import id.senryuu.midiroom.data.MidiItem
import id.senryuu.midiroom.data.NotFoundException
import id.senryuu.midiroom.data.PlaylistDetail
import kotlinx.coroutines.launch
import java.io.IOException

private fun discoverError(error: Exception): String =
    if (error is IOException) "Couldn't reach midi.senryuu.my.id. Check your connection and try again."
    else error.message ?: "Something went wrong."

@Composable
fun ComposerScreen(
    slug: String,
    fallbackName: String,
    controller: MidiRoomController,
    onBack: () -> Unit,
    onOpen: (MidiItem) -> Unit,
) {
    val library by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var name by remember(slug) { mutableStateOf(fallbackName) }
    var count by remember(slug) { mutableStateOf(0) }
    var missing by remember(slug) { mutableStateOf(false) }
    var error by remember(slug) { mutableStateOf<String?>(null) }
    var items by remember(slug) { mutableStateOf<List<MidiItem>>(emptyList()) }
    var hasMore by remember(slug) { mutableStateOf(false) }
    var nextPage by remember(slug) { mutableStateOf(2) }
    var loading by remember(slug) { mutableStateOf(true) }
    var loadingMore by remember(slug) { mutableStateOf(false) }
    var reload by remember(slug) { mutableStateOf(0) }

    LaunchedEffect(slug, reload) {
        loading = true
        error = null
        missing = false
        items = emptyList()
        hasMore = false
        nextPage = 2
        try {
            val summary = MidiApi.composer(slug)
            name = summary.name
            count = summary.count
            val first = MidiApi.library(page = 1, pageSize = 30, composer = summary.name, sort = "popular")
            items = first.items
            hasMore = first.hasMore
            nextPage = 2
        } catch (_: NotFoundException) {
            missing = true
        } catch (e: Exception) {
            error = discoverError(e)
        }
        loading = false
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        val page = nextPage
        scope.launch {
            try {
                val result = MidiApi.library(page = page, pageSize = 30, composer = name, sort = "popular")
                val known = items.mapTo(HashSet()) { it.id }
                items = items + result.items.filter { known.add(it.id) }
                hasMore = result.hasMore
                nextPage = page + 1
            } catch (_: Exception) {
            }
            loadingMore = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        DiscoverHeader(eyebrow = "Creator", title = name.ifBlank { "Creator" }, onBack = onBack) {
            if (!missing && !loading && error == null) {
                Text(
                    "$count published MIDI files",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            missing -> EmptyState("Creator not found", hint = "The link may be broken, or the creator was removed.")
            error != null -> ErrorState(error.orEmpty(), onRetry = { reload += 1 })
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (items.isEmpty()) {
                    item { EmptyState("This creator has no published files yet.", hint = "") }
                }
                items(items, key = { it.id }) { item ->
                    MidiCard(
                        item = item,
                        downloaded = item.id in library.downloaded,
                        favorite = item.id in library.favorites,
                        onClick = { onOpen(item) },
                        onToggleFavorite = { controller.toggleFavorite(item.id) },
                    )
                }
                if (items.isNotEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            when {
                                loadingMore -> CircularProgressIndicator(Modifier.size(24.dp), color = Accent, strokeWidth = 2.5.dp)
                                hasMore -> TextButton(onClick = { loadMore() }) {
                                    Text("Load more", color = Ink, fontWeight = FontWeight.SemiBold)
                                }
                                else -> Text(
                                    "You've reached the end · $count files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Muted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionScreen(
    slug: String,
    fallbackTitle: String,
    controller: MidiRoomController,
    onBack: () -> Unit,
    onOpen: (MidiItem) -> Unit,
) {
    val library by controller.state.collectAsState()
    var detail by remember(slug) { mutableStateOf<PlaylistDetail?>(null) }
    var missing by remember(slug) { mutableStateOf(false) }
    var error by remember(slug) { mutableStateOf<String?>(null) }
    var loading by remember(slug) { mutableStateOf(true) }
    var reload by remember(slug) { mutableStateOf(0) }

    LaunchedEffect(slug, reload) {
        loading = true
        error = null
        missing = false
        detail = null
        try {
            detail = MidiApi.playlist(slug)
        } catch (_: NotFoundException) {
            missing = true
        } catch (e: Exception) {
            error = discoverError(e)
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        val current = detail
        DiscoverHeader(
            eyebrow = "Collection",
            title = current?.title?.ifBlank { fallbackTitle } ?: fallbackTitle,
            onBack = onBack,
        ) {
            if (current != null) {
                Text(
                    "${current.items.size} MIDI files",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                if (current.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(current.description, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            missing -> EmptyState("This collection isn't here", hint = "The link may be broken, or the collection was removed.")
            error != null -> ErrorState(error.orEmpty(), onRetry = { reload += 1 })
            current == null || current.items.isEmpty() -> EmptyState("This collection has no published files yet.", hint = "")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(current.items, key = { it.id }) { item ->
                    MidiCard(
                        item = item,
                        downloaded = item.id in library.downloaded,
                        favorite = item.id in library.favorites,
                        onClick = { onOpen(item) },
                        onToggleFavorite = { controller.toggleFavorite(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverHeader(
    eyebrow: String,
    title: String,
    onBack: () -> Unit,
    below: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, OutlineSoft),
            modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onBack),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = Accent, fontWeight = FontWeight.SemiBold)
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            below()
        }
    }
}
