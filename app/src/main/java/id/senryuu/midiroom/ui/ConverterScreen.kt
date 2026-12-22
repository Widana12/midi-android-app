package id.senryuu.midiroom.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import id.senryuu.midiroom.MidiRoomController
import id.senryuu.midiroom.data.MidiApi
import id.senryuu.midiroom.data.SheetSaver
import id.senryuu.midiroom.tools.ConvertRequest
import id.senryuu.midiroom.tools.ConvertResult
import id.senryuu.midiroom.tools.CustomRange
import id.senryuu.midiroom.tools.CustomScale
import id.senryuu.midiroom.tools.MidiExport
import id.senryuu.midiroom.tools.PresetId
import id.senryuu.midiroom.tools.SheetConvert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val minNoteOptions = (24..96).map { it to SheetConvert.noteName(it) }
private val maxNoteOptions = (24..96).map { it to SheetConvert.noteName(it) }

private fun buildRequest(state: ConverterState) = ConvertRequest(
    notes = state.notes,
    preset = state.preset,
    custom = CustomRange(min = state.customMin, max = state.customMax, scale = state.customScale),
    transposeMode = state.transposeMode,
    semitones = state.manualShift,
    keySignature = state.detectedKey.ifBlank { null },
    bpm = state.detectedBpm,
    maxPoly = state.maxPoly,
    melodyOnly = state.melodyOnly,
    autoCorrect = state.autoCorrect,
    autoCorrectMethod = state.correctMethod,
)

private fun signatureOf(state: ConverterState): String = listOf(
    state.fileName,
    state.preset.id,
    state.customMin,
    state.customMax,
    state.customScale.id,
    state.transposeMode,
    state.manualShift,
    state.maxPoly,
    state.melodyOnly,
    state.autoCorrect,
    state.correctMethod,
    state.notes.size,
).joinToString("|")

private fun sheetFileName(fileName: String, preset: PresetId): String {
    val base = if (fileName.contains('.')) fileName.substringBeforeLast('.') else fileName
    return "${base.trim().ifBlank { "midi" }} ${preset.id}-sheet.mid"
}

private fun displayName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val value = cursor.getString(index)
                    if (!value.isNullOrBlank()) return value
                }
            }
        }
    } catch (_: Exception) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "midi.mid"
}

