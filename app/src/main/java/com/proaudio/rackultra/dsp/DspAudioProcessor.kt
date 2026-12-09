package com.proaudio.rackultra.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Custom Media3 AudioProcessor that converts incoming PCM_16BIT or PCM_FLOAT
 * to Float32, runs the 5-stage Float32DspChain, and outputs clean PCM_16BIT
 * for 100% compatibility with MediaTek Helio G99 DACs (zero double-audio).
 */
@UnstableApi
class DspAudioProcessor(
    private val dspChain: Float32DspChain
) : BaseAudioProcessor() {

    private var floatScratch = FloatArray(4096)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        dspChain.setSampleRate(inputAudioFormat.sampleRate.toFloat())
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            C.ENCODING_PCM_16BIT
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val isFloatInput = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloatInput) 4 else 2
        val sampleCount = remaining / bytesPerSample
        if (sampleCount <= 0) return

        if (floatScratch.size < sampleCount) {
            floatScratch = FloatArray(sampleCount)
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        if (isFloatInput) {
            for (i in 0 until sampleCount) {
                floatScratch[i] = inputBuffer.float
            }
        } else {
            for (i in 0 until sampleCount) {
                floatScratch[i] = inputBuffer.short / 32768.0f
            }
        }

        dspChain.processInterleaved(
            buffer = floatScratch,
            sampleCount = sampleCount,
            channels = inputAudioFormat.channelCount
        )

        val outBuffer = replaceOutputBuffer(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val clamped = floatScratch[i].coerceIn(-1.0f, 1.0f)
            outBuffer.putShort((clamped * 32767.0f).toInt().toShort())
        }
        outBuffer.flip()
    }
}
