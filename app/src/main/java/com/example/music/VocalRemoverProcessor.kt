package com.example.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Lightweight on-device experimental center-channel vocal attenuation processor
 * for stereo PCM backing audio.
 *
 * - Strictly OFF by default.
 * - Uses dry/wet Mid/Side attenuation with soft limiting (zero uploads, zero
 *   heavy ML model, zero modification to original files or saved recordings).
 * - Automatically bypasses on mono or non-16-bit PCM input and reports the
 *   honest capability state to the Karaoke UI.
 */
@OptIn(UnstableApi::class)
class VocalRemoverProcessor : BaseAudioProcessor() {

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2
        VocalRemoverState.updateFormatSupported(
            supported = supported,
            channelCount = inputAudioFormat.channelCount
        )
        activeFormat = if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
        // Always pass through unmodified format when disabled or unsupported.
        return inputAudioFormat
    }

    override fun isActive(): Boolean = true

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val enabled = VocalRemoverState.enabled.value
        val strength = VocalRemoverState.strength.value.coerceIn(0f, 1f)
        val canProcess = enabled && strength > 0.001f && activeFormat != AudioProcessor.AudioFormat.NOT_SET

        val outputBuffer = replaceOutputBuffer(remaining)
        if (!canProcess) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val inOrder = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val outOrder = outputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = remaining / 4 // 2 channels * 2 bytes

        for (i in 0 until frameCount) {
            val left = inOrder.short.toFloat()
            val right = inOrder.short.toFloat()

            // Mid/Side decomposition: center vocal lives primarily in Mid = (L + R) / 2.
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f

            // Attenuate center gently with conservative floor so backing remains musical.
            val wetMid = mid * (1f - strength * 0.88f)
            val wetGain = 1f + strength * 0.22f
            var outL = (side + wetMid) * wetGain
            var outR = (-side + wetMid) * wetGain

            // Soft limiter to prevent clipping on loud transients.
            outL = softLimit(left + (outL - left) * strength)
            outR = softLimit(right + (outR - right) * strength)

            outOrder.putShort(outL.toInt().coerceIn(-32768, 32767).toShort())
            outOrder.putShort(outR.toInt().coerceIn(-32768, 32767).toShort())
        }

        inputBuffer.position(inputBuffer.limit())
        outputBuffer.flip()
    }

    private fun softLimit(sample: Float): Float {
        val max = 32767f
        val threshold = 29000f
        val a = abs(sample)
        if (a <= threshold) return sample
        val sign = if (sample < 0f) -1f else 1f
        val excess = (a - threshold) / (max - threshold)
        return sign * (threshold + (max - threshold) * (excess / (1f + excess)))
    }
}

object VocalRemoverState {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _strength = MutableStateFlow(0.55f)
    val strength: StateFlow<Float> = _strength.asStateFlow()

    private val _supported = MutableStateFlow(true)
    val supported: StateFlow<Boolean> = _supported.asStateFlow()

    private val _unavailableReason = MutableStateFlow<String?>(null)
    val unavailableReason: StateFlow<String?> = _unavailableReason.asStateFlow()

    fun setEnabled(on: Boolean) {
        _enabled.value = on
    }

    fun setStrength(value: Float) {
        _strength.value = value.coerceIn(0f, 1f)
    }

    fun resetBypass() {
        _enabled.value = false
    }

    fun updateFormatSupported(supported: Boolean, channelCount: Int) {
        _supported.value = supported
        _unavailableReason.value = when {
            supported -> null
            channelCount == 1 -> "Vocal removal requires stereo audio (this track is mono)."
            else -> "Vocal removal is unavailable for this audio format."
        }
    }
}
