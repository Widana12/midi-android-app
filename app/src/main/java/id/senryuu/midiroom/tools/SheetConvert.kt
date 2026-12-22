package id.senryuu.midiroom.tools

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class SheetNote(
    var start: Double,
    var duration: Double,
    var midi: Int,
    var velocity: Double,
)

data class LayoutKey(
    val midi: Int,
    val label: String,
    val key: String? = null,
    val jianpu: String? = null,
    val row: Int,
    val col: Int,
)

enum class PresetId(val id: String, val title: String, val description: String) {
    SKY("sky", "Sky · 15 keys", "3 rows of 5 keys, C major, C4 to C6."),
    HEARTOPIA("heartopia", "Heartopia · 37 keys", "Three octaves C3–C6, all semitones — white and black keys."),
    ROBLOX("roblox", "Roblox piano · 61 keys", "Standard 61-key piano, C2 to C7, all semitones."),
    CUSTOM("custom", "Custom range", "Use the notes your game actually has.");

    companion object {
        fun fromId(id: String): PresetId = entries.firstOrNull { it.id == id } ?: SKY
    }
}

enum class CustomScale(val id: String) {
    MAJOR("major"), CHROMATIC("chromatic");

    companion object {
        fun fromId(id: String): CustomScale = entries.firstOrNull { it.id == id } ?: MAJOR
    }
}

data class CustomRange(
    val min: Int = 48,
    val max: Int = 84,
    val scale: CustomScale = CustomScale.MAJOR,
)

data class PresetDefaults(val maxPoly: Int, val melodyOnly: Boolean)

data class ConvertRequest(
    val notes: List<SheetNote>,
    val preset: PresetId,
    val custom: CustomRange = CustomRange(),
    val transposeMode: String = "auto",
    val semitones: Int = 0,
    val keySignature: String? = null,
    val bpm: Int? = null,
    val maxPoly: Int = 2,
    val melodyOnly: Boolean = false,
    val autoCorrect: Boolean = false,
    val autoCorrectMethod: String = "clean",
)

data class ConvertStats(
    val input: Int,
    val output: Int,
    val snapped: Int,
    val dropped: Int,
    val shift: Int,
    val keysUsed: Int,
    val fixed: Int,
)

data class ConvertResult(
    val layout: List<LayoutKey>,
    val notes: List<SheetNote>,
    val bars: List<List<String>>,
    val cellWidth: Int,
    val duration: Double,
    val beat: Double,
    val step: Double,
    val subdivision: String,
    val keyCounts: Map<Int, Int>,
    val stats: ConvertStats,
)

// Kotlin port of src/sheetConvert.ts — keep the algorithms and tie-breaks in sync with the site.
object SheetConvert {
    private val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val DIATONIC_PCS = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    private fun pcOf(midi: Int): Int = ((midi % 12) + 12) % 12

    fun noteName(midi: Int): String = "${NOTE_NAMES[pcOf(midi)]}${Math.floorDiv(midi, 12) - 1}"

    fun parseNoteName(name: String): Int? {
        val match = Regex("^([A-G])(#?)(\\d)$").find(name.trim()) ?: return null
        val base = when (match.groupValues[1]) {
            "C" -> 0
            "D" -> 2
            "E" -> 4
            "F" -> 5
            "G" -> 7
            "A" -> 9
            else -> 11
        }
        return (match.groupValues[3].toInt() + 1) * 12 + base + if (match.groupValues[2].isNotEmpty()) 1 else 0
    }

    private val SKY: List<LayoutKey> = listOf(60, 62, 64, 65, 67, 69, 71, 72, 74, 76, 77, 79, 81, 83, 84)
        .mapIndexed { index, midi ->
            LayoutKey(midi = midi, label = noteName(midi), row = index / 5, col = index % 5)
        }

    private val HEARTOPIA: List<LayoutKey> = (0 until 37).map { index ->
        val midi = 48 + index
        LayoutKey(midi = midi, label = noteName(midi), row = index / 12, col = index % 12)
    }

    private val ROBLOX: List<LayoutKey> = (0 until 61).map { index ->
        val midi = 36 + index
        LayoutKey(midi = midi, label = noteName(midi), row = index / 12, col = index % 12)
    }

