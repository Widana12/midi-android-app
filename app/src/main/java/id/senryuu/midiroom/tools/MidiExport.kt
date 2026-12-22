package id.senryuu.midiroom.tools

import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

// Kotlin port of src/midiExport.ts: single-track SMF with one tempo event.
object MidiExport {
    private const val PPQ = 480

    private fun varLength(valueIn: Int): IntArray {
        var value = valueIn
        val bytes = ArrayList<Int>()
        bytes.add(value and 0x7F)
        var rest = value shr 7
        while (rest > 0) {
            bytes.add(0, (rest and 0x7F) or 0x80)
            rest = rest shr 7
        }
        return bytes.toIntArray()
    }

    private class Event(val tick: Long, val off: Boolean, val bytes: IntArray)

    fun encodeMidiSheet(notes: List<SheetNote>, beat: Double): ByteArray {
        val secondsPerQuarter = if (beat > 0) beat else 0.5
        val ticksPerSecond = PPQ / secondsPerQuarter
        val tempo = min(0xFFFFFF, Math.round(secondsPerQuarter * 1e6)).toInt()

        val events = ArrayList<Event>(notes.size * 2)
        for (note in notes) {
            val midi = note.midi.coerceIn(0, 127)
            val on = max(0L, Math.round(note.start * ticksPerSecond))
            val off = max(on + 1, Math.round((note.start + note.duration) * ticksPerSecond))
            val velocity = Math.round(note.velocity * 127).toInt().coerceIn(1, 127)
            events.add(Event(on, false, intArrayOf(0x90, midi, velocity)))
            events.add(Event(off, true, intArrayOf(0x80, midi, 0x40)))
        }
        events.sortWith(compareBy({ it.tick }, { if (it.off) 0 else 1 }))

        val track = ByteArrayOutputStream()
        track.write(0x00)
        track.write(0xFF)
        track.write(0x51)
        track.write(0x03)
        track.write((tempo shr 16) and 0xFF)
        track.write((tempo shr 8) and 0xFF)
        track.write(tempo and 0xFF)
        var previous = 0L
        for (event in events) {
            val delta = (event.tick - previous).toInt()
            for (b in varLength(delta)) track.write(b)
            for (b in event.bytes) track.write(b)
            previous = event.tick
        }
        track.write(0x00)
        track.write(0xFF)
        track.write(0x2F)
        track.write(0x00)

        val trackBytes = track.toByteArray()
        val out = ByteArrayOutputStream(22 + trackBytes.size)
        out.write(byteArrayOf(0x4D, 0x54, 0x68, 0x64, 0, 0, 0, 6, 0, 0, 0, 1, ((PPQ shr 8) and 0xFF).toByte(), (PPQ and 0xFF).toByte()))
        val length = trackBytes.size
        out.write(byteArrayOf(0x4D, 0x54, 0x72, 0x6B, ((length shr 24) and 0xFF).toByte(), ((length shr 16) and 0xFF).toByte(), ((length shr 8) and 0xFF).toByte(), (length and 0xFF).toByte()))
        out.write(trackBytes)
        return out.toByteArray()
    }
}
