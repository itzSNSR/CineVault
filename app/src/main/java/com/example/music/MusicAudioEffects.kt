package com.example.music

import com.example.data.model.BassMode
import com.example.data.model.EnhancementMode
import com.example.data.model.MusicStreamQuality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.ln

data class EqPreset(val name: String, val gainsDb: List<Float>)

/**
 * Shared single source of truth for the six-band EQ curve frequencies, factory
 * presets, and audio effect processing (Issue 30).
 *
 * Main graph, miniature preview cards, and real in-pipeline PCM processing ALL
 * read from these exact six gain values: 62 Hz, 250 Hz, 1 kHz, 4 kHz, 8 kHz, 16 kHz.
 */
object EqPresets {
    val bandFrequenciesHz = listOf(62, 250, 1000, 4000, 8000, 16000)
    val bandLabels = listOf("62", "250", "1k", "4k", "8k", "16k")

    val popular: List<EqPreset> = listOf(
        EqPreset("V", listOf(5f, 2f, -3f, -1f, 3f, 5f)),
        EqPreset("U", listOf(4f, 1f, -2f, -2f, 1f, 4f)),
        EqPreset("W", listOf(4f, -2f, 3f, -2f, 1f, 4f)),
        EqPreset("Warm", listOf(3f, 2f, 1f, 0f, -1f, -2f)),
        EqPreset("Bright", listOf(-2f, -1f, 0f, 2f, 3f, 4f)),
        EqPreset("Balanced", listOf(1f, 0f, 1f, 1f, 0f, 1f))
    )

    val legacy: List<EqPreset> = listOf(
        EqPreset("Jazz", listOf(3f, 1f, -1f, 2f, 3f, 2f)),
        EqPreset("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Rock", listOf(4f, 2f, -1f, 2f, 3f, 4f)),
        EqPreset("Pop", listOf(-1f, 1f, 3f, 2f, 0f, -1f)),
        EqPreset("Classical", listOf(3f, 1f, 0f, 0f, 2f, 3f)),
        EqPreset("EDM", listOf(5f, 3f, -1f, 1f, 3f, 4f)),
        EqPreset("Hip-Hop", listOf(5f, 3f, 0f, 1f, 2f, 1f)),
        EqPreset("Acoustic", listOf(1f, 1f, 2f, 2f, 1f, 0f)),
        EqPreset("Vocal", listOf(-2f, -1f, 3f, 3f, 1f, 0f))
    )

    fun isFactory(name: String): Boolean =
        popular.any { it.name.equals(name, true) } || legacy.any { it.name.equals(name, true) }
}

/**
 * Authoritative CineMusic DSP coordinator.
 *
 * Drives our true in-pipeline 6-band trapezoidal SVF [MusicEqualizerProcessor] and
 * [MusicSpatialProcessor] across EVERY active music playback deck (primary + crossfade
 * standby), completely bypassing flaky OEM 5-band platform Equalizer / Virtualizer chains.
 * Never modifies Cinema/Movie 5.1 audio.
 */
object MusicAudioEffects {
    private val registeredEq = mutableListOf<MusicEqualizerProcessor>()
    private val registeredSpatial = mutableListOf<MusicSpatialProcessor>()

    @Volatile
    private var lastBitrateKbps: Int = 0

    @Volatile
    private var lastRequestedHigh: Boolean = false

    // Software PCM DSP is always available on every Android device for 16-bit PCM music.
    private val _eqSupported = MutableStateFlow(true)
    val eqSupported: StateFlow<Boolean> = _eqSupported.asStateFlow()

    private val _surroundSupported = MutableStateFlow(true)
    val surroundSupported: StateFlow<Boolean> = _surroundSupported.asStateFlow()

    private val _hardwareBandCount = MutableStateFlow(6)
    val hardwareBandCount: StateFlow<Int> = _hardwareBandCount.asStateFlow()

    private val _enhancementActive = MutableStateFlow(false)
    val enhancementActive: StateFlow<Boolean> = _enhancementActive.asStateFlow()

