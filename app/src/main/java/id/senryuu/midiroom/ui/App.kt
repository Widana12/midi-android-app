package id.senryuu.midiroom.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import id.senryuu.midiroom.MidiRoomController
import id.senryuu.midiroom.data.AppPrefs
import id.senryuu.midiroom.data.Downloader
import id.senryuu.midiroom.data.MidiApi
import id.senryuu.midiroom.data.MidiItem
import id.senryuu.midiroom.data.PlaylistSummary
import id.senryuu.midiroom.data.SheetSaver
import id.senryuu.midiroom.data.composerSlug
import id.senryuu.midiroom.player.PlayerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max

sealed interface Screen {
    data object Library : Screen
    data object Converter : Screen
    data object Audio : Screen
    data class Detail(val item: MidiItem) : Screen
    data class Composer(val slug: String, val name: String) : Screen
    data class Collection(val slug: String, val title: String) : Screen
}

private data class SortOption(val value: String, val label: String, val icon: ImageVector)

private val sortOptions = listOf(
    SortOption(AppPrefs.SORT_NEWEST, "Newest", Icons.Rounded.Schedule),
    SortOption("popular", "Most downloaded", Icons.Rounded.TrendingUp),
    SortOption("title", "Title A–Z", Icons.Rounded.SortByAlpha),
    SortOption("bpm", "BPM", Icons.Rounded.Speed),
)

private fun screenKey(screen: Screen): String = when (screen) {
    is Screen.Library -> "library"
    is Screen.Converter -> "converter"
    is Screen.Audio -> "audio"
    is Screen.Detail -> "detail-${screen.item.id}"
    is Screen.Composer -> "composer-${screen.slug}"
    is Screen.Collection -> "collection-${screen.slug}"
}

