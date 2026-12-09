package com.proaudio.rackultra.dsp

object NativeDspBridge {
    private var nativeLoaded = false

    init {
        nativeLoaded = try {
            System.loadLibrary("proaudiodsp")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun isNativeReady(): Boolean = nativeLoaded

    external fun nativeProcessSubAndLimit(
        interleavedSamples: FloatArray,
        sampleCount: Int,
        channels: Int,
        sampleRate: Float,
        enableHpf: Boolean,
        hpfFreqHz: Float,
        enableLimiter: Boolean,
        ceilingLinear: Float
    )
}
