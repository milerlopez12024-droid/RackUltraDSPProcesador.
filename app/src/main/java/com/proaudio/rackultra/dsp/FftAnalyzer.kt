package com.proaudio.rackultra.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 4096-point Radix-2 Cooley-Tukey FFT analyzer for real-time audio spectrum telemetry.
 * Pre-allocates all working arrays to avoid GC pressure on the audio thread.
 */
class FftAnalyzer(private val fftSize: Int = 4096) {

    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val ringBuffer = FloatArray(fftSize)
    private var ringWritePos = 0

    fun pushSamples(monoSamples: FloatArray, count: Int) {
        for (i in 0 until count) {
            ringBuffer[ringWritePos] = monoSamples[i]
            ringWritePos = (ringWritePos + 1) % fftSize
        }
    }

    fun computeSpectrumBands(
        bands64Out: FloatArray,
        subBands32Out: FloatArray,
        sampleRate: Float
    ) {
        for (i in 0 until fftSize) {
            val idx = (ringWritePos + i) % fftSize
            real[i] = ringBuffer[idx] * hannWindow[i]
            imag[i] = 0f
        }

        fftInPlace(real, imag, fftSize)

        val halfSize = fftSize / 2
        val binHz = sampleRate / fftSize

        // 64 logarithmic bands from 20 Hz to 20 kHz
        for (b in bands64Out.indices) {
            val fLow = 20.0 * Math.pow(1000.0, b / 64.0)
            val fHigh = 20.0 * Math.pow(1000.0, (b + 1) / 64.0)
            val binStart = (fLow / binHz).toInt().coerceIn(1, halfSize - 1)
            val binEnd = (fHigh / binHz).toInt().coerceIn(binStart, halfSize - 1)
            var peakMag = 0f
            for (bin in binStart..binEnd) {
                val mag = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / (fftSize * 0.5f)
                if (mag > peakMag) peakMag = mag
            }
            val db = 20f * (ln(max(peakMag, 1e-5f).toDouble()) / ln(10.0)).toFloat()
            bands64Out[b] = ((db + 65f) / 65f).coerceIn(0f, 1f)
        }

        // 32 linear low-frequency bands from 15 Hz to 150 Hz
        for (b in subBands32Out.indices) {
            val freq = 15.0 + (135.0 * b / 31.0)
            val bin = (freq / binHz).toInt().coerceIn(1, halfSize - 1)
            val mag = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / (fftSize * 0.5f)
            val db = 20f * (ln(max(mag, 1e-5f).toDouble()) / ln(10.0)).toFloat()
            subBands32Out[b] = ((db + 60f) / 60f).coerceIn(0f, 1f)
        }
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray, n: Int) {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang).toFloat()
            val wLenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val idx2 = i + k + len / 2
                    val vRe = re[idx2] * wRe - im[idx2] * wIm
                    val vIm = re[idx2] * wIm + im[idx2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[idx2] = uRe - vRe
                    im[idx2] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
