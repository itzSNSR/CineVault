package com.example.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.data.model.BassMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Peak catcher adapted from the user's BitChord `PeakLimiter`.
 * Prevents digital clipping from EQ boosts, Extra Bass, Enhancement, or Spatial widening
 * without pulling down quiet mixes unnecessarily. Audio thread only.
 */
class MusicPeakLimiter {
    private var releaseCoef = 1f
    private var reduction = 1f

    fun configure(sampleRate: Int) {
        releaseCoef = if (sampleRate <= 0) 1f
        else (1.0 - exp(-1.0 / (RELEASE_SECONDS * sampleRate))).toFloat()
        reduction = 1f
    }

    fun reset() {
        reduction = 1f
    }

    fun gainFor(peak: Float): Float {
        val wanted = if (peak > CEILING) CEILING / peak else 1f
        reduction = if (wanted < reduction) wanted else reduction + (wanted - reduction) * releaseCoef
        return reduction
    }

    companion object {
        const val CEILING = 0.985f
        private const val RELEASE_SECONDS = 0.1
    }
}

enum class MusicFilterKind { BELL, LOW_SHELF, HIGH_SHELF }

data class MusicFilterSlot(val kind: MusicFilterKind, val frequencyHz: Float)

/**
 * Canonical 6-band CineMusic EQ curve + independent Extra Bass & Enhancement slots.
 *
 * All six user bands keep their exact frequencies:
 *   62 Hz (LOW_SHELF), 250 Hz (BELL), 1 kHz (BELL), 4 kHz (BELL), 8 kHz (BELL), 16 kHz (HIGH_SHELF).
 * Extra Bass and Enhancement run on separate dedicated slots so changing EQ never alters them,
 * and turning EQ off bypasses only the six user bands while retaining Extra Bass / Enhancement.
 */
object MusicEqLayout {
    val BAND_FREQUENCIES_HZ = floatArrayOf(62f, 250f, 1000f, 4000f, 8000f, 16000f)
    const val BAND_COUNT = 6
    const val BAND_RANGE_DB = 6f
    const val BELL_Q = 1.15f
    const val SHELF_Q = 0.707f

    // Dedicated slots for independent bass & enhancement shaping (never overwrite user EQ bands).
    const val SLOT_BASS_LOW = 6
    const val SLOT_BASS_MID = 7
    const val SLOT_ENHANCE_LOW = 8
    const val SLOT_ENHANCE_HIGH = 9
    const val TOTAL_SLOTS = 10

    val slots: List<MusicFilterSlot> = listOf(
        MusicFilterSlot(MusicFilterKind.LOW_SHELF, 62f),
        MusicFilterSlot(MusicFilterKind.BELL, 250f),
        MusicFilterSlot(MusicFilterKind.BELL, 1000f),
        MusicFilterSlot(MusicFilterKind.BELL, 4000f),
        MusicFilterSlot(MusicFilterKind.BELL, 8000f),
        MusicFilterSlot(MusicFilterKind.HIGH_SHELF, 16000f),
        MusicFilterSlot(MusicFilterKind.LOW_SHELF, 110f),
        MusicFilterSlot(MusicFilterKind.BELL, 2200f),
        MusicFilterSlot(MusicFilterKind.LOW_SHELF, 100f),
        MusicFilterSlot(MusicFilterKind.HIGH_SHELF, 7500f)
    )

    fun buildTargetGains(
        eqEnabled: Boolean,
        userGainsDb: List<Float>,
        bassMode: BassMode,
        bassStrength: Float,
        enhanceActive: Boolean
    ): Pair<FloatArray, Float> {
        val gains = FloatArray(TOTAL_SLOTS)
        if (eqEnabled) {
            for (i in 0 until BAND_COUNT) {
                gains[i] = userGainsDb.getOrElse(i) { 0f }.coerceIn(-BAND_RANGE_DB, BAND_RANGE_DB)
            }
        }
        val b = bassStrength.coerceIn(0f, 1f)
        when (bassMode) {
            BassMode.NATURAL_BALANCE -> Unit
            BassMode.CLEAR_VOCALS -> {
                gains[SLOT_BASS_LOW] = -2.0f * b
                gains[SLOT_BASS_MID] = 2.5f * b
            }
            BassMode.CLEAR_BASS -> {
                gains[SLOT_BASS_LOW] = 3.2f * b
            }
            BassMode.BASS_BOOST -> {
                gains[SLOT_BASS_LOW] = 5.0f * b
            }
        }
        if (enhanceActive) {
            gains[SLOT_ENHANCE_LOW] = 1.0f
            gains[SLOT_ENHANCE_HIGH] = 1.6f
        }
        val preampDb = computePreampDb(gains)
        return gains to preampDb
    }

