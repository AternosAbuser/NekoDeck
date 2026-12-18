package com.noescape.nekodeck.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Lightweight band-limited mid/side vocal reducer for stereo 16-bit PCM audio.
 *
 * Splits the Mid channel `M = (L + R) / 2` into:
 * - Lows below ~150 Hz (bass/kick) — preserved intact
 * - Highs above ~8 kHz (hi-hats/air) — preserved intact
 * - Mid vocal band (~150 Hz – 8 kHz) — attenuated while keeping Side `S = (L - R) / 2` intact
 *
 * When disabled or for non-stereo (e.g. mono) sources, audio passes through untouched.
 */
@OptIn(UnstableApi::class)
class VocalReducerAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                _isEnabled.value = value
            }
        }

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _isMonoSource = MutableStateFlow(false)
    val isMonoSource: StateFlow<Boolean> = _isMonoSource.asStateFlow()

    override fun isActive(): Boolean = enabled && super.isActive()

    private var alphaLow: Float = 0f
    private var alphaHigh: Float = 0f

    private var lpState: Float = 0f
    private var hpPrevIn: Float = 0f
    private var hpPrevOut: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }

        val isMono = inputAudioFormat.channelCount == 1
        _isMonoSource.value = isMono

        if (inputAudioFormat.channelCount != 2) {
            // Pass mono or multi-channel audio through without activating DSP.
            return AudioFormat.NOT_SET
        }

        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toDouble()
        val dt = 1.0 / sampleRate

        val rcLow = 1.0 / (2.0 * PI * LOW_CUTOFF_HZ)
        alphaLow = (dt / (rcLow + dt)).toFloat()

        val rcHigh = 1.0 / (2.0 * PI * HIGH_CUTOFF_HZ)
        alphaHigh = (rcHigh / (rcHigh + dt)).toFloat()

        resetFilterState()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        if (!enabled) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val inputShorts = inputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val outputShorts = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val frameCount = remaining / BYTES_PER_STEREO_FRAME

        for (i in 0 until frameCount) {
            val left = inputShorts.get().toFloat()
            val right = inputShorts.get().toFloat()

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f

            val low = lpState + alphaLow * (mid - lpState)
            lpState = low

            val high = alphaHigh * (hpPrevOut + mid - hpPrevIn)
            hpPrevIn = mid
            hpPrevOut = high

            val vocalBand = mid - low - high
            val midOut = mid - vocalBand * VOCAL_REDUCTION_AMOUNT

            val outLeft = (midOut + side)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            val outRight = (midOut - side)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()

            outputShorts.put(outLeft)
            outputShorts.put(outRight)
        }

        inputBuffer.position(inputBuffer.position() + frameCount * BYTES_PER_STEREO_FRAME)
        outputBuffer.limit(frameCount * BYTES_PER_STEREO_FRAME)
    }

    override fun onFlush() {
        resetFilterState()
    }

    override fun onReset() {
        resetFilterState()
        _isMonoSource.value = false
    }

    private fun resetFilterState() {
        lpState = 0f
        hpPrevIn = 0f
        hpPrevOut = 0f
    }

    private companion object {
        const val LOW_CUTOFF_HZ = 150.0
        const val HIGH_CUTOFF_HZ = 8_000.0
        const val VOCAL_REDUCTION_AMOUNT = 0.85f
        const val BYTES_PER_STEREO_FRAME = 4
    }
}