@Composable
fun ConverterScreen(
    converter: ConverterState,
    controller: MidiRoomController,
    onOpenAudio: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = converter
    val library by controller.state.collectAsState()
    val player by controller.player.state.collectAsState()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = displayName(context, uri)
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (bytes == null || bytes.isEmpty()) {
                    Toast.makeText(context, "Couldn't read that file.", Toast.LENGTH_SHORT).show()
                } else {
                    state.load(scope, name, bytes)
                }
            }
        }
    }

    val result: ConvertResult? = remember(
        state.notes, state.preset, state.customMin, state.customMax, state.customScale,
        state.transposeMode, state.manualShift, state.maxPoly, state.melodyOnly,
        state.autoCorrect, state.correctMethod, state.detectedBpm, state.detectedKey,
    ) {
        if (state.notes.isEmpty()) null else SheetConvert.convertToSheet(buildRequest(state))
    }
    val signature = signatureOf(state)
    LaunchedEffect(signature) {
        val p = controller.player.state.value
        if (p.itemId == MidiRoomController.SHEET_PLAYBACK_ID && state.playingSignature != null && state.playingSignature != signature) {
            controller.stopSheetIfCurrent()
            state.playingSignature = null
        }
    }

    val notices = library.notices
    val converterNotice = notices.converterNotificationText
    val showConverterNotice = notices.converterNotificationActive && converterNotice.isNotBlank() && converterNotice != library.dismissedNotice

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = Ink, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Piano, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Game tools", style = MaterialTheme.typography.labelMedium, color = Accent, fontWeight = FontWeight.SemiBold)
                Text(
                    "Game Sheet Converter",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Turn a MIDI file into a playable sheet for games with a small instrument — Sky, Heartopia, Roblox piano, or your own layout. Everything runs on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )

        if (showConverterNotice) {
            Spacer(Modifier.height(12.dp))
            NoticeBanner(
                text = converterNotice,
                linkLabel = notices.converterNotificationLinkLabel,
                linkUrl = notices.converterNotificationLinkUrl,
                onDismiss = { controller.dismissNotice(converterNotice) },
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("MIDI file")
        Spacer(Modifier.height(8.dp))
        when {
            state.loading -> {
                Surface(shape = RoundedCornerShape(18.dp), color = CardWhite, border = BorderStroke(1.dp, OutlineSoft), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(state.fileName, style = MaterialTheme.typography.bodyMedium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            state.loaded -> {
                Surface(shape = RoundedCornerShape(18.dp), color = CardWhite, border = BorderStroke(1.dp, OutlineSoft), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(AccentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Accent, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    state.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${state.notes.size} notes · ${state.detectedBpm?.let { "$it BPM" } ?: "unknown BPM"} · ${state.detectedKey.ifBlank { "unknown key" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Muted,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text("Change", color = Ink)
                            }
                            Spacer(Modifier.width(6.dp))
                            TextButton(onClick = { state.clear() }) {
                                Text("Remove file", color = Muted)
                            }
                        }
                    }
                }
            }
            else -> {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Choose MIDI file", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (state.failed) {
                    Spacer(Modifier.height(8.dp))
                    Text("That file is not a readable MIDI.", style = MaterialTheme.typography.bodySmall, color = Accent)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TagBg,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenAudio),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Have a recording instead? Convert audio to MIDI →",
                    style = MaterialTheme.typography.labelLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!state.loaded) return@Column

        Spacer(Modifier.height(20.dp))
        SectionTitle("Target instrument")
        Spacer(Modifier.height(10.dp))
        val presets = PresetId.entries
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { p ->
                        PresetCard(
                            preset = p,
                            selected = state.preset == p,
                            modifier = Modifier.weight(1f),
                            onClick = { state.choosePreset(p) },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (state.preset == PresetId.CUSTOM) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    FieldLabel("Lowest note")
                    Spacer(Modifier.height(6.dp))
                    PickerPill(
                        text = SheetConvert.noteName(state.customMin),
                        options = minNoteOptions,
                        onSelect = { state.customMin = it },
                    )
                }
                Column(Modifier.weight(1f)) {
                    FieldLabel("Highest note")
                    Spacer(Modifier.height(6.dp))
                    PickerPill(
                        text = SheetConvert.noteName(state.customMax),
                        options = maxNoteOptions.filter { it.first > state.customMin },
                        onSelect = { state.customMax = it },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            FieldLabel("Scale")
            Spacer(Modifier.height(6.dp))
            PickerPill(
                text = if (state.customScale == CustomScale.MAJOR) "C major only (white keys)" else "All semitones",
                options = listOf(
                    CustomScale.MAJOR to "C major only (white keys)",
                    CustomScale.CHROMATIC to "All semitones",
                ),
                onSelect = { state.customScale = it },
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("Transpose")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ChoicePill(
                text = "Auto (fit the song's key)",
                selected = state.transposeMode == "auto",
                onClick = { state.transposeMode = "auto" },
            )
            ChoicePill(
                text = "Manual",
                selected = state.transposeMode == "manual",
                onClick = { state.transposeMode = "manual" },
            )
        }
        if (state.transposeMode == "manual") {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Semitones", style = MaterialTheme.typography.labelLarge, color = Ink, modifier = Modifier.weight(1f))
                StepButton(icon = Icons.Rounded.Remove, contentDescription = "Decrease", enabled = state.manualShift > -24) {
                    state.manualShift = (state.manualShift - 1).coerceAtLeast(-24)
                }
                Text(
                    if (state.manualShift > 0) "+${state.manualShift}" else state.manualShift.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(48.dp),
                )
                StepButton(icon = Icons.Rounded.Add, contentDescription = "Increase", enabled = state.manualShift < 24) {
                    state.manualShift = (state.manualShift + 1).coerceAtMost(24)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        FieldLabel("Max notes at once")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3, 4).forEach { value ->
                ChoicePill(
                    text = value.toString(),
                    selected = state.maxPoly == value,
                    onClick = { state.maxPoly = value },
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        ToggleRow(
            title = "Melody only",
            checked = state.melodyOnly,
            onCheckedChange = { state.melodyOnly = it },
        )
        Spacer(Modifier.height(4.dp))
        ToggleRow(
            title = "Auto-correct",
            hint = "Cleans stray notes, fixes off-key notes and smooths awkward octave jumps.",
            checked = state.autoCorrect,
            onCheckedChange = { state.autoCorrect = it },
        )
        if (state.autoCorrect) {
            Spacer(Modifier.height(10.dp))
            FieldLabel("Correction")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoicePill(
                    text = "Clean-up",
                    selected = state.correctMethod == "clean",
                    onClick = { state.correctMethod = "clean" },
                )
                ChoicePill(
                    text = "Key-aware",
                    selected = state.correctMethod == "key",
                    onClick = { state.correctMethod = "key" },
                )
            }
            if (state.correctMethod == "key") {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Detects the song's key and moves off-key notes onto that scale.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Key map", modifier = Modifier.weight(1f))
            Text("${SheetConvert.buildLayout(state.preset, CustomRange(state.customMin, state.customMax, state.customScale)).size} keys", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        KeyMapGrid(
            preset = state.preset,
            custom = CustomRange(state.customMin, state.customMax, state.customScale),
            used = result?.keyCounts?.keys ?: emptySet(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when (state.preset) {
                PresetId.SKY -> "The grid mirrors the Sky lyre: top row C D E F G, middle A B C D E, bottom F G A B C."
                PresetId.HEARTOPIA -> "C3 to C6 with every sharp and flat — 37 keys. Use your game's key mapping with these note names."
                PresetId.ROBLOX -> "Use your game's key mapping with these note names."
                PresetId.CUSTOM -> "Generated from the range and scale you set."
            },
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
        )

        Spacer(Modifier.height(20.dp))
        SectionTitle("Your sheet")
        Spacer(Modifier.height(10.dp))
        if (result == null || result.notes.isEmpty()) {
            Surface(shape = RoundedCornerShape(16.dp), color = CardWhite, border = BorderStroke(1.dp, OutlineSoft), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "No notes fit this instrument. Try a wider range, another scale, or turn off melody only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                    modifier = Modifier.padding(14.dp),
                )
            }
        } else {
            SheetResult(
                result = result,
                fileName = state.fileName,
                preset = state.preset,
                playing = player.itemId == MidiRoomController.SHEET_PLAYBACK_ID && player.playing && state.playingSignature == signature,
                context = context,
                onTogglePlay = {
                    if (player.itemId == MidiRoomController.SHEET_PLAYBACK_ID && player.playing && state.playingSignature == signature) {
                        controller.stopPlayback()
                    } else {
                        state.playingSignature = signature
                        controller.playSheet(MidiExport.encodeMidiSheet(result.notes, result.beat), state.fileName)
                    }
                },
            )
        }
    }
}

@Composable
private fun PresetCard(preset: PresetId, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) AccentSoft else CardWhite,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Accent else OutlineSoft),
        modifier = modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    preset.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) AccentInk else Ink,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Accent, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(preset.description, style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Ink, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun <T> PickerPill(text: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = RoundedCornerShape(50),
            color = CardWhite,
            border = BorderStroke(1.dp, OutlineSoft),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).clickable { open = true },
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.labelLarge, color = Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Open", tint = Muted, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = CardWhite,
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
        ) {
            options.forEach { (value, label) ->
                val selected = label == text
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Accent else Ink,
                        )
                    },
                    trailingIcon = {
                        if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Accent, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        open = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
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
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (enabled) CardWhite else TagBg,
        border = BorderStroke(1.dp, OutlineSoft),
        modifier = Modifier.size(38.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (enabled) Ink else Muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(title: String, hint: String? = null, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Accent,
                uncheckedThumbColor = Muted,
                uncheckedTrackColor = TagBg,
                uncheckedBorderColor = OutlineSoft,
            ),
        )
    }
}

@Composable
private fun KeyMapGrid(preset: PresetId, custom: CustomRange, used: Set<Int>) {
    val layout = remember(preset, custom) { SheetConvert.buildLayout(preset, custom) }
    val rows = remember(layout) { layout.groupBy { it.row }.toSortedMap() }
    val maxCols = remember(layout) { (layout.maxOfOrNull { it.col } ?: 0) + 1 }
    val compact = maxCols > 7
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.values.forEach { rowKeys ->
            val byCol = rowKeys.associateBy { it.col }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until maxCols) {
                    val key = byCol[col]
                    if (key == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val isUsed = key.midi in used
                        Surface(
                            shape = RoundedCornerShape(if (compact) 6.dp else 10.dp),
                            color = if (isUsed) Ink else CardWhite,
                            border = if (isUsed) null else BorderStroke(1.dp, OutlineSoft),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = if (compact) 5.dp else 7.dp, horizontal = 1.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    key.jianpu ?: key.label,
                                    fontSize = if (compact) 10.sp else 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isUsed) Accent else Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                                if (compact) {
                                    Text(
                                        key.label,
                                        fontSize = 8.sp,
                                        color = if (isUsed) Cream else Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                    )
                                } else if (key.jianpu != null && key.key != null) {
                                    Text(
                                        key.key,
                                        fontSize = 10.sp,
                                        color = if (isUsed) Cream else Muted,
                                        maxLines = 1,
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
private fun SheetResult(
    result: ConvertResult,
    fileName: String,
    preset: PresetId,
    playing: Boolean,
    context: Context,
    onTogglePlay: () -> Unit,
) {
    val text = remember(result) { SheetConvert.sheetText(result) }
    val stats = result.stats
    var copied by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<ByteArray?>(null) }

    fun saveNow(bytes: ByteArray) {
        val ok = SheetSaver.save(context, sheetFileName(fileName, preset), bytes)
        Toast.makeText(
            context,
            if (ok) "Saved to Downloads/MIDI ROOM" else "Couldn't save the file",
            Toast.LENGTH_SHORT,
        ).show()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val bytes = pendingSave
        pendingSave = null
        if (granted && bytes != null) saveNow(bytes)
        else if (!granted) Toast.makeText(context, "Storage permission is needed to save the file", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Text(
        buildString {
            append("${stats.output} notes · ${stats.keysUsed} keys used · ${stats.shift} semitones")
            if (stats.fixed > 0) append(" · ${stats.fixed} auto-fixed")
        },
        style = MaterialTheme.typography.labelLarge,
        color = Ink,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "Bars are 4 beats. — holds a note, · is a rest. Read left to right.",
        style = MaterialTheme.typography.labelSmall,
        color = Muted,
    )
    Spacer(Modifier.height(10.dp))
    Surface(shape = RoundedCornerShape(16.dp), color = Ink, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = Cream,
            softWrap = false,
            modifier = Modifier
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(14.dp),
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = onTogglePlay,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (playing) "Stop" else "Play", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("MIDI sheet", text))
                    copied = true
                } catch (_: Exception) {
                    Toast.makeText(context, "Couldn't copy the sheet", Toast.LENGTH_SHORT).show()
                }
            },
            shape = RoundedCornerShape(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Ink, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (copied) "Copied" else "Copy", fontSize = 13.sp, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Button(
            onClick = {
                val bytes = MidiExport.encodeMidiSheet(result.notes, result.beat)
                val needsPermission = Build.VERSION.SDK_INT < 29 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                if (needsPermission) {
                    pendingSave = bytes
                    permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    saveNow(bytes)
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Save .mid", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