    /** Half of peak summed response across 20 Hz..20 kHz, capped cleanly against overs. */
    fun computePreampDb(gainsDb: FloatArray): Float {
        var peak = 0f
        val points = 64
        for (p in 0 until points) {
            val hz = (20.0 * 1000.0.pow(p.toDouble() / (points - 1))).toFloat()
            var sum = 0f
            for (slot in 0 until TOTAL_SLOTS) {
                val g = gainsDb[slot]
                if (abs(g) < 0.01f) continue
                val q = when (slots[slot].kind) {
                    MusicFilterKind.BELL -> BELL_Q
                    else -> SHELF_Q
                }
                sum += sectionGainDb(slots[slot], g, q, hz)
            }
            if (sum > peak) peak = sum
        }
        return -peak * 0.5f
    }

    private fun sectionGainDb(slot: MusicFilterSlot, gainDb: Float, q: Float, hz: Float): Float {
        val a = 10.0.pow(gainDb / 40.0)
        val a2 = a * a
        val x = (hz / slot.frequencyHz).toDouble()
        val x2 = x * x
        val qq = (q * q).toDouble()
        val magnitude = when (slot.kind) {
            MusicFilterKind.BELL -> {
                val flat = (1 - x2) * (1 - x2)
                sqrt((flat + x2 * a2 / qq) / (flat + x2 / (a2 * qq)))
            }
            MusicFilterKind.LOW_SHELF -> {
                val common = x2 * a / qq
                a * sqrt(((a - x2) * (a - x2) + common) / ((1 - a * x2) * (1 - a * x2) + common))
            }
            MusicFilterKind.HIGH_SHELF -> {
                val common = x2 * a / qq
                a * sqrt(((1 - a * x2) * (1 - a * x2) + common) / ((a - x2) * (a - x2) + common))
            }
        }
        return (20.0 * log10(magnitude)).toFloat()
    }
}

/**
 * True in-pipeline 6-band trapezoidal SVF equalizer + Extra Bass + Enhancement processor.
 *
 * Adapted from the user's BitChord `EqualizerProcessor` so all six logical bands operate
 * independently at their exact center frequencies on every Android device (never collapsed
 * onto a 5-band OEM hardware Equalizer or swallowed by vendor audio chains).
 */
@UnstableApi
class MusicEqualizerProcessor : BaseAudioProcessor() {
    private class Tuning(val gainsDb: FloatArray, val preampDb: Float) {
        companion object {
            val FLAT = Tuning(FloatArray(MusicEqLayout.TOTAL_SLOTS), 0f)
        }
    }

    @Volatile
    private var target: Tuning = Tuning.FLAT

    private var channelCount = 0
    private var sampleRate = 0

    private val currentGainDb = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private var currentPreampDb = 0f

    private val coeffA1 = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private val coeffA2 = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private val coeffA3 = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private val mixInput = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private val mixBand = FloatArray(MusicEqLayout.TOTAL_SLOTS)
    private val mixLow = FloatArray(MusicEqLayout.TOTAL_SLOTS)

    private val activeSlots = IntArray(MusicEqLayout.TOTAL_SLOTS)
    private val running = BooleanArray(MusicEqLayout.TOTAL_SLOTS)

    private var state = FloatArray(0)
    private var frame = FloatArray(0)
    private val limiter = MusicPeakLimiter()

    fun setTuning(
        eqEnabled: Boolean,
        userGainsDb: List<Float>,
        bassMode: BassMode,
        bassStrength: Float,
        enhanceActive: Boolean
    ) {
        val (gains, preamp) = MusicEqLayout.buildTargetGains(
            eqEnabled = eqEnabled,
            userGainsDb = userGainsDb,
            bassMode = bassMode,
            bassStrength = bassStrength,
            enhanceActive = enhanceActive
        )
        target = if (gains.all { abs(it) < SETTLED_DB } && abs(preamp) < SETTLED_DB) {
            Tuning.FLAT
        } else {
            Tuning(gains, preamp)
        }
    }

