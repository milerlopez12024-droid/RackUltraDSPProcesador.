package com.proaudio.rackultra.audio

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Visualizer
import android.os.Build
import com.proaudio.rackultra.dsp.DspParameters
import kotlin.math.abs

/**
 * Modo Latencia Cero (Global Session): Engancha DynamicsProcessing + Visualizer
 * directamente en la sesión de audio global (session 0) sin captura ni latencia.
 */
class GlobalSessionDspEngine {

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var visualizer: Visualizer? = null

    fun start(
        params: DspParameters,
        onVisualizerFft: (FloatArray) -> Unit
    ) {
        stop()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true, 4,
                    true, 2,
                    true, 4,
                    true
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, 0, config).apply {
                    enabled = !params.masterBypass
                }
                applyParameters(params)
            }
        }

        runCatching {
            val captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            visualizer = Visualizer(0).apply {
                this.captureSize = captureSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, sr: Int) = Unit
                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, sr: Int) {
                            if (fft == null) return
                            val bands = FloatArray(64)
                            val step = (fft.size / 2 / 64).coerceAtLeast(1)
                            for (b in 0 until 64) {
                                val idx = (b * step * 2).coerceAtMost(fft.size - 2)
                                val re = fft[idx].toInt()
                                val im = fft[idx + 1].toInt()
                                val mag = kotlin.math.sqrt((re * re + im * im).toDouble()).toFloat() / 128f
                                bands[b] = abs(mag).coerceIn(0f, 1f)
                            }
                            onVisualizerFft(bands)
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    false,
                    true
                )
                enabled = true
            }
        }
    }

    fun applyParameters(params: DspParameters) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dp = dynamicsProcessing ?: return
            runCatching {
                dp.enabled = !params.masterBypass
                val preEq = dp.getPreEqByChannelIndex(0)
                preEq.isEnabled = params.eqEnabled
                preEq.getBand(0).apply {
                    isEnabled = true
                    cutoffFrequency = 80f
                    gain = params.eqSubTrimDb + (if (params.subEnabled) params.subLevelDb * 0.4f else 0f)
                }
                preEq.getBand(1).apply {
                    isEnabled = true
                    cutoffFrequency = 250f
                    gain = params.eqWarmthDb
                }
                preEq.getBand(2).apply {
                    isEnabled = true
                    cutoffFrequency = 2600f
                    gain = params.eqClarityDb
                }
                preEq.getBand(3).apply {
                    isEnabled = true
                    cutoffFrequency = 12000f
                    gain = params.eqAirDb
                }
                dp.setPreEqAllChannelsTo(preEq)

                val limiter = dp.getLimiterByChannelIndex(0)
                limiter.isEnabled = params.limiterEnabled
                limiter.threshold = params.limiterCeilingDbfs
                limiter.attackTime = 1.0f
                limiter.releaseTime = 45.0f
                limiter.ratio = 10.0f
                dp.setLimiterAllChannelsTo(limiter)
            }
        }
    }

    fun stop() {
        runCatching { visualizer?.enabled = false; visualizer?.release() }
        visualizer = null
        runCatching { dynamicsProcessing?.enabled = false; dynamicsProcessing?.release() }
        dynamicsProcessing = null
    }
}