    fun presetDefaults(preset: PresetId): PresetDefaults = when (preset) {
        PresetId.SKY -> PresetDefaults(maxPoly = 2, melodyOnly = true)
        PresetId.HEARTOPIA -> PresetDefaults(maxPoly = 2, melodyOnly = true)
        PresetId.ROBLOX -> PresetDefaults(maxPoly = 3, melodyOnly = false)
        PresetId.CUSTOM -> PresetDefaults(maxPoly = 2, melodyOnly = false)
    }

    fun buildLayout(preset: PresetId, custom: CustomRange? = null): List<LayoutKey> {
        when (preset) {
            PresetId.SKY -> return SKY
            PresetId.HEARTOPIA -> return HEARTOPIA
            PresetId.ROBLOX -> return ROBLOX
            PresetId.CUSTOM -> Unit
        }
        val minMidi = max(0, min(126, custom?.min ?: 48))
        val maxMidi = max(minMidi + 1, min(127, custom?.max ?: 84))
        val chromatic = (custom?.scale ?: CustomScale.MAJOR) == CustomScale.CHROMATIC
        val keys = ArrayList<LayoutKey>()
        for (midi in minMidi..maxMidi) {
            if (!chromatic && pcOf(midi) !in DIATONIC_PCS) continue
            val row = if (chromatic) (midi - minMidi) / 12 else keys.size / 7
            val col = if (chromatic) (midi - minMidi) % 12 else keys.size % 7
            keys.add(LayoutKey(midi = midi, label = noteName(midi), row = row, col = col))
        }
        return keys
    }

    private fun nearestAllowed(midi: Int, allowed: List<Int>): Int {
        if (midi <= allowed.first()) return allowed.first()
        val last = allowed.size - 1
        if (midi >= allowed[last]) return allowed[last]
        var low = 0
        var high = last
        while (high - low > 1) {
            val middle = (low + high) shr 1
            if (allowed[middle] <= midi) low = middle else high = middle
        }
        return if (midi - allowed[low] <= allowed[high] - midi) allowed[low] else allowed[high]
    }