    fun currentTargetGainsCopy(): FloatArray = target.gainsDb.copyOf()

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount < 1) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        val reqState = channelCount * MusicEqLayout.TOTAL_SLOTS * 2
        if (state.size != reqState) state = FloatArray(reqState)
        if (frame.size != channelCount) frame = FloatArray(channelCount)
        running.fill(false)
        limiter.configure(sampleRate)
        snapToTarget()
        return inputAudioFormat
    }

    override fun onFlush() {
        state.fill(0f)
        running.fill(false)
        limiter.reset()
        snapToTarget()
    }

    override fun onReset() {
        state = FloatArray(0)
        frame = FloatArray(0)
        running.fill(false)
        limiter.reset()
        channelCount = 0
        sampleRate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerFrame = 2 * channelCount
        if (bytesPerFrame == 0) return
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * bytesPerFrame)

        val t = target
        if (isFlat(t) && isSettled(t)) {
            limiter.reset()
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val invScale = 1f / 32768f
        var remaining = frameCount
        while (remaining > 0) {
            val sub = min(remaining, GLIDE_FRAMES)
            glideTowards(t)
            val active = prepareSections()
            val preamp = 10f.pow(currentPreampDb / 20f)

            repeat(sub) {
                var peak = 0f
                for (ch in 0 until channelCount) {
                    var s = inputBuffer.short.toFloat() * invScale
                    for (idx in 0 until active) {
                        s = processSection(activeSlots[idx], ch, s)
                    }
                    s *= preamp
                    frame[ch] = s
                    val mag = abs(s)
                    if (mag > peak) peak = mag
                }
                val gain = limiter.gainFor(peak)
                for (ch in 0 until channelCount) {
                    outputBuffer.putShort(clamp16(frame[ch] * gain))
                }
            }
            flushDenormals(active)
            remaining -= sub
        }
        outputBuffer.flip()
    }

    private fun snapToTarget() {
        val t = target
        t.gainsDb.copyInto(currentGainDb)
        currentPreampDb = t.preampDb
    }

    private fun glideTowards(t: Tuning) {
        for (slot in 0 until MusicEqLayout.TOTAL_SLOTS) {
            currentGainDb[slot] += (t.gainsDb[slot] - currentGainDb[slot]) * GLIDE_RATE
        }
        currentPreampDb += (t.preampDb - currentPreampDb) * GLIDE_RATE
    }

    private fun isFlat(t: Tuning): Boolean =
        abs(t.preampDb) < SETTLED_DB && t.gainsDb.all { abs(it) < SETTLED_DB }

    private fun isSettled(t: Tuning): Boolean {
        if (abs(currentPreampDb - t.preampDb) >= SETTLED_DB) return false
        for (slot in 0 until MusicEqLayout.TOTAL_SLOTS) {
            if (abs(currentGainDb[slot] - t.gainsDb[slot]) >= SETTLED_DB) return false
        }
        return true
    }

    private fun prepareSections(): Int {
        var active = 0
        for (slot in 0 until MusicEqLayout.TOTAL_SLOTS) {
            if (abs(currentGainDb[slot]) >= SETTLED_DB) {
                updateCoefficients(slot)
                activeSlots[active++] = slot
                running[slot] = true
            } else if (running[slot]) {
                clearState(slot)
                running[slot] = false
            }
        }
        return active
    }

    private fun updateCoefficients(slot: Int) {
        if (sampleRate <= 0) return
        val spec = MusicEqLayout.slots[slot]
        val a = 10f.pow(currentGainDb[slot] / 40f)
        val q = if (spec.kind == MusicFilterKind.BELL) MusicEqLayout.BELL_Q else MusicEqLayout.SHELF_Q
        val hz = spec.frequencyHz.coerceIn(10f, sampleRate * 0.45f)
        val base = tan(Math.PI * hz / sampleRate).toFloat()
        val g: Float
        val k: Float
        when (spec.kind) {
            MusicFilterKind.BELL -> {
                g = base
                k = 1f / (q * a)
                mixInput[slot] = 1f
                mixBand[slot] = k * (a * a - 1f)
                mixLow[slot] = 0f
            }
            MusicFilterKind.LOW_SHELF -> {
                g = base / sqrt(a)
                k = 1f / q
                mixInput[slot] = 1f
                mixBand[slot] = k * (a - 1f)
                mixLow[slot] = a * a - 1f
            }
            MusicFilterKind.HIGH_SHELF -> {
                g = base * sqrt(a)
                k = 1f / q
                mixInput[slot] = a * a
                mixBand[slot] = k * (1f - a) * a
                mixLow[slot] = 1f - a * a
            }
        }
        val d = 1f / (1f + g * (g + k))
        coeffA1[slot] = d
        coeffA2[slot] = g * d
        coeffA3[slot] = g * (g * d)
    }

    private fun processSection(slot: Int, channel: Int, input: Float): Float {
        val i = (channel * MusicEqLayout.TOTAL_SLOTS + slot) * 2
        val ic1 = state[i]
        val ic2 = state[i + 1]
        val v3 = input - ic2
        val v1 = coeffA1[slot] * ic1 + coeffA2[slot] * v3
        val v2 = ic2 + coeffA2[slot] * ic1 + coeffA3[slot] * v3
        state[i] = 2f * v1 - ic1
        state[i + 1] = 2f * v2 - ic2
        return mixInput[slot] * input + mixBand[slot] * v1 + mixLow[slot] * v2
    }

    private fun clearState(slot: Int) {
        for (ch in 0 until channelCount) {
            val i = (ch * MusicEqLayout.TOTAL_SLOTS + slot) * 2
            state[i] = 0f
            state[i + 1] = 0f
        }
    }

    private fun flushDenormals(active: Int) {
        for (idx in 0 until active) {
            val slot = activeSlots[idx]
            for (ch in 0 until channelCount) {
                val i = (ch * MusicEqLayout.TOTAL_SLOTS + slot) * 2
                if (abs(state[i]) < DENORMAL_FLOOR) state[i] = 0f
                if (abs(state[i + 1]) < DENORMAL_FLOOR) state[i + 1] = 0f
            }
        }
    }

    companion object {
        private const val GLIDE_FRAMES = 64
        private const val GLIDE_RATE = 0.08f
        private const val SETTLED_DB = 0.01f
        private const val DENORMAL_FLOOR = 1e-12f
    }
}

