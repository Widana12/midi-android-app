package id.senryuu.midiroom.tools

data class MidiAnalysis(val bpm: Int?, val keySignature: String)

// Kotlin port of src/midiAnalysis.ts: reads tempo (0x51) and key signature (0x59) meta
// events, limited to the keys the library can store.
object MidiAnalysisReader {
    private val ALLOWED_KEYS = setOf("C major", "G major", "D major", "A major", "E major", "A minor", "E minor", "B minor", "D minor", "F major")
    private val MAJOR_KEYS = listOf("Cb major", "Gb major", "Db major", "Ab major", "Eb major", "Bb major", "F major", "C major", "G major", "D major", "A major", "E major", "B major", "F# major", "C# major")
    private val MINOR_KEYS = listOf("Ab minor", "Eb minor", "Bb minor", "F minor", "C minor", "G minor", "D minor", "A minor", "E minor", "B minor", "F# minor", "C# minor", "G# minor", "D# minor", "A# minor")

    private class ScanState(val smpte: Boolean) {
        var bpm: Int? = null
        var keySignature: String = ""
        var sawTempo: Boolean = false
        var sawKey: Boolean = false
    }

    private class Cursor(var offset: Int)

    private fun readVarLength(bytes: ByteArray, cursor: Cursor, end: Int): Int? {
        var value = 0
        for (count in 0 until 4) {
            if (cursor.offset >= end) return null
            val byte = bytes[cursor.offset++].toInt() and 0xFF
            value = (value shl 7) or (byte and 0x7F)
            if (byte and 0x80 == 0) return value
        }
        return null
    }

    private fun byteAt(bytes: ByteArray, index: Int): Int = bytes[index].toInt() and 0xFF

    private fun scanTrack(bytes: ByteArray, start: Int, end: Int, state: ScanState) {
        val cursor = Cursor(start)
        var running = 0
        while (cursor.offset < end) {
            val delta = readVarLength(bytes, cursor, end) ?: return
            @Suppress("UNUSED_VARIABLE")
            val ignored = delta
            if (cursor.offset >= end) return
            var status = byteAt(bytes, cursor.offset)
            if (status and 0x80 != 0) {
                running = status
                cursor.offset += 1
            } else if (running != 0) {
                status = running
            } else {
                return
            }

            if (status == 0xFF) {
                if (cursor.offset >= end) return
                val type = byteAt(bytes, cursor.offset++)
                val length = readVarLength(bytes, cursor, end) ?: return
                if (cursor.offset + length > end) return
                if (type == 0x51 && length == 3) {
                    val tempo = (byteAt(bytes, cursor.offset) shl 16) or
                        (byteAt(bytes, cursor.offset + 1) shl 8) or
                        byteAt(bytes, cursor.offset + 2)
                    if (tempo > 0 && !state.smpte) {
                        val bpm = Math.round(60_000_000.0 / tempo).toInt()
                        if (bpm in 40..300) state.bpm = bpm
                    }
                    state.sawTempo = true
                } else if (type == 0x59 && length >= 2) {
                    val sf = bytes[cursor.offset].toInt()
                    val minor = byteAt(bytes, cursor.offset + 1)
                    if (sf in -7..7 && (minor == 0 || minor == 1)) {
                        val name = (if (minor == 1) MINOR_KEYS else MAJOR_KEYS)[sf + 7]
                        if (name in ALLOWED_KEYS) state.keySignature = name
                    }
                    state.sawKey = true
                }
                cursor.offset += length
                if (type == 0x2F) return
            } else if (status == 0xF0 || status == 0xF7) {
                val length = readVarLength(bytes, cursor, end) ?: return
                if (cursor.offset + length > end) return
                cursor.offset += length
            } else if (status >= 0xF0) {
                return
            } else {
                val high = status and 0xF0
                cursor.offset += if (high == 0xC0 || high == 0xD0) 1 else 2
            }

            if (state.sawTempo && state.sawKey) return
        }
    }

    fun analyze(bytes: ByteArray): MidiAnalysis {
        return try {
            if (bytes.size < 14) return MidiAnalysis(null, "")
            if (String(bytes, 0, 4, Charsets.ISO_8859_1) != "MThd") return MidiAnalysis(null, "")
            val headerLength = ((byteAt(bytes, 4) shl 24) or (byteAt(bytes, 5) shl 16) or (byteAt(bytes, 6) shl 8) or byteAt(bytes, 7))
            val trackCount = (byteAt(bytes, 10) shl 8) or byteAt(bytes, 11)
            val division = (byteAt(bytes, 12) shl 8) or byteAt(bytes, 13)
            if (headerLength < 6 || 8 + headerLength > bytes.size) return MidiAnalysis(null, "")
            val state = ScanState(smpte = division and 0x8000 != 0)
            var offset = 8 + headerLength
            var track = 0
            while (track < trackCount && offset + 8 <= bytes.size) {
                if (String(bytes, offset, 4, Charsets.ISO_8859_1) != "MTrk") break
                val length = (byteAt(bytes, offset + 4) shl 24) or (byteAt(bytes, offset + 5) shl 16) or
                    (byteAt(bytes, offset + 6) shl 8) or byteAt(bytes, offset + 7)
                val end = offset + 8 + length
                if (end > bytes.size || length < 0) break
                scanTrack(bytes, offset + 8, end, state)
                if (state.sawTempo && state.sawKey) break
                offset = end
                track += 1
            }
            MidiAnalysis(bpm = if (state.sawTempo) state.bpm else null, keySignature = state.keySignature)
        } catch (_: Exception) {
            MidiAnalysis(null, "")
        }
    }
}