    private val KEY_PCS = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)

    fun preferredShift(keySignature: String?): Int? {
        if (keySignature.isNullOrBlank()) return null
        val match = Regex("^([A-G])([#b]?) (major|minor)$").find(keySignature.trim()) ?: return null
        var pc = KEY_PCS[match.groupValues[1]] ?: return null
        if (match.groupValues[2] == "#") pc += 1
        if (match.groupValues[2] == "b") pc -= 1
        val tonic = if (match.groupValues[3] == "minor") pc + 3 else pc
        return ((((-tonic + 6) % 12) + 12) % 12) - 6
    }

    // Fold by whole octaves only once a note is clearly outside the instrument;
    // boundary notes snap instead so a line touching the range edge keeps its contour.
    private const val FOLD_MARGIN = 2

    private fun foldIntoRange(valueIn: Int, min: Int, max: Int): Pair<Int, Int> {
        var value = valueIn
        var folded = 0
        if (max - min >= 12) {
            while (value < min - FOLD_MARGIN) {
                value += 12
                folded += 1
            }
            while (value > max + FOLD_MARGIN) {
                value -= 12
                folded += 1
            }
        }
        return value to folded
    }

    private fun autoShift(notes: List<SheetNote>, allowed: List<Int>, preferred: Int?): Int {
        val minMidi = allowed.first()
        val maxMidi = allowed.last()
        val histogram = IntArray(128)
        for (note in notes) {
            val midi = Math.round(note.midi.toDouble()).toInt().coerceIn(0, 127)
            histogram[midi] += 1
        }
        var best = 0
        var bestCost = Double.POSITIVE_INFINITY
        for (pc in -6..5) {
            for (octave in -3..3) {
                val shift = pc + octave * 12
                var cost = 0.0
                for (midi in 0 until 128) {
                    val count = histogram[midi]
                    if (count == 0) continue
                    val fold = foldIntoRange(midi + shift, minMidi, maxMidi)
                    val snapped = nearestAllowed(fold.first, allowed)
                    cost += count * (abs(snapped - fold.first) + fold.second * 1.5)
                }
                if (preferred != null && pc == preferred) cost -= 0.01
                if (cost < bestCost - 1e-9 || (abs(cost - bestCost) < 1e-9 && abs(shift) < abs(best))) {
                    best = shift
                    bestCost = cost
                }
            }
        }
        return best
    }

    private fun autoCorrectNotes(notes: List<SheetNote>, allowed: List<Int>, step: Double): Pair<List<SheetNote>, Int> {
        val allowedSet = allowed.toSet()
        val working = notes.map { it.copy() }.toMutableList()
        var fixed = 0

        working.sortWith(compareBy({ it.start }, { it.midi }))
        val groups = ArrayList<MutableList<SheetNote>>()
        for (note in working) {
            val last = groups.lastOrNull()
            if (last != null && abs(last[0].start - note.start) < 1e-6) last.add(note)
            else groups.add(mutableListOf(note))
        }

        var previousTop: Int? = null
        var previousStart = Double.NEGATIVE_INFINITY
        for (group in groups) {
            var top = group[0]
            for (note in group) if (note.midi > top.midi) top = note
            val prev = previousTop
            if (prev != null && group[0].start - previousStart <= step * 8 + 1e-9 && abs(top.midi - prev) > 12) {
                val trial = top.midi + if (top.midi > prev) -12 else 12
                if (
                    trial in allowedSet &&
                    abs(trial - prev) < abs(top.midi - prev) &&
                    group.none { it !== top && it.midi == trial }
                ) {
                    top.midi = trial
                    fixed += 1
                }
            }
            previousTop = top.midi
            previousStart = group[0].start
        }

        if (working.size > 3) {
            val mean = working.sumOf { it.velocity } / working.size
            val slots = HashMap<Int, Int>()
            for (note in working) {
                val slot = Math.round(note.start / step).toInt()
                slots[slot] = (slots[slot] ?: 0) + 1
            }
            val kept = working.filter { note ->
                if (note.duration > step + 1e-6 || note.velocity >= mean * 0.5) return@filter true
                val slot = Math.round(note.start / step).toInt()
                (slots[slot] ?: 0) > 1 || slots.containsKey(slot - 1) || slots.containsKey(slot + 1)
            }
            fixed += working.size - kept.size
            working.clear()
            working.addAll(kept)
        }

        working.sortWith(compareBy({ it.start }, { it.midi }))
        val repaired = repairNotes(working, step)
        return repaired.first to (fixed + repaired.second)
    }

    private fun repairNotes(notes: List<SheetNote>, step: Double): Pair<List<SheetNote>, Int> {
        var fixed = 0
        val sorted = notes.map { it.copy() }.sortedWith(compareBy({ it.start }, { it.midi }))
        val unique = LinkedHashMap<String, SheetNote>()
        for (note in sorted) {
            val key = "${Math.round(note.start / step)}:${note.midi}"
            val existing = unique[key]
            if (existing == null) {
                unique[key] = note
            } else {
                existing.velocity = max(existing.velocity, note.velocity)
                existing.duration = max(existing.duration, note.duration)
                fixed += 1
            }
        }

        val byPitch = unique.values.sortedWith(compareBy({ it.midi }, { it.start }))
        val merged = ArrayList<SheetNote>()
        for (note in byPitch) {
            val last = merged.lastOrNull()
            if (last != null && last.midi == note.midi && note.start <= last.start + last.duration + 1e-6) {
                last.duration = max(last.duration, note.start + note.duration - last.start)
            } else {
                merged.add(note)
            }
        }
        merged.sortWith(compareBy({ it.start }, { it.midi }))
        return merged to fixed
    }

    private val MAJOR_STEPS = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val MINOR_STEPS = intArrayOf(0, 2, 3, 5, 7, 8, 10)

    private fun detectScale(notes: List<SheetNote>): Set<Int>? {
        val weight = DoubleArray(12)
        var total = 0.0
        for (note in notes) {
            val pc = pcOf(note.midi)
            val mass = max(0.25, note.duration)
            weight[pc] += mass
            total += mass
        }
        if (total <= 0) return null
        var best: List<Int>? = null
        var bestScore = 0.0
        for (steps in listOf(MAJOR_STEPS, MINOR_STEPS)) {
            for (tonic in 0 until 12) {
                var score = 0.0
                for (step in steps) score += weight[(tonic + step) % 12] * (if (step == 0) 1.15 else 1.0)
                if (score > bestScore + 1e-9) {
                    bestScore = score
                    best = steps.map { (tonic + it) % 12 }
                }
            }
        }
        val chosen = best
        if (chosen == null || bestScore / total < 0.55) return null
        return chosen.toSet()
    }

    private fun keyCorrectNotes(notes: List<SheetNote>, allowed: List<Int>, step: Double): Pair<List<SheetNote>, Int> {
        val scale = detectScale(notes)
        val working = notes.map { it.copy() }.toMutableList()
        var fixed = 0
        if (scale != null) {
            for (note in working) {
                if (pcOf(note.midi) in scale) continue
                var target: Int? = null
                var distance = 3
                for (candidate in allowed) {
                    val delta = abs(candidate - note.midi)
                    if (delta >= distance || pcOf(candidate) !in scale) continue
                    target = candidate
                    distance = delta
                }
                if (target != null) {
                    note.midi = target
                    fixed += 1
                }
            }
        }
        val repaired = repairNotes(working, step)
        return repaired.first to (fixed + repaired.second)
    }

    private data class Pending(val start: Double, val midi: Int, val velocity: Double, val natural: Double)

    fun convertToSheet(request: ConvertRequest): ConvertResult? {
        if (request.notes.isEmpty()) return null
        val layout = buildLayout(request.preset, request.custom)
        if (layout.isEmpty()) return null
        val allowed = layout.map { it.midi }.sorted()
        val bpm = if (request.bpm != null && request.bpm in 40..300) request.bpm else 120
        val beat = 60.0 / bpm

        var source: List<SheetNote> = request.notes
        if (request.melodyOnly && source.size > 1) {
            val sorted = source.sortedWith(compareBy({ it.start }, { -it.midi }))
            val kept = ArrayList<SheetNote>()
            var clusterStart = Double.NEGATIVE_INFINITY
            var top: SheetNote? = null
            for (note in sorted) {
                if (note.start - clusterStart > 0.07) {
                    if (top != null) kept.add(top!!)
                    top = note
                    clusterStart = note.start
                } else if (top != null && (note.midi > top!!.midi || (note.midi == top!!.midi && note.velocity > top!!.velocity))) {
                    top = note
                }
            }
            if (top != null) kept.add(top!!)
            source = kept
        }

        val shift = if (request.transposeMode == "manual") {
            Math.round(request.semitones.toDouble()).toInt()
        } else {
            autoShift(source, allowed, preferredShift(request.keySignature))
        }
        val minMidi = allowed.first()
        val maxMidi = allowed.last()

        val onsetTimes = source.map { Math.round(it.start * 100) / 100.0 }.distinct().sorted()
        var medianGap = 0.25
        if (onsetTimes.size > 1) {
            val gaps = ArrayList<Double>()
            for (index in 1 until onsetTimes.size) gaps.add(onsetTimes[index] - onsetTimes[index - 1])
            gaps.sort()
            val mid = gaps[gaps.size / 2]
            medianGap = if (mid != 0.0) mid else 0.25
        }
        val subdivision = if (medianGap < 0.34) "16th" else "8th"
        val step = if (subdivision == "16th") beat / 4 else beat / 2

        var snapped = 0
        val pending = ArrayList<Pending>()
        for (note in source) {
            val fold = foldIntoRange(note.midi + shift, minMidi, maxMidi)
            val target = nearestAllowed(fold.first, allowed)
            if (target != fold.first) snapped += 1
            pending.add(
                Pending(
                    start = max(0.0, Math.round(note.start / step) * step),
                    midi = target,
                    velocity = note.velocity,
                    natural = note.duration,
                ),
            )
        }

        val uniqueStarts = pending.map { it.start }.distinct().sorted()
        val nextStart = HashMap<Double, Double>()
        for (index in uniqueStarts.indices) {
            nextStart[uniqueStarts[index]] = uniqueStarts.getOrNull(index + 1) ?: Double.POSITIVE_INFINITY
        }

        val bySlot = LinkedHashMap<String, Pending>()
        for (note in pending) {
            val slot = "${Math.round(note.start / step)}:${note.midi}"
            val existing = bySlot[slot]
            if (existing != null) {
                bySlot[slot] = existing.copy(
                    velocity = max(existing.velocity, note.velocity),
                    natural = max(existing.natural, note.natural),
                )
            } else {
                bySlot[slot] = note
            }
        }

        var notes: List<SheetNote> = bySlot.values.map { note ->
            var duration = max(step, Math.round(max(note.natural, step) / step) * step)
            val gap = (nextStart[note.start] ?: Double.POSITIVE_INFINITY) - note.start
            if (gap.isFinite() && gap > 0) duration = max(step, min(duration, gap))
            SheetNote(start = note.start, duration = duration, midi = note.midi, velocity = note.velocity)
        }.sortedWith(compareBy({ it.start }, { it.midi }))

        val limit = max(1, min(6, request.maxPoly))
        var dropped = 0
        if (limit < notes.size) {
            val active = ArrayList<SheetNote>()
            val kept = ArrayList<SheetNote>()
            for (note in notes) {
                for (index in active.indices.reversed()) {
                    if (active[index].start + active[index].duration <= note.start + 1e-9) active.removeAt(index)
                }
                if (active.size < limit) {
                    active.add(note)
                    kept.add(note)
                    continue
                }
                var weakestIndex = 0
                for (index in 1 until active.size) {
                    if (active[index].velocity < active[weakestIndex].velocity) weakestIndex = index
                }
                val weakest = active[weakestIndex]
                if (note.velocity > weakest.velocity) {
                    val at = kept.indexOfFirst { it === weakest }
                    if (at >= 0) kept.removeAt(at)
                    active.removeAt(weakestIndex)
                    active.add(note)
                    kept.add(note)
                    dropped += 1
                } else {
                    dropped += 1
                }
            }
            notes = kept.sortedWith(compareBy({ it.start }, { it.midi }))
        }

        val merged = ArrayList<SheetNote>()
        for (note in notes) {
            val last = merged.lastOrNull()
            if (last != null && last.midi == note.midi && note.start <= last.start + last.duration + 1e-6) {
                last.duration = max(last.duration, note.start + note.duration - last.start)
            } else {
                merged.add(note.copy())
            }
        }
        notes = merged

        var fixed = 0
        if (request.autoCorrect && notes.isNotEmpty()) {
            val corrected = if (request.autoCorrectMethod == "key") {
                keyCorrectNotes(notes, allowed, step)
            } else {
                autoCorrectNotes(notes, allowed, step)
            }
            notes = corrected.first
            fixed = corrected.second
        }

        val keyOf = layout.associateBy { it.midi }
        val cellsPerBar = if (subdivision == "16th") 16 else 8
        val totalSteps = notes.fold(0) { longest, note ->
            max(longest, Math.round((note.start + note.duration) / step).toInt())
        }
        val barCount = max(1, ceil(totalSteps.toDouble() / cellsPerBar).toInt())
        val cellCount = barCount * cellsPerBar
        val starts = arrayOfNulls<MutableList<String>>(cellCount)
        val covered = BooleanArray(cellCount)

        for (note in notes) {
            val startStep = Math.round(note.start / step).toInt()
            val span = max(1, Math.round(note.duration / step).toInt())
            for (offset in 0 until span) {
                if (startStep + offset in 0 until cellCount) covered[startStep + offset] = true
            }
            val key = keyOf[note.midi]
            val label = key?.jianpu ?: key?.label ?: noteName(note.midi)
            if (startStep in 0 until cellCount) {
                val cell = starts[startStep] ?: ArrayList<String>().also { starts[startStep] = it }
                cell.add(label)
            }
        }

        val bars = ArrayList<List<String>>(barCount)
        var cellWidth = 1
        for (bar in 0 until barCount) {
            val cells = ArrayList<String>(cellsPerBar)
            for (cell in 0 until cellsPerBar) {
                val index = bar * cellsPerBar + cell
                val tokens = starts[index]
                val value = when {
                    tokens != null -> tokens.joinToString("+")
                    covered[index] -> "–"
                    else -> "·"
                }
                cellWidth = max(cellWidth, value.length)
                cells.add(value)
            }
            bars.add(cells)
        }

        val keyCounts = LinkedHashMap<Int, Int>()
        for (note in notes) keyCounts[note.midi] = (keyCounts[note.midi] ?: 0) + 1
        val duration = notes.fold(0.0) { longest, note -> max(longest, note.start + note.duration) }

        return ConvertResult(
            layout = layout,
            notes = notes,
            bars = bars,
            cellWidth = cellWidth,
            duration = duration,
            beat = beat,
            step = step,
            subdivision = subdivision,
            keyCounts = keyCounts,
            stats = ConvertStats(
                input = request.notes.size,
                output = notes.size,
                snapped = snapped,
                dropped = dropped,
                shift = shift,
                keysUsed = keyCounts.size,
                fixed = fixed,
            ),
        )
    }

    fun sheetText(result: ConvertResult): String =
        result.bars.joinToString("\n") { bar ->
            bar.joinToString(" ") { it.padEnd(result.cellWidth) }.trimEnd()
        }
}