/**
 * In-pipeline virtual surround (mid/side stereo widener + delayed low-passed crossfeed).
 * Adapted from the user's BitChord `SpatialAudioProcessor`, extended with smooth intensity
 * control (`0f..1f`) matching CineMusic's Surround slider.
 *
 * Clearly distinct from true multichannel 5.1 audio; best experienced on headphones.
 */
@UnstableApi
class MusicSpatialProcessor : BaseAudioProcessor() {
    @Volatile
    var enabled: Boolean = false

    @Volatile
    var intensity: Float = 0.6f

    private var sampleRate = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lpLeft = 0f
    private var lpRight = 0f
    private val limiter = MusicPeakLimiter()

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        limiter.configure(sampleRate)
        val delaySamples = (sampleRate * DELAY_MS / 1000f).roundToInt().coerceAtLeast(1)
        if (delayLeft.size != delaySamples) {
            delayLeft = FloatArray(delaySamples)
            delayRight = FloatArray(delaySamples)
        }
        onFlush()
        return inputAudioFormat
    }

    override fun onFlush() {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayIndex = 0
        lpLeft = 0f
        lpRight = 0f
        limiter.reset()
    }

    override fun onReset() {
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        delayIndex = 0
        lpLeft = 0f
        lpRight = 0f
        sampleRate = 0
        limiter.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frameCount = inputBuffer.remaining() / BYTES_PER_FRAME
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * BYTES_PER_FRAME)

        val strength = intensity.coerceIn(0f, 1f)
        if (!enabled || strength <= 0.01f || delayLeft.isEmpty()) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val widthGain = 1.0f + 1.5f * strength
        val crossfeedGain = 0.22f * strength
        val outputGain = 1.0f - 0.18f * strength
        val delaySize = delayLeft.size
        var dIdx = delayIndex
        var lpL = lpLeft
        var lpR = lpRight
        val invScale = 1f / 32768f

        repeat(frameCount) {
            val left = inputBuffer.short.toFloat() * invScale
            val right = inputBuffer.short.toFloat() * invScale
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            var wL = mid + side
            var wR = mid - side

            val dR = delayRight[dIdx]
            val dL = delayLeft[dIdx]
            lpL += LOWPASS_COEFF * (dR - lpL)
            lpR += LOWPASS_COEFF * (dL - lpR)
            wL += lpL * crossfeedGain
            wR += lpR * crossfeedGain

            delayLeft[dIdx] = left
            delayRight[dIdx] = right
            dIdx = (dIdx + 1) % delaySize

            val sL = wL * outputGain
            val sR = wR * outputGain
            val gain = limiter.gainFor(maxOf(abs(sL), abs(sR)))
            outputBuffer.putShort(clamp16(sL * gain))
            outputBuffer.putShort(clamp16(sR * gain))
        }
        delayIndex = dIdx
        lpLeft = lpL
        lpRight = lpR
        outputBuffer.flip()
    }

    private companion object {
        const val BYTES_PER_FRAME = 4
        const val DELAY_MS = 15
        const val LOWPASS_COEFF = 0.3f
    }
}

private fun clamp16(sample: Float): Short {
    val safe = if (sample.isNaN() || sample.isInfinite()) 0f else sample.coerceIn(-1f, 0.9999695f)
    return (safe * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
}
