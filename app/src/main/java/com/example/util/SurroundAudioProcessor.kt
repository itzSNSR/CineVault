package com.example.util

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The surround playback modes offered in the in-player Audio tab.
 *
 * Only [AUTO], [STEREO] and [VIRTUAL] can be produced by this app; [NATIVE] relies on the source
 * carrying real multichannel audio and the active output route being able to reproduce it, so it is
 * offered as a pass-through mode and disabled in the UI when that is not the case.
 */
internal enum class SurroundMode(val label: String, val description: String) {
    AUTO("Auto", "Original audio based on device capabilities."),
    STEREO("Stereo 2.0", "Standard two-channel audio."),
    NATIVE("Native 5.1", "Requires compatible multichannel audio and output device."),
    VIRTUAL("Virtual 5.1", "Simulated directional surround sound.");

    companion object {
        fun fromKey(key: String?): SurroundMode = entries.firstOrNull { it.name == key } ?: AUTO
    }
}

/**
 * A real-time PCM audio processor implementing the "Surround sound" options of the player.
 *
 * This is deliberately a genuine DSP stage rather than a cosmetic switch:
 *  - [SurroundMode.AUTO] and [SurroundMode.NATIVE] are bit-exact pass-through (the processor is
 *    installed so the mode can change without recreating the player, but it only copies bytes).
 *  - [SurroundMode.STEREO] folds 5.1 content down into the front pair using an ITU-style matrix.
 *  - [SurroundMode.VIRTUAL] extracts the side (anti-phase) component of the stereo mix, delays two
 *    copies of it by different short amounts to decorrelate the ears (Haas effect), feeds them
 *    cross-channel in anti-phase and slightly increases the centre (dialogue) energy. The result is a
 *    wider, out-of-head stereo field that approximates a virtual 5.1 presentation on headphones.
 *
 * Honest limitations: this is a binaural/ambience simulation of surround from a stereo (or downmixed)
 * source. It is not discrete 5.1, not Dolby Atmos, and it cannot create true rear-channel information
 * that is absent from the source. It never reports or claims a real 5.1 output.
 *
 * The processor never changes the sample rate / channel count / encoding of the stream it receives, so
 * selecting a mode can never force the audio sink to reconfigure (no gap, no playback restart).
 * All buffers are pre-allocated and reused; there is no per-sample allocation in [queueInput].
 */
@OptIn(UnstableApi::class)
internal class SurroundAudioProcessor : BaseAudioProcessor() {

    /** Selected mode. Read on every buffer, so a UI change applies on the next buffer boundary. */
    @Volatile
    var mode: SurroundMode = SurroundMode.AUTO
        set(value) {
            field = value
            targetMix = desiredMix()
        }

    /** Virtual surround intensity, 0..1. 0 is an exact pass-through. */
    @Volatile
    var intensity: Float = DEFAULT_INTENSITY
        set(value) {
            field = value.coerceIn(0f, 1f)
            targetMix = desiredMix()
        }

    private var channelCount = 2
    private var sampleRateHz = 48_000
    private var bytesPerSample = 2
    private var isFloatSamples = false
    private var unsupportedEncoding = false

    /** Smoothed 0..1 wet amount so mode/intensity changes fade instead of clicking. */
    private var currentMix = 0f
    private var targetMix = 0f
    private var rampStep = 1f / (48_000f * 0.045f)

    private var frame = FloatArray(8)
    private var outFrame = FloatArray(8)
    private val copyScratch = ByteArray(4096)

    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var indexLeft = 0
    private var indexRight = 0

    private fun desiredMix(): Float {
        val channels = channelCount
        return when (mode) {
            SurroundMode.AUTO, SurroundMode.NATIVE -> 0f
            SurroundMode.STEREO -> if (channels >= 6) 1f else 0f
            // Mono and uncommon layouts (3/4/5 channel) have no meaningful side component to widen.
            SurroundMode.VIRTUAL -> if (channels == 2 || channels >= 6) intensity.coerceIn(0f, 1f) else 0f
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        channelCount = inputAudioFormat.channelCount
        sampleRateHz = inputAudioFormat.sampleRate
        unsupportedEncoding = false
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                bytesPerSample = 2
                isFloatSamples = false
            }
            C.ENCODING_PCM_FLOAT -> {
                bytesPerSample = 4
                isFloatSamples = true
            }
            else -> {
                // Keep playback working: behave as a plain copy stage for encodings we do not process.
                unsupportedEncoding = true
                bytesPerSample = 2
                isFloatSamples = false
            }
        }
        if (channelCount <= 0 || channelCount > 8) {
            unsupportedEncoding = true
        }
        if (sampleRateHz <= 0) sampleRateHz = 48_000

