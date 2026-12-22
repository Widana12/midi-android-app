package id.senryuu.midiroom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.senryuu.midiroom.data.MidiApi
import id.senryuu.midiroom.player.MidiParser
import id.senryuu.midiroom.tools.CustomScale
import id.senryuu.midiroom.tools.MidiAnalysisReader
import id.senryuu.midiroom.tools.PresetId
import id.senryuu.midiroom.tools.SheetConvert
import id.senryuu.midiroom.tools.SheetNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ConverterState {
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var fileName by mutableStateOf("")
    var notes by mutableStateOf<List<SheetNote>>(emptyList())
    var detectedBpm by mutableStateOf<Int?>(null)
    var detectedKey by mutableStateOf("")
    var preset by mutableStateOf(PresetId.SKY)
    var customMin by mutableStateOf(48)
    var customMax by mutableStateOf(84)
    var customScale by mutableStateOf(CustomScale.MAJOR)
    var transposeMode by mutableStateOf("auto")
    var manualShift by mutableStateOf(0)
    var maxPoly by mutableStateOf(2)
    var melodyOnly by mutableStateOf(true)
    var autoCorrect by mutableStateOf(false)
    var correctMethod by mutableStateOf("clean")
    var playingSignature by mutableStateOf<String?>(null)
    private var loadToken = 0

    fun choosePreset(next: PresetId) {
        preset = next
        val defaults = SheetConvert.presetDefaults(next)
        maxPoly = defaults.maxPoly
        melodyOnly = defaults.melodyOnly
    }

    fun load(scope: CoroutineScope, name: String, bytes: ByteArray) {
        loadToken += 1
        val token = loadToken
        loading = true
        loaded = false
        failed = false
        fileName = name.ifBlank { "midi.mid" }
        notes = emptyList()
        detectedBpm = null
        detectedKey = ""
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                try {
                    val parsed = MidiParser.parse(bytes)
                    val analysis = MidiAnalysisReader.analyze(bytes)
                    Triple(
                        parsed.notes.map { SheetNote(it.startSec, it.endSec - it.startSec, it.midi, it.velocity) },
                        analysis.bpm,
                        analysis.keySignature,
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (token != loadToken) return@launch
            loading = false
            if (outcome == null) {
                failed = true
                loaded = false
                return@launch
            }
            notes = outcome.first
            detectedBpm = outcome.second
            detectedKey = outcome.third
            loaded = true
            MidiApi.recordToolUse("sheets")
        }
    }

    fun clear() {
        loadToken += 1
        loading = false
        loaded = false
        failed = false
        fileName = ""
        notes = emptyList()
        detectedBpm = null
        detectedKey = ""
    }
}
