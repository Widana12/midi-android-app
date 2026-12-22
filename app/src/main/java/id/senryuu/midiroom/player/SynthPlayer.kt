package id.senryuu.midiroom.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Arrays
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class PlayerUiState(
    val itemId: String? = null,
    val title: String = "",
    val composer: String = "",
    val loading: Boolean = false,
    val ready: Boolean = false,
    val playing: Boolean = false,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val error: String? = null,
)

// Small streaming synthesizer: renders parsed MIDI notes into 16-bit PCM on an
// AudioTrack, mixing a soft saw-ish tone (fundamental + 2nd harmonic) per note.
class SynthPlayer {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    @Volatile private var paused = false
    @Volatile private var stopRequested = false
    private var track: AudioTrack? = null
    private var worker: Thread? = null

    private class ActiveNote(val note: ParsedNote, val freq: Double) {
        var phase = 0.0
    }

    fun setLoading(itemId: String, title: String, composer: String) {
        stopInternal(updateState = false)
        _state.value = PlayerUiState(itemId = itemId, title = title, composer = composer, loading = true)
    }

    fun setError(itemId: String?, title: String, composer: String, message: String) {
        stopInternal(updateState = false)
        _state.value = PlayerUiState(itemId = itemId, title = title, composer = composer, error = message)
    }

    fun dismissError() {
        val cur = _state.value
        if (cur.error != null) _state.value = PlayerUiState()
    }

    fun loadAndPlay(itemId: String, title: String, composer: String, bytes: ByteArray) {
        val parsed = try {
            MidiParser.parse(bytes)
        } catch (e: Exception) {
            setError(itemId, title, composer, "Can't play this MIDI: ${e.message ?: "invalid file"}")
            return
        }
        stopInternal(updateState = false)

        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferBytes = max(minBuffer * 2, CHUNK_FRAMES * 2 * 4)
        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            setError(itemId, title, composer, "Audio engine unavailable: ${e.message}")
            return
        }

        paused = false
        stopRequested = false
        track = audioTrack
        _state.value = PlayerUiState(
            itemId = itemId,
            title = title,
            composer = composer,
            ready = true,
            playing = true,
            positionSec = 0.0,
            durationSec = parsed.durationSec,
        )
        val thread = Thread({ renderLoop(audioTrack, parsed, itemId) }, "MidiSynth")
        worker = thread
        thread.start()
    }

    private fun renderLoop(audioTrack: AudioTrack, parsed: ParsedMidi, itemId: String) {
        val notes = parsed.notes
        val active = ArrayList<ActiveNote>()
        val mix = FloatArray(CHUNK_FRAMES)
        val pcm = ShortArray(CHUNK_FRAMES)
        var nextIndex = 0
        var frame = 0L
        val totalFrames = (parsed.durationSec * SAMPLE_RATE).toLong()
        var lastReport = -1L
        var completed = false
        try {
            audioTrack.play()
            while (!stopRequested) {
                if (paused) {
                    Thread.sleep(15)
                    continue
                }
                val t0 = frame.toDouble() / SAMPLE_RATE
                val t1 = (frame + CHUNK_FRAMES).toDouble() / SAMPLE_RATE
                while (nextIndex < notes.size && notes[nextIndex].startSec <= t1) {
                    val n = notes[nextIndex++]
                    active.add(ActiveNote(n, midiToFrequency(n.midi)))
                }
                active.removeAll { it.note.endSec <= t0 }
                Arrays.fill(mix, 0f)
                for (a in active) {
                    val n = a.note
                    val dur = n.endSec - n.startSec
                    val inc = 2.0 * PI * a.freq / SAMPLE_RATE
                    var phase = a.phase
                    val vel = n.velocity * 0.17
                    val decayRate = 2.4 / max(0.3, dur)
                    for (i in 0 until CHUNK_FRAMES) {
                        val tt = t0 + i.toDouble() / SAMPLE_RATE
                        if (tt < n.startSec) continue
                        val local = tt - n.startSec
                        if (local > dur) break
                        val attack = min(1.0, local / 0.006)
                        val release = min(1.0, (dur - local) / 0.04)
                        val amp = vel * attack * exp(-local * decayRate) * release
                        mix[i] = mix[i] + ((sin(phase) + 0.32 * sin(2.0 * phase)) * amp).toFloat()
                        phase += inc
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                    }
                    a.phase = phase
                }
                for (i in 0 until CHUNK_FRAMES) {
                    pcm[i] = (mix[i] * 26000.0).toInt().coerceIn(-32000, 32000).toShort()
                }
                val written = audioTrack.write(pcm, 0, CHUNK_FRAMES)
                if (written < 0) break
                frame += written
                if (frame >= totalFrames) {
                    completed = true
                    break
                }
                val report = frame / (SAMPLE_RATE / 15)
                if (report != lastReport) {
                    lastReport = report
                    val cur = _state.value
                    if (cur.itemId == itemId && cur.ready) {
                        _state.value = cur.copy(positionSec = frame.toDouble() / SAMPLE_RATE)
                    }
                }
            }
            if (completed && !stopRequested) {
                val cur = _state.value
                if (cur.itemId == itemId) {
                    _state.value = cur.copy(ready = false, playing = false, positionSec = cur.durationSec)
                }
            }
        } catch (e: Exception) {
            if (!stopRequested) {
                val cur = _state.value
                setError(cur.itemId, cur.title, cur.composer, "Playback error: ${e.message}")
            }
        } finally {
            try { audioTrack.stop() } catch (_: Exception) {}
            try { audioTrack.release() } catch (_: Exception) {}
            if (track === audioTrack) track = null
        }
    }

    fun toggle() {
        val cur = _state.value
        if (!cur.ready) return
        val t = track ?: return
        if (cur.playing) {
            paused = true
            try { t.pause() } catch (_: Exception) {}
            _state.value = cur.copy(playing = false)
        } else {
            paused = false
            try { t.play() } catch (_: Exception) {}
            _state.value = cur.copy(playing = true)
        }
    }

    fun stop() = stopInternal(updateState = true)

    fun release() = stopInternal(updateState = false)

    private fun stopInternal(updateState: Boolean) {
        stopRequested = true
        paused = false
        val t = track
        track = null
        val w = worker
        worker = null
        if (t != null) {
            try { t.pause() } catch (_: Exception) {}
            try { t.flush() } catch (_: Exception) {}
            try { t.stop() } catch (_: Exception) {}
        }
        if (w != null && w !== Thread.currentThread()) {
            try { w.join(700) } catch (_: InterruptedException) {}
        }
        if (t != null) {
            try { t.release() } catch (_: Exception) {}
        }
        if (updateState) _state.value = PlayerUiState()
    }

    companion object {
        private const val SAMPLE_RATE = 22050
        private const val CHUNK_FRAMES = 1024
    }
}