    @Synchronized
    fun registerDeckProcessors(eq: MusicEqualizerProcessor, spatial: MusicSpatialProcessor) {
        if (eq !in registeredEq) registeredEq.add(eq)
        if (spatial !in registeredSpatial) registeredSpatial.add(spatial)
        applyAll(lastBitrateKbps, lastRequestedHigh)
    }

    @Synchronized
    fun unregisterAll() {
        registeredEq.clear()
        registeredSpatial.clear()
    }

    fun attachToSession(sessionId: Int, currentBitrateKbps: Int = lastBitrateKbps, requestedHigh: Boolean = lastRequestedHigh) {
        lastBitrateKbps = currentBitrateKbps
        lastRequestedHigh = requestedHigh
        applyAll(currentBitrateKbps, requestedHigh)
    }

    /** Convenience overload preserving active playback bitrate & AUTO enhancement state (Issue 30). */
    fun applyCurrent() {
        val activeBitrate = runCatching { MusicPlayerController.activeBitrateKbps.value }.getOrDefault(lastBitrateKbps)
        val reqHigh = MusicPreferences.streamingQuality in setOf(MusicStreamQuality.AUTO, MusicStreamQuality.HIGH)
        applyAll(currentBitrateKbps = activeBitrate, requestedHigh = reqHigh)
    }

    /**
     * Pushes the authoritative 6-band EQ profile, independent Extra Bass, Enhancement,
     * and virtual Surround intensity atomically to all active music decks.
     */
    @Synchronized
    fun applyAll(currentBitrateKbps: Int = lastBitrateKbps, requestedHigh: Boolean = lastRequestedHigh) {
        lastBitrateKbps = currentBitrateKbps
        lastRequestedHigh = requestedHigh

        val isSpeech = runCatching { MusicPlayerController.currentTrack.value?.isPodcast == true }.getOrDefault(false)
        val shouldEnhance = !isSpeech && when (MusicPreferences.enhancementMode) {
            EnhancementMode.OFF -> false
            EnhancementMode.ALWAYS -> true
            EnhancementMode.AUTO -> requestedHigh && currentBitrateKbps in 1..192
        }
        _enhancementActive.value = shouldEnhance

        val eqOn = !isSpeech && MusicPreferences.eqEnabled
        val gains = MusicPreferences.eqGainsDb.take(6).toList()
        val bassMode = if (isSpeech) BassMode.NATURAL_BALANCE else MusicPreferences.bassMode
        val bassStrength = MusicPreferences.bassStrength.coerceIn(0f, 1f)
        val surroundOn = !isSpeech && MusicPreferences.surroundEnabled
        val surroundStrength = MusicPreferences.surroundStrength.coerceIn(0f, 1f)

        registeredEq.forEach { proc ->
            proc.setTuning(
                eqEnabled = eqOn,
                userGainsDb = gains,
                bassMode = bassMode,
                bassStrength = bassStrength,
                enhanceActive = shouldEnhance
            )
        }
        registeredSpatial.forEach { proc ->
            proc.enabled = surroundOn
            proc.intensity = surroundStrength
        }
    }

    /** Logarithmic frequency interpolation across the 6 canonical anchors (62..16000 Hz). */
    fun interpolateGainDb(freqHz: Int, gains: List<Float>): Float {
        if (gains.size != 6) return 0f
        val anchors = EqPresets.bandFrequenciesHz
        if (freqHz <= anchors.first()) return gains.first()
        if (freqHz >= anchors.last()) return gains.last()
        val targetLog = ln(freqHz.toDouble())
        for (i in 0 until anchors.lastIndex) {
            val f0 = anchors[i]
            val f1 = anchors[i + 1]
            if (freqHz in f0..f1) {
                val l0 = ln(f0.toDouble())
                val l1 = ln(f1.toDouble())
                val t = ((targetLog - l0) / (l1 - l0).coerceAtLeast(1e-6)).toFloat()
                return gains[i] + (gains[i + 1] - gains[i]) * t
            }
        }
        return gains.minByOrNull { abs(it) } ?: 0f
    }

    fun release() {
        unregisterAll()
    }
}