@Composable
fun MidiRoomApp(controller: MidiRoomController, converter: ConverterState, audioState: AudioWebState) {
    var stack by remember { mutableStateOf<List<Screen>>(listOf(Screen.Library)) }
    val current = stack.last()
    val saveableStateHolder = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val player by controller.player.state.collectAsState()

    fun push(screen: Screen) {
        stack = stack + screen
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    fun openTab(tab: Screen) {
        stack = listOf(tab)
    }

    fun decodeBase64(b64: String): ByteArray? = try {
        Base64.decode(b64, Base64.DEFAULT).takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    BackHandler(enabled = stack.size > 1 || current !is Screen.Library) {
        if (stack.size > 1) pop() else stack = listOf(Screen.Library)
    }

    val showBar = player.itemId != null && (player.loading || player.ready || player.error != null)
    val isRoot = stack.size == 1

    Scaffold(
        containerColor = Cream,
        bottomBar = {
            if (showBar || isRoot) {
                Column(Modifier.navigationBarsPadding()) {
                    if (showBar) {
                        MiniPlayerBar(
                            player = player,
                            onToggle = { controller.toggleCurrent() },
                            onStop = { controller.stopPlayback() },
                        )
                    }
                    if (isRoot) {
                        MidBottomBar(active = current, onSelect = { openTab(it) })
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).background(Cream)) {
            saveableStateHolder.SaveableStateProvider(screenKey(current)) {
                when (current) {
                    is Screen.Library -> LibraryScreen(
                        controller = controller,
                        onOpen = { push(Screen.Detail(it)) },
                        onOpenCollection = { push(Screen.Collection(it.slug, it.title)) },
                    )

                    is Screen.Detail -> DetailScreen(
                        item = current.item,
                        controller = controller,
                        onBack = { pop() },
                        onOpen = { push(Screen.Detail(it)) },
                        onDownloaded = { updated ->
                            controller.onDownloadStarted(updated.id)
                            stack = stack.map {
                                if (it is Screen.Detail && it.item.id == updated.id) Screen.Detail(updated) else it
                            }
                        },
                        onOpenComposer = { name -> push(Screen.Composer(composerSlug(name), name)) },
                        onMakeSheet = { item ->
                            scope.launch {
                                try {
                                    val bytes = withContext(Dispatchers.IO) { MidiApi.previewBytes(item.id) }
                                    converter.load(scope, item.fileName.ifBlank { item.title + ".mid" }, bytes)
                                    openTab(Screen.Converter)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Couldn't load this MIDI. Check your connection.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )

                    is Screen.Composer -> ComposerScreen(
                        slug = current.slug,
                        fallbackName = current.name,
                        controller = controller,
                        onBack = { pop() },
                        onOpen = { push(Screen.Detail(it)) },
                    )

                    is Screen.Collection -> CollectionScreen(
                        slug = current.slug,
                        fallbackTitle = current.title,
                        controller = controller,
                        onBack = { pop() },
                        onOpen = { push(Screen.Detail(it)) },
                    )

                    is Screen.Converter -> ConverterScreen(
                        converter = converter,
                        controller = controller,
                        onOpenAudio = { openTab(Screen.Audio) },
                    )

                    is Screen.Audio -> AudioScreen(
                        state = audioState,
                        onOpenInConverter = { b64, name ->
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) { decodeBase64(b64) }
                                if (bytes == null) {
                                    Toast.makeText(context, "Couldn't open that MIDI.", Toast.LENGTH_SHORT).show()
                                } else {
                                    converter.load(scope, name, bytes)
                                    stack = listOf(Screen.Converter)
                                }
                            }
                        },
                        onSavedMidi = { b64, name ->
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) { decodeBase64(b64) }
                                if (bytes == null) {
                                    Toast.makeText(context, "Couldn't save the file", Toast.LENGTH_SHORT).show()
                                } else {
                                    val ok = withContext(Dispatchers.IO) {
                                        SheetSaver.save(context, name.ifBlank { "sheet.mid" }, bytes)
                                    }
                                    Toast.makeText(
                                        context,
                                        if (ok) "Saved to Downloads/MIDI ROOM" else "Couldn't save the file",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        onOpenSheets = { openTab(Screen.Converter) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MidBottomBar(active: Screen, onSelect: (Screen) -> Unit) {
    Surface(color = CardWhite, shadowElevation = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BottomTab("Library", Icons.Rounded.LibraryMusic, active is Screen.Library, Modifier.weight(1f)) {
                onSelect(Screen.Library)
            }
            BottomTab("Sheets", Icons.Rounded.Piano, active is Screen.Converter, Modifier.weight(1f)) {
                onSelect(Screen.Converter)
            }
            BottomTab("Audio", Icons.Rounded.GraphicEq, active is Screen.Audio, Modifier.weight(1f)) {
                onSelect(Screen.Audio)
            }
        }
    }
}

@Composable
private fun BottomTab(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) Ink else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, OutlineSoft),
        modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) Accent else Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Cream else Muted,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryScreen(
    controller: MidiRoomController,
    onOpen: (MidiItem) -> Unit,
    onOpenCollection: (PlaylistSummary) -> Unit,
) {
    val state by controller.state.collectAsState()
    val listState = rememberLazyListState()
    var sortMenuOpen by remember { mutableStateOf(false) }
    var moodMenuOpen by remember { mutableStateOf(false) }
    val currentSort = sortOptions.firstOrNull { it.value == state.sort } ?: sortOptions.first()

    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, state.hasMore, state.loading, state.loadingMore, state.items.size) {
        if (nearEnd && state.hasMore && !state.loading && !state.loadingMore) controller.loadMore()
    }
    val firstId = state.items.firstOrNull()?.id.orEmpty()
    var lastFirstId by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(firstId) {
        if (firstId.isEmpty()) return@LaunchedEffect
        if (lastFirstId.isNotEmpty() && lastFirstId != firstId) listState.scrollToItem(0)
        lastFirstId = firstId
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Ink,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "MIDI/ROOM",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    color = Ink,
                )
                Text(
                    if (state.total > 0) "${formatTotal(state.total)} free MIDI files" else "Free MIDI library",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
            Surface(
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, OutlineSoft),
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable { controller.refresh() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        tint = Ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = controller::setQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            placeholder = { Text("Search title, composer, tag…", color = Muted) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Muted) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { controller.setQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = Muted)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CardWhite,
                unfocusedContainerColor = CardWhite,
                focusedBorderColor = Ink,
                unfocusedBorderColor = OutlineSoft,
                cursorColor = Accent,
            ),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                GenreChip("All", state.genre.isEmpty()) { controller.setGenre("") }
            }
            item {
                FavoriteChip(
                    selected = state.favoritesOnly,
                    count = state.favorites.size,
                    onClick = { controller.setFavoritesOnly(!state.favoritesOnly) },
                )
            }
            items(state.genres) { genre ->
                GenreChip(genre, state.genre == genre) {
                    controller.setGenre(if (state.genre == genre) "" else genre)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (state.mood.isNotBlank()) AccentSoft else CardWhite,
                    border = BorderStroke(1.dp, if (state.mood.isNotBlank()) Accent else OutlineSoft),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { moodMenuOpen = true },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Mood, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            state.mood.ifBlank { "All moods" },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.mood.isNotBlank()) AccentInk else Ink,
                        )
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Change mood",
                            tint = Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = moodMenuOpen,
                    onDismissRequest = { moodMenuOpen = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = CardWhite,
                    tonalElevation = 2.dp,
                    shadowElevation = 8.dp,
                ) {
                    val moods = listOf("") + state.moods
                    moods.forEach { mood ->
                        val selected = state.mood == mood
                        DropdownMenuItem(
                            text = {
                                Text(
                                    mood.ifBlank { "All moods" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) Accent else Ink,
                                )
                            },
                            trailingIcon = {
                                if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Accent, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                moodMenuOpen = false
                                controller.setMood(mood)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = CardWhite,
                    border = BorderStroke(1.dp, OutlineSoft),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { sortMenuOpen = true },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(currentSort.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            currentSort.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Change sort",
                            tint = Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = CardWhite,
                    tonalElevation = 2.dp,
                    shadowElevation = 8.dp,
                ) {
                    sortOptions.forEach { option ->
                        val selected = option.value == state.sort
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) Accent else Ink,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    option.icon,
                                    contentDescription = null,
                                    tint = if (selected) Accent else Muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = Accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                sortMenuOpen = false
                                controller.setSort(option.value)
                            },
                        )
                    }
                }
            }
            if (state.filtering) {
                Spacer(Modifier.width(8.dp))
                GenreChip("Reset filters", false) { controller.resetFilters() }
            }
        }

        val notices = state.notices
        val showNotice = notices.notificationActive &&
            notices.notificationText.isNotBlank() &&
            notices.notificationText != state.dismissedNotice
        if (showNotice) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                NoticeBanner(
                    text = notices.notificationText,
                    linkLabel = notices.notificationLinkLabel,
                    linkUrl = notices.notificationLinkUrl,
                    onDismiss = { controller.dismissNotice(notices.notificationText) },
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val noFilters = !state.filtering
            when {
                state.loading && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Accent)
                    }
                }
                state.favoritesOnly && state.favorites.isEmpty() -> {
                    EmptyState(
                        "No favorites yet",
                        hint = "Tap the heart on any song to keep it here. Favorites are saved on this device.",
                    )
                }
                state.error != null && state.items.isEmpty() -> {
                    ErrorState(state.error.orEmpty(), onRetry = { controller.refresh() })
                }
                state.items.isEmpty() -> {
                    EmptyState(
                        when {
                            state.query.isNotBlank() -> "No MIDI files match \"${state.query}\"."
                            state.filtering -> "No MIDI files match these filters."
                            else -> "No MIDI files found."
                        },
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (state.error != null) {
                            item {
                                InlineError(state.error.orEmpty()) { controller.refresh() }
                            }
                        }
                        if (noFilters && state.collections.isNotEmpty()) {
                            item {
                                Column {
                                    SectionTitle("Collections")
                                    Text(
                                        "Hand-picked sets of MIDI files.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Muted,
                                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(state.collections, key = { it.id }) { collection ->
                                            CollectionCard(collection) { onOpenCollection(collection) }
                                        }
                                    }
                                }
                            }
                        }
                        if (noFilters && state.featured.isNotEmpty()) {
                            item {
                                Column {
                                    SectionTitle("Featured")
                                    Spacer(Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(state.featured, key = { it.id }) { item ->
                                            FeaturedCard(
                                                item = item,
                                                downloaded = item.id in state.downloaded,
                                                onClick = { onOpen(item) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (noFilters) {
                            item {
                                Box(Modifier.padding(top = 4.dp)) {
                                    SectionTitle("Browse all")
                                }
                            }
                        }
                        items(state.items, key = { it.id }) { item ->
                            MidiCard(
                                item = item,
                                downloaded = item.id in state.downloaded,
                                favorite = item.id in state.favorites,
                                onClick = { onOpen(item) },
                                onToggleFavorite = { controller.toggleFavorite(item.id) },
                            )
                        }
                        item {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                when {
                                    state.loadingMore -> CircularProgressIndicator(
                                        Modifier.size(24.dp),
                                        color = Accent,
                                        strokeWidth = 2.5.dp,
                                    )
                                    state.hasMore -> TextButton(onClick = { controller.loadMore() }) {
                                        Text("Load more", color = Ink, fontWeight = FontWeight.SemiBold)
                                    }
                                    state.items.isNotEmpty() -> Text(
                                        "You've reached the end · ${formatTotal(state.total)} files",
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
}

@Composable
private fun CollectionCard(collection: PlaylistSummary, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, OutlineSoft),
        shadowElevation = 1.dp,
        modifier = Modifier.width(200.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    collection.title.ifBlank { "Collection" },
                    style = MaterialTheme.typography.titleSmall,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${collection.count} MIDI files",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                    maxLines = 1,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedCard(item: MidiItem, downloaded: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, if (downloaded) Color(0xFFBFDCC7) else OutlineSoft),
        shadowElevation = 1.dp,
        modifier = Modifier.width(230.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.composer.isNotBlank()) {
                        Text(
                            item.composer,
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.genre.isNotBlank()) TagChip(item.genre, AccentSoft, AccentInk)
                item.bpm?.let { TagChip("$it BPM") }
                IconTagChip(Icons.Rounded.Download, formatCount(item.downloadCount))
                if (downloaded) DownloadedBadge()
            }
        }
    }
}

@Composable
private fun FavoriteChip(selected: Boolean, count: Int, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Ink else CardWhite,
        contentColor = if (selected) Cream else Muted,
        border = if (selected) null else BorderStroke(1.dp, OutlineSoft),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = if (selected) Accent else Accent,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                if (count > 0) "Favorites · $count" else "Favorites",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailScreen(
    item: MidiItem,
    controller: MidiRoomController,
    onBack: () -> Unit,
    onOpen: (MidiItem) -> Unit,
    onDownloaded: (MidiItem) -> Unit,
    onOpenComposer: (String) -> Unit,
    onMakeSheet: (MidiItem) -> Unit,
) {
    val player by controller.player.state.collectAsState()
    val library by controller.state.collectAsState()
    val downloaded = item.id in library.downloaded
    val favorite = item.id in library.favorites
    val context = LocalContext.current
    val related by produceState<List<MidiItem>?>(initialValue = null, item.id) {
        value = try {
            MidiApi.related(item.id)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun startDownload() {
        val ok = Downloader.enqueue(context, item)
        if (ok) onDownloaded(item.copy(downloadCount = item.downloadCount + 1))
        Toast.makeText(
            context,
            if (ok) "Download started — check Downloads/MIDI ROOM" else "Couldn't start download",
            Toast.LENGTH_SHORT,
        ).show()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startDownload()
        else Toast.makeText(context, "Storage permission is needed to save the file", Toast.LENGTH_SHORT).show()
    }

    val tagList = remember(item.tags) {
        item.tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(item.id) { scrollState.scrollTo(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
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
            Spacer(Modifier.width(10.dp))
            Text("MIDI file", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = if (favorite) AccentSoft else CardWhite,
                border = if (favorite) null else BorderStroke(1.dp, OutlineSoft),
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable { controller.toggleFavorite(item.id) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                        tint = if (favorite) Accent else Ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(
                item.title.ifBlank { "Untitled" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            if (item.composer.isNotBlank()) {
                Text(
                    item.composer,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenComposer(item.composer) },
                )
            }

            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.genre.isNotBlank()) TagChip(item.genre, AccentSoft, AccentInk)
                if (item.mood.isNotBlank()) TagChip(item.mood)
                item.bpm?.let { TagChip("$it BPM") }
                if (item.keySignature.isNotBlank()) TagChip(item.keySignature)
                if (item.sizeBytes > 0) TagChip(formatSize(item.sizeBytes))
                IconTagChip(Icons.Rounded.Download, formatCount(item.downloadCount))
                if (downloaded) DownloadedBadge()
            }

            Spacer(Modifier.height(16.dp))
            PlayerCard(item, player, onPlay = { controller.togglePlay(item) })

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val needsPermission = Build.VERSION.SDK_INT < 29 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    else startDownload()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (downloaded) "Download again" else "Download .mid",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (downloaded) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Saved in Downloads/MIDI ROOM",
                    style = MaterialTheme.typography.labelSmall,
                    color = Green,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onMakeSheet(item) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, OutlineSoft),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Piano, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Game sheet", color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                if (item.composer.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onOpenComposer(item.composer) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, OutlineSoft),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("More songs", color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            if (item.description.isNotBlank()) {
                Spacer(Modifier.height(20.dp))
                SectionTitle("About")
                Spacer(Modifier.height(6.dp))
                Text(item.description, style = MaterialTheme.typography.bodyMedium, color = Muted)
            }

            if (tagList.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                SectionTitle("Tags")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tagList.forEach { TagChip(it) }
                }
            }

            val rel = related
            if (rel != null && rel.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                SectionTitle("Related MIDI")
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rel.forEach { relatedItem ->
                        MidiCard(
                            item = relatedItem,
                            downloaded = relatedItem.id in library.downloaded,
                            favorite = relatedItem.id in library.favorites,
                            onClick = { onOpen(relatedItem) },
                            onToggleFavorite = { controller.toggleFavorite(relatedItem.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerCard(item: MidiItem, player: PlayerUiState, onPlay: () -> Unit) {
    val isCurrent = player.itemId == item.id
    val ready = isCurrent && player.ready
    val playing = isCurrent && player.playing
    val loading = isCurrent && player.loading
    val error = if (isCurrent) player.error else null
    val finished = isCurrent && !ready && !loading && error == null &&
        player.durationSec > 0 && player.positionSec >= player.durationSec - 0.5
    val progress = if (isCurrent && player.durationSec > 0) {
        (player.positionSec / player.durationSec).toFloat().coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Ink,
        contentColor = Cream,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier.background(Brush.linearGradient(listOf(Ink, InkSoft, Color(0xFF3B2A21)))),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = Accent,
                        contentColor = Color.White,
                        modifier = Modifier.size(54.dp).clip(CircleShape).clickable(onClick = onPlay),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (loading) {
                                CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                            } else {
                                Icon(
                                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                loading -> "Loading MIDI…"
                                playing -> "Playing preview"
                                ready -> "Paused"
                                finished -> "Finished — tap to replay"
                                else -> "In-app MIDI preview"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = Cream,
                        )
                        Text(
                            when {
                                error != null -> error
                                isCurrent && player.durationSec > 0 ->
                                    "${formatTime(player.positionSec)} / ${formatTime(player.durationSec)} · synthesized on your phone"
                                else -> "Plays right here with a built-in synth, no download needed"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xCCF3F1E8),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isCurrent && player.durationSec > 0) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = Accent,
                        trackColor = Color(0x33FFFFFF),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(player: PlayerUiState, onToggle: () -> Unit, onStop: () -> Unit) {
    Surface(
        color = Ink,
        contentColor = Cream,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            val progress = if (player.durationSec > 0) {
                (player.positionSec / player.durationSec).toFloat().coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = Accent,
                trackColor = Color(0x33FFFFFF),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (player.error != null) {
                        Text(
                            "Playback problem",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFFFB4A6),
                        )
                        Text(
                            player.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xCCF3F1E8),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            player.title.ifBlank { "MIDI" },
                            style = MaterialTheme.typography.titleSmall,
                            color = Cream,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when {
                                player.loading -> "Loading…"
                                player.ready ->
                                    "${if (player.playing) "Playing" else "Paused"} · " +
                                        "${formatTime(player.positionSec)} / ${formatTime(player.durationSec)}"
                                else -> player.composer
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xB3F3F1E8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (player.loading) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp).padding(end = 4.dp),
                        color = Cream,
                        strokeWidth = 2.dp,
                    )
                } else if (player.ready) {
                    IconButton(onClick = onToggle) {
                        Icon(
                            if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (player.playing) "Pause" else "Play",
                            tint = Cream,
                        )
                    }
                }
                IconButton(onClick = onStop) {
                    Icon(Icons.Rounded.Close, contentDescription = "Stop", tint = Cream)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MidiCard(
    item: MidiItem,
    downloaded: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(1.dp, if (downloaded) Color(0xFFBFDCC7) else OutlineSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(AccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.composer.isNotBlank()) {
                        Text(
                            item.composer,
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = if (favorite) AccentSoft else TagBg,
                    modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onToggleFavorite),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                            tint = if (favorite) Accent else Muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.genre.isNotBlank()) TagChip(item.genre, AccentSoft, AccentInk)
                if (item.mood.isNotBlank()) TagChip(item.mood)
                item.bpm?.let { TagChip("$it BPM") }
                if (item.keySignature.isNotBlank()) TagChip(item.keySignature)
                IconTagChip(Icons.Rounded.Download, formatCount(item.downloadCount))
                if (downloaded) DownloadedBadge()
            }
        }
    }
}

@Composable
private fun GenreChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Ink else CardWhite,
        contentColor = if (selected) Cream else Muted,
        border = if (selected) null else BorderStroke(1.dp, OutlineSoft),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (selected) 10.dp else 14.dp,
                end = 14.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
internal fun TagChip(text: String, background: Color = TagBg, foreground: Color = Muted) {
    Surface(shape = RoundedCornerShape(50), color = background) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun IconTagChip(icon: ImageVector, text: String, background: Color = TagBg, foreground: Color = Muted) {
    Surface(shape = RoundedCornerShape(50), color = background) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = foreground, maxLines = 1)
        }
    }
}

@Composable
internal fun DownloadedBadge() {
    Surface(shape = RoundedCornerShape(50), color = GreenSoft) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Green, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
            Text("Downloaded", style = MaterialTheme.typography.labelSmall, color = Green, maxLines = 1)
        }
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 4.dp, height = 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Accent),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = Ink)
    }
}

@Composable
internal fun NoticeBanner(text: String, linkLabel: String, linkUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AccentSoft,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = AccentInk)
                if (linkUrl.isNotBlank()) {
                    Text(
                        (linkLabel.ifBlank { "Open" }) + " →",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { openLink(context, linkUrl) },
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = AccentInk, modifier = Modifier.size(18.dp))
            }
        }
    }
}

internal fun openLink(context: Context, rawUrl: String) {
    val url = rawUrl.trim()
    if (url.isEmpty()) return
    val absolute = when {
        url.startsWith("https://", ignoreCase = true) -> url
        url.startsWith("http://", ignoreCase = true) -> "https://" + url.substring(7)
        url.startsWith("/") -> MidiApi.SITE + url
        else -> MidiApi.SITE + "/" + url
    }
    if (!absolute.startsWith("https://", ignoreCase = true)) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(absolute)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

@Composable
internal fun EmptyState(message: String, hint: String = "", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(CircleShape).background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Ink, fontWeight = FontWeight.SemiBold)
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
internal fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Couldn't load the library", style = MaterialTheme.typography.titleMedium, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Muted)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream),
        ) {
            Text("Retry")
        }
    }
}

@Composable
internal fun InlineError(message: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AccentSoft,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = AccentInk,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text("Retry", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun formatTime(seconds: Double): String {
    val total = max(0, seconds.toInt())
    return "%d:%02d".format(Locale.US, total / 60, total % 60)
}

private fun formatCount(count: Int): String =
    if (count >= 1000) String.format(Locale.US, "%.1fk", count / 1000.0) else count.toString()

private fun formatTotal(total: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(total)

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
