package com.example.trailmix.playback

import android.media.audiofx.Equalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlin.math.pow

/** One equalizer band, for drawing its slider. */
data class EqBand(val index: Int, val centerHz: Int)

/**
 * Wraps Android's built-in equalizer on the player's audio session.
 * Devices without one (or that refuse it) simply report [available] false.
 */
class EqualizerControl {

    private var equalizer: Equalizer? = null

    var available by mutableStateOf(false)
        private set

    var bands by mutableStateOf<List<EqBand>>(emptyList())
        private set

    var presets by mutableStateOf<List<String>>(emptyList())
        private set

    /** Band level range in millibels. */
    var levelRange by mutableStateOf(-1500..1500)
        private set

    fun attach(audioSessionId: Int) {
        release()
        equalizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        val eq = equalizer
        available = eq != null
        if (eq == null) return

        runCatching {
            val range = eq.bandLevelRange
            levelRange = range[0].toInt()..range[1].toInt()
            bands = (0 until eq.numberOfBands).map { i ->
                EqBand(i, eq.getCenterFreq(i.toShort()) / 1000)
            }
            presets = (0 until eq.numberOfPresets).map { i ->
                eq.getPresetName(i.toShort())
            }
        }.onFailure { available = false }
    }

    /** Turns the equalizer on with a preset, or custom [levels] when preset is -1. */
    fun apply(enabled: Boolean, preset: Int, levels: List<Int>) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = enabled
            if (!enabled) return
            if (preset in presets.indices) {
                eq.usePreset(preset.toShort())
            } else {
                bands.forEach { band ->
                    val level = levels.getOrNull(band.index) ?: 0
                    eq.setBandLevel(
                        band.index.toShort(),
                        level.coerceIn(levelRange).toShort()
                    )
                }
            }
        }
    }

    /** Current level of every band in millibels (after a preset, its levels). */
    fun currentLevels(): List<Int> {
        val eq = equalizer ?: return emptyList()
        return runCatching {
            bands.map { eq.getBandLevel(it.index.toShort()).toInt() }
        }.getOrDefault(emptyList())
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
    }
}

/**
 * ReplayGain track gain from the file's tags, as a volume multiplier.
 * Only lowers loud songs: the player's volume can't go above 1.
 * Returns 1 when the song has no ReplayGain tags.
 */
internal fun replayGainVolume(tracks: Tracks): Float {
    val gainDb = tracks.groups.asSequence()
        .flatMap { group -> (0 until group.length).asSequence().map { group.getTrackFormat(it) } }
        .mapNotNull { it.metadata }
        .flatMap { it.entries() }
        .mapNotNull(::trackGainOf)
        .firstOrNull()
        ?: return 1f

    return 10.0.pow(gainDb / 20.0).toFloat().coerceIn(0.05f, 1f)
}

private fun Metadata.entries(): Sequence<Metadata.Entry> =
    (0 until length()).asSequence().map { get(it) }

private const val TRACK_GAIN = "REPLAYGAIN_TRACK_GAIN"

/** "-6.48 dB" -> -6.48 */
private fun trackGainOf(entry: Metadata.Entry): Double? {
    val raw = when (entry) {
        is TextInformationFrame ->
            if (entry.description.equals(TRACK_GAIN, ignoreCase = true)) entry.values.firstOrNull() else null
        is VorbisComment ->
            if (entry.key.equals(TRACK_GAIN, ignoreCase = true)) entry.value else null
        else -> null
    } ?: return null

    return raw.trim().split(" ").firstOrNull()?.toDoubleOrNull()
}