        // Two different short delays per ear decorrelate the ambience (Haas / precedence effect).
        val leftMs = 6.5f
        val rightMs = 9.5f
        val leftSize = (sampleRateHz * leftMs / 1000f).toInt().coerceIn(64, 4096)
        val rightSize = (sampleRateHz * rightMs / 1000f).toInt().coerceIn(64, 4096)
        delayLeft = FloatArray(leftSize)
        delayRight = FloatArray(rightSize)
        indexLeft = 0
        indexRight = 0
        currentMix = 0f
        rampStep = 1f / (sampleRateHz.toFloat() * 0.045f)
        targetMix = desiredMix()

        // Output format is identical to the input: no sink reconfiguration on mode changes.
        return inputAudioFormat
    }

    override fun onFlush() {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        indexLeft = 0
        indexRight = 0
        currentMix = targetMix
    }

    override fun onReset() {
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        indexLeft = 0
        indexRight = 0
        currentMix = 0f
        targetMix = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        inputBuffer.order(ByteOrder.nativeOrder())
        val totalBytes = inputBuffer.remaining()
        val frameBytes = channelCount * bytesPerSample
        val canProcess = !unsupportedEncoding && frameBytes > 0 && totalBytes % frameBytes == 0
        val desired = desiredMix()

        // Bit-exact fast path: in a dry mode the stream must pass through untouched and cheaply.
        if (!canProcess || (desired <= 0f && currentMix <= 0f)) {
            val copy = replaceOutputBuffer(totalBytes)
            copyRemaining(inputBuffer, copy, totalBytes)
            copy.flip()
            currentMix = 0f
            return
        }

        val output = replaceOutputBuffer(totalBytes)
        output.order(ByteOrder.nativeOrder())

        val m = mode
        var mix = currentMix
        val frames = totalBytes / frameBytes

        for (frameIndex in 0 until frames) {
            if (mix < desired) {
                mix = (mix + rampStep).coerceAtMost(desired)
            } else if (mix > desired) {
                mix = (mix - rampStep).coerceAtLeast(desired)
            }
            for (channel in 0 until channelCount) {
                frame[channel] = readSample(inputBuffer)
            }
            processFrame(m, mix, channelCount)
            for (channel in 0 until channelCount) {
                writeSample(output, outFrame[channel])
            }
        }
        currentMix = mix
        output.flip()
    }

    private fun processFrame(m: SurroundMode, mix: Float, channels: Int) {
        // Straight copy while fully dry.
        if (mix <= 0.0005f) {
            for (c in 0 until channels) outFrame[c] = frame[c]
            return
        }
        when {
            channels == 2 -> widenStereo(mix)
            channels >= 6 -> when (m) {
                SurroundMode.STEREO -> foldDownToStereo(mix, channels)
                SurroundMode.VIRTUAL -> widenSurroundFront(mix, channels)
                else -> for (c in 0 until channels) outFrame[c] = frame[c]
            }
            else -> for (c in 0 until channels) outFrame[c] = frame[c]
        }
    }

    /** Virtual 5.1 from a two-channel source. */
    private fun widenStereo(mix: Float) {
        val l = frame[0]
        val r = frame[1]
        val mid = (l + r) * 0.5f
        val side = (l - r) * 0.5f

        val delayedL = delayLeft[indexLeft]
        delayLeft[indexLeft] = side
        indexLeft++
        if (indexLeft >= delayLeft.size) indexLeft = 0

        val delayedR = delayRight[indexRight]
        delayRight[indexRight] = side
        indexRight++
        if (indexRight >= delayRight.size) indexRight = 0

        // Slightly stronger centre keeps dialogue intelligible while the sides are widened.
        val centreGain = 1f + 0.07f * mix
        val widthGain = 1f + 0.85f * mix
        val ambienceGain = 0.5f * mix

        val wetL = mid * centreGain + side * widthGain - delayedR * ambienceGain
        val wetR = mid * centreGain - side * widthGain + delayedL * ambienceGain

        // Trim the output slightly as the wet amount grows to keep headroom and avoid clipping.
        val trim = 1f / (1f + 0.18f * mix)
        outFrame[0] = softLimit((l + (wetL - l) * mix) * trim)
        outFrame[1] = softLimit((r + (wetR - r) * mix) * trim)
    }

    /** Stereo 2.0 from a real multichannel source: ITU-style fold-down of C/LFE/Ls/Rs. */
    private fun foldDownToStereo(mix: Float, channels: Int) {
        val c = frame[2]
        val lfe = frame[3]
        val ls = frame[4]
        val rs = if (channels > 5) frame[5] else 0f

        val targetL = frame[0] + 0.7071f * c + 0.7071f * ls + 0.35f * lfe
        val targetR = frame[1] + 0.7071f * c + 0.7071f * rs + 0.35f * lfe

        val trim = 1f / (1f + 0.25f * mix)
        outFrame[0] = softLimit((frame[0] + (targetL - frame[0]) * mix) * trim)
        outFrame[1] = softLimit((frame[1] + (targetR - frame[1]) * mix) * trim)
        outFrame[2] = frame[2] * (1f - mix)
        outFrame[3] = frame[3] * (1f - 0.5f * mix)
        if (channels > 4) outFrame[4] = frame[4] * (1f - mix)
        if (channels > 5) outFrame[5] = frame[5] * (1f - mix)
        for (c2 in 6 until channels) outFrame[c2] = frame[c2]
    }

    /** Virtual 5.1 on a multichannel source: widen the front pair and lift the surrounds. */
    private fun widenSurroundFront(mix: Float, channels: Int) {
        for (c in 0 until channels) outFrame[c] = frame[c]
        val side = (frame[0] - frame[1]) * 0.5f
        val delayedL = delayLeft[indexLeft]
        delayLeft[indexLeft] = side
        indexLeft++
        if (indexLeft >= delayLeft.size) indexLeft = 0
        val delayedR = delayRight[indexRight]
        delayRight[indexRight] = side
        indexRight++
        if (indexRight >= delayRight.size) indexRight = 0

        val widthGain = 1f + 0.55f * mix
        val frontL = frame[0] + side * (widthGain - 1f) - delayedR * 0.35f * mix
        val frontR = frame[1] - side * (widthGain - 1f) + delayedL * 0.35f * mix
        val trim = 1f / (1f + 0.12f * mix)
        outFrame[0] = softLimit(frontL * trim)
        outFrame[1] = softLimit(frontR * trim)
        if (channels > 4) outFrame[4] = softLimit(frame[4] * (1f + 0.45f * mix) * trim)
        if (channels > 5) outFrame[5] = softLimit(frame[5] * (1f + 0.45f * mix) * trim)
    }

    private fun copyRemaining(inputBuffer: ByteBuffer, output: ByteBuffer, totalBytes: Int) {
        // Rare fallback (unsupported PCM encoding or a partial frame) and the dry fast path: byte copy.
        if (totalBytes <= 0) return
        val scratch = copyScratch
        var remaining = totalBytes
        while (remaining > 0) {
            val chunk = if (remaining > scratch.size) scratch.size else remaining
            inputBuffer.get(scratch, 0, chunk)
            output.put(scratch, 0, chunk)
            remaining -= chunk
        }
    }

    private fun readSample(buffer: ByteBuffer): Float =
        if (isFloatSamples) buffer.float else buffer.short.toFloat() / 32768f

    private fun writeSample(buffer: ByteBuffer, value: Float) {
        val clamped = if (value > 1f) 1f else if (value < -1f) -1f else value
        if (isFloatSamples) {
            buffer.putFloat(clamped)
        } else {
            buffer.putShort((clamped * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
    }

    private fun softLimit(value: Float): Float =
        if (value > 1f) 1f else if (value < -1f) -1f else value

    companion object {
        const val DEFAULT_INTENSITY = 0.6f
    }
}
