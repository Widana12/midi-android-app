package id.senryuu.midiroom.player

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class ParsedNote(
    val startSec: Double,
    val endSec: Double,
    val midi: Int,
    val velocity: Double,
)

data class ParsedMidi(
    val notes: List<ParsedNote>,
    val durationSec: Double,
)

// Minimal Standard MIDI File (type 0/1) reader: extracts note on/off pairs with
// a tempo map so the synth can schedule them in real time.
object MidiParser {
    private const val MAX_NOTES = 200_000

    private class TempoEvent(val tick: Long, val usPerQuarter: Long)

    private class PendingNote(val startTick: Long, val velocity: Double, val midi: Int)

    private class RawNote(
        val startTick: Long,
        val endTick: Long,
        val midi: Int,
        val velocity: Double,
    )

    fun parse(bytes: ByteArray): ParsedMidi {
        val reader = ByteReader(bytes)
        if (reader.readAscii(4) != "MThd") throw IllegalArgumentException("Not a MIDI file")
        val headerLen = reader.readInt()
        val format = reader.readShort()
        val trackCount = reader.readShort()
        val division = reader.readShort()
        if (headerLen > 6) reader.skip(headerLen - 6)
        if (format > 1) throw IllegalArgumentException("Unsupported MIDI format $format")
        if (division <= 0) throw IllegalArgumentException("Unsupported MIDI timing")

        val ticksPerQuarter = division.toDouble()
        val tempos = ArrayList<TempoEvent>()
        tempos.add(TempoEvent(0, 500_000))
        val rawNotes = ArrayList<RawNote>()
        var maxTick = 0L

        var trackIndex = 0
        while (trackIndex < trackCount && !reader.exhausted) {
            trackIndex++
            val chunkType = reader.readAscii(4)
            val chunkLen = reader.readInt()
            if (chunkType != "MTrk") {
                reader.skip(chunkLen)
                continue
            }
            val trackEnd = min(reader.position + chunkLen, bytes.size)
            var tick = 0L
            var runningStatus = 0
            val open = HashMap<Int, ArrayDeque<PendingNote>>()

            while (reader.position < trackEnd) {
                tick += reader.readVarLen()
                var status = reader.readByte()
                if (status < 0x80) {
                    // Running status: the byte is actually the first data byte.
                    reader.position -= 1
                    status = runningStatus
                }
                if (status in 0x80..0xEF) {
                    runningStatus = status
                    val type = status and 0xF0
                    val channel = status and 0x0F
                    when (type) {
                        0x80, 0x90 -> {
                            val note = reader.readByte()
                            val vel = reader.readByte()
                            val key = (channel shl 8) or note
                            val isOn = type == 0x90 && vel > 0
                            if (isOn) {
                                open.getOrPut(key) { ArrayDeque() }.addLast(PendingNote(tick, vel / 127.0, note))
                            } else {
                                val started = open[key]?.removeFirstOrNull()
                                if (started != null && rawNotes.size < MAX_NOTES) {
                                    rawNotes.add(RawNote(started.startTick, max(tick, started.startTick + 1), note, started.velocity))
                                }
                            }
                        }
                        0xA0, 0xB0, 0xE0 -> reader.skip(2)
                        0xC0, 0xD0 -> reader.skip(1)
                    }
                } else if (status == 0xFF) {
                    val metaType = reader.readByte()
                    val len = reader.readVarLen().toInt()
                    if (metaType == 0x51 && len == 3) {
                        val us = (reader.readByte().toLong() shl 16) or
                            (reader.readByte().toLong() shl 8) or
                            reader.readByte().toLong()
                        if (us > 0) tempos.add(TempoEvent(tick, us))
                    } else {
                        reader.skip(len)
                        if (metaType == 0x2F) break
                    }
                } else if (status == 0xF0 || status == 0xF7) {
                    reader.skip(reader.readVarLen().toInt())
                } else {
                    // System common messages should not appear in SMF; stop reading this track.
                    break
                }
            }
            // Close any hanging note at the end of the track.
            val endTick = tick
            for (queue in open.values) {
                while (queue.isNotEmpty()) {
                    val started = queue.removeFirst()
                    if (rawNotes.size < MAX_NOTES) {
                        rawNotes.add(RawNote(started.startTick, max(endTick, started.startTick + 1), started.midi, started.velocity))
                    }
                }
            }
            maxTick = max(maxTick, tick)
            reader.position = trackEnd
        }

        tempos.sortBy { it.tick }
        // Merge tempo entries at the same tick, keeping the last one.
        val timeline = ArrayList<TempoEvent>()
        for (t in tempos) {
            if (timeline.isNotEmpty() && timeline.last().tick == t.tick) {
                timeline[timeline.size - 1] = t
            } else {
                timeline.add(t)
            }
        }
        val ticks = LongArray(timeline.size) { timeline[it].tick }
        val temposUs = LongArray(timeline.size) { timeline[it].usPerQuarter }
        val secAt = DoubleArray(timeline.size)
        for (i in 1 until timeline.size) {
            secAt[i] = secAt[i - 1] + (ticks[i] - ticks[i - 1]) / ticksPerQuarter * (temposUs[i - 1] / 1_000_000.0)
        }

        fun tickToSec(target: Long): Double {
            var lo = 0
            var hi = ticks.size - 1
            var idx = 0
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (ticks[mid] <= target) {
                    idx = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return secAt[idx] + (target - ticks[idx]) / ticksPerQuarter * (temposUs[idx] / 1_000_000.0)
        }

        val notes = ArrayList<ParsedNote>(rawNotes.size)
        for (n in rawNotes) {
            val start = tickToSec(n.startTick)
            val end = tickToSec(n.endTick)
            if (end - start < 0.02) continue
            notes.add(ParsedNote(start, end, n.midi, n.velocity))
        }
        notes.sortBy { it.startSec }
        if (notes.isEmpty()) throw IllegalArgumentException("No playable notes found")
        val lastNoteEnd = notes.maxOf { it.endSec }
        val duration = max(lastNoteEnd, tickToSec(maxTick))
        return ParsedMidi(notes, duration + 0.3)
    }

    private class ByteReader(private val data: ByteArray) {
        var position = 0

        val exhausted: Boolean get() = position >= data.size

        fun readByte(): Int {
            if (position >= data.size) throw IllegalArgumentException("Unexpected end of MIDI file")
            return data[position++].toInt() and 0xFF
        }

        fun readShort(): Int = (readByte() shl 8) or readByte()

        fun readInt(): Int = (readByte() shl 24) or (readByte() shl 16) or (readByte() shl 8) or readByte()

        fun readAscii(n: Int): String {
            val sb = StringBuilder(n)
            for (i in 0 until n) sb.append(readByte().toChar())
            return sb.toString()
        }

        fun readVarLen(): Long {
            var value = 0L
            repeat(4) {
                val b = readByte()
                value = (value shl 7) or (b and 0x7F).toLong()
                if (b and 0x80 == 0) return value
            }
            return value
        }

        fun skip(n: Int) {
            position = min(data.size, position + n)
        }
    }
}

fun midiToFrequency(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)
