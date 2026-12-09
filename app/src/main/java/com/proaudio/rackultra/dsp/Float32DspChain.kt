package com.proaudio.rackultra.dsp

import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 5-Stage Sequential Float32 DSP Rack Chain:
 * 1. Auto-AGC (Dual-window RMS + LUFS)
 * 2. AI Auto-EQ (4096-sample FFT + Parametric Biquads)
 * 3. Sub-Harmonic Processor (18-65 Hz Synthesizer + Phase + 24dB/oct HPF)
 * 4. AI Smart Compressor (Adaptive Attack/Release)
 * 5. Brickwall Lookahead Limiter (-0.3 dBFS) + Peak Hold Meters
 */
class Float32DspChain(private var sampleRate: Float = 44100f) {

    private val paramsRef = AtomicReference(DspParameters())
    private val telemetryRef = AtomicReference(DspTelemetry())

    private val fftAnalyzer = FftAnalyzer(4096)
    private var monoScratch = FloatArray(2048)

    // Module 1: Dual-window AGC state
    private var fastRms = 0.01f
    private var slowRms = 0.01f
    private var currentAgcGain = 1.0f

    // Module 2: 4-band Parametric EQ Biquad states (L/R)
    private val eqFiltersL = Array(4) { BiquadFilter() }
    private val eqFiltersR = Array(4) { BiquadFilter() }
    private var autoAiLowTilt = 0f
    private var autoAiMidTilt = 0f
    private var autoAiHighTilt = 0f

    // Module 3: Sub-Harmonic Synthesizer state
    private val subBandpassL = BiquadFilter()
    private val subBandpassR = BiquadFilter()
    private var subFlipSign = 1f
    private var prevSubSignPositive = true
    private var subEnvelope = 0f
    private val subAllpassL = BiquadFilter()
    private val subAllpassR = BiquadFilter()

    // Module 4: AI Compressor state
    private var compEnvelope = 0f
    private var compGainDb = 0f

    // Module 5: Peak Hold state
    private var peakHoldL = 0f
    private var peakHoldR = 0f
    private var peakHoldDecayCounter = 0

    // Telemetry arrays
    private val bands64 = FloatArray(64)
    private val targetCurve64 = FloatArray(64)
    private val subBands32 = FloatArray(32)
    private val compWave48 = FloatArray(48)
    private var fftFrameCounter = 0

    fun updateParameters(params: DspParameters) {
        paramsRef.set(params)
    }

    fun getParameters(): DspParameters = paramsRef.get()

    fun getTelemetry(): DspTelemetry = telemetryRef.get()

    fun setSampleRate(rate: Float) {
        if (rate > 8000f) sampleRate = rate
    }

    fun processInterleaved(buffer: FloatArray, sampleCount: Int, channels: Int) {
        if (sampleCount <= 0 || channels <= 0) return
        val params = paramsRef.get()
        if (params.masterBypass) {
            updateBypassTelemetry(buffer, sampleCount, channels)
            return
        }

        val frames = sampleCount / channels
        if (monoScratch.size < frames) {
            monoScratch = FloatArray(frames)
        }

        // === MODULE 1: AUTO-AGC ===
        val agcInPeak = measurePeak(buffer, sampleCount)
        if (params.agcEnabled) {
            val targetLinear = dbToLinear(params.agcTargetLufs)
            val maxGain = dbToLinear(params.agcMaxRangeDb)
            val minGain = 1.0f / maxGain
            val fastAlpha = exp(-1.0f / (0.04f * sampleRate))
            val slowAlpha = exp(-1.0f / (1.8f * sampleRate))
            val speedFactor = 0.02f + params.agcSpeed * 0.15f

            var sumSq = 0f
            for (i in 0 until frames) {
                val l = buffer[i * channels]
                val r = if (channels > 1) buffer[i * channels + 1] else l
                val m = 0.5f * (l + r)
                sumSq += m * m
            }
            val blockRms = sqrt(sumSq / frames.coerceAtLeast(1))
            fastRms = fastAlpha * fastRms + (1f - fastAlpha) * blockRms
            slowRms = slowAlpha * slowRms + (1f - slowAlpha) * blockRms
            val blendedRms = max(0.65f * slowRms + 0.35f * fastRms, 1e-4f)

            val desiredGain = (targetLinear / blendedRms).coerceIn(minGain, maxGain)
            currentAgcGain += (desiredGain - currentAgcGain) * speedFactor

            for (i in 0 until sampleCount) {
                buffer[i] *= currentAgcGain
            }
        } else {
            currentAgcGain = 1.0f
        }
        val agcOutPeak = measurePeak(buffer, sampleCount)

        // Feed FFT from input to Module 2
        for (i in 0 until frames) {
            val l = buffer[i * channels]
            val r = if (channels > 1) buffer[i * channels + 1] else l
            monoScratch[i] = 0.5f * (l + r)
        }
        fftAnalyzer.pushSamples(monoScratch, frames)
        if (++fftFrameCounter >= 2) {
            fftFrameCounter = 0
            fftAnalyzer.computeSpectrumBands(bands64, subBands32, sampleRate)
        }

        // === MODULE 2: AI AUTO-EQ ===
        val eqInPeak = agcOutPeak
        if (params.eqEnabled) {
            if (!params.eqFreezeCurve) {
                val lowAvg = (0 until 14).map { bands64[it] }.average().toFloat()
                val midAvg = (14 until 40).map { bands64[it] }.average().toFloat()
                val highAvg = (40 until 64).map { bands64[it] }.average().toFloat()
                val intensity = params.eqAiIntensity * 4.5f
                autoAiLowTilt += ((0.55f - lowAvg) * intensity - autoAiLowTilt) * 0.08f
                autoAiMidTilt += ((0.50f - midAvg) * intensity - autoAiMidTilt) * 0.08f
                autoAiHighTilt += ((0.48f - highAvg) * intensity - autoAiHighTilt) * 0.08f
            }

            val gSub = params.eqSubTrimDb + autoAiLowTilt * 0.6f
            val gWarmth = params.eqWarmthDb + autoAiLowTilt * 0.4f
            val gClarity = params.eqClarityDb + autoAiMidTilt
            val gAir = params.eqAirDb + autoAiHighTilt

            eqFiltersL[0].setPeaking(60f, 0.9f, gSub, sampleRate)
            eqFiltersR[0].setPeaking(60f, 0.9f, gSub, sampleRate)
            eqFiltersL[1].setPeaking(240f, 1.0f, gWarmth, sampleRate)
            eqFiltersR[1].setPeaking(240f, 1.0f, gWarmth, sampleRate)
            eqFiltersL[2].setPeaking(2600f, 1.1f, gClarity, sampleRate)
            eqFiltersR[2].setPeaking(2600f, 1.1f, gClarity, sampleRate)
            eqFiltersL[3].setHighShelf(10500f, 0.7f, gAir, sampleRate)
            eqFiltersR[3].setHighShelf(10500f, 0.7f, gAir, sampleRate)

            for (i in 0 until frames) {
                var l = buffer[i * channels]
                var r = if (channels > 1) buffer[i * channels + 1] else l
                for (f in 0..3) {
                    l = eqFiltersL[f].process(l)
                    r = eqFiltersR[f].process(r)
                }
                buffer[i * channels] = l
                if (channels > 1) buffer[i * channels + 1] = r
            }
            updateTargetCurve(gSub, gWarmth, gClarity, gAir)
        }
        val eqOutPeak = measurePeak(buffer, sampleCount)

        // === MODULE 3: SUB-HARMONIC PROCESSOR ===
        val subInPeak = eqOutPeak
        var subLevelPeak = 0f
        if (params.subEnabled) {
            val subGain = dbToLinear(params.subLevelDb) - 1.0f
            val sweepHz = params.subSweepHz.coerceIn(25f, 60f)
            subBandpassL.setBandpass(sweepHz * 2f, params.subQ, sampleRate)
            subBandpassR.setBandpass(sweepHz * 2f, params.subQ, sampleRate)

            val phaseFreq = sweepHz * (1f + params.subPhaseDeg / 180f)
            subAllpassL.setAllpass(phaseFreq, 0.7f, sampleRate)
            subAllpassR.setAllpass(phaseFreq, 0.7f, sampleRate)

            for (i in 0 until frames) {
                val l = buffer[i * channels]
                val r = if (channels > 1) buffer[i * channels + 1] else l
                val bp = 0.5f * (subBandpassL.process(l) + subBandpassR.process(r))

                // Octave divider on zero-crossings
                val isPos = bp >= 0f
                if (isPos && !prevSubSignPositive) {
                    subFlipSign = -subFlipSign
                }
                prevSubSignPositive = isPos

                val absBp = abs(bp)
                subEnvelope = subEnvelope * 0.995f + absBp * 0.005f
                val subSynth = subFlipSign * subEnvelope * 1.8f

                val subPhasedL = subAllpassL.process(subSynth) * subGain
                val subPhasedR = subAllpassR.process(subSynth) * subGain

                if (abs(subPhasedL) > subLevelPeak) subLevelPeak = abs(subPhasedL)

                buffer[i * channels] = l + subPhasedL
                if (channels > 1) buffer[i * channels + 1] = r + subPhasedR
            }
        }
        val subOutPeak = measurePeak(buffer, sampleCount)

        // === MODULE 4: AI SMART COMPRESSOR ===
        val compInPeak = subOutPeak
        if (params.compEnabled) {
            val threshDb = params.compThresholdDb
            val ratio = params.compRatio.coerceAtLeast(1.0f)
            val makeup = dbToLinear(params.compMakeupDb)
            val attackMs = if (params.compAutoAi) 6f else 12f
            val releaseMs = if (params.compAutoAi) 90f else 140f
            val attCoeff = exp(-1.0f / (attackMs * 0.001f * sampleRate))
            val relCoeff = exp(-1.0f / (releaseMs * 0.001f * sampleRate))

            var maxGr = 0f
            for (i in 0 until frames) {
                val l = buffer[i * channels]
                val r = if (channels > 1) buffer[i * channels + 1] else l
                val detector = max(abs(l), abs(r))
                compEnvelope = if (detector > compEnvelope) {
                    attCoeff * compEnvelope + (1f - attCoeff) * detector
                } else {
                    relCoeff * compEnvelope + (1f - relCoeff) * detector
                }

                val envDb = linearToDb(max(compEnvelope, 1e-5f))
                val overDb = envDb - threshDb
                val grDb = if (overDb > 0f) {
                    overDb * (1f - 1f / ratio)
                } else 0f

                if (grDb > maxGr) maxGr = grDb
                val gain = dbToLinear(-grDb) * makeup
                buffer[i * channels] = l * gain
                if (channels > 1) buffer[i * channels + 1] = r * gain

                if (i < compWave48.size) {
                    compWave48[i] = (0.5f * (l + r)).coerceIn(-1f, 1f)
                }
            }
            compGainDb = maxGr
        } else {
            compGainDb = 0f
        }
        val compOutPeak = measurePeak(buffer, sampleCount)

        // === MODULE 5: NATIVE C++ SUBSONIC HPF + BRICKWALL LIMITER (-0.3 dBFS) ===
        val ceilingLin = dbToLinear(params.limiterCeilingDbfs)
        if (NativeDspBridge.isNativeReady()) {
            NativeDspBridge.nativeProcessSubAndLimit(
                interleavedSamples = buffer,
                sampleCount = sampleCount,
                channels = channels,
                sampleRate = sampleRate,
                enableHpf = params.subEnabled,
                hpfFreqHz = params.subsonicHpfHz,
                enableLimiter = params.limiterEnabled,
                ceilingLinear = ceilingLin
            )
        } else if (params.limiterEnabled) {
            for (i in 0 until sampleCount) {
                buffer[i] = buffer[i].coerceIn(-ceilingLin, ceilingLin)
            }
        }

        // Final stereo Peak Hold metering
        var peakL = 0f
        var peakR = 0f
        for (i in 0 until frames) {
            val l = abs(buffer[i * channels])
            val r = if (channels > 1) abs(buffer[i * channels + 1]) else l
            if (l > peakL) peakL = l
            if (r > peakR) peakR = r
        }

        if (peakL >= peakHoldL) {
            peakHoldL = peakL
            peakHoldDecayCounter = 0
        } else if (++peakHoldDecayCounter > 18) {
            peakHoldL *= 0.94f
        }
        if (peakR >= peakHoldR) {
            peakHoldR = peakR
        } else if (peakHoldDecayCounter > 18) {
            peakHoldR *= 0.94f
        }

        val finalPeak = max(peakL, peakR)
        val finalDbfs = linearToDb(max(finalPeak, 1e-5f)).coerceIn(-60f, 0f)

        telemetryRef.set(
            DspTelemetry(
                agcInputVu = agcInPeak.coerceIn(0f, 1.2f),
                agcOutputVu = agcOutPeak.coerceIn(0f, 1.2f),
                agcCorrectionDb = linearToDb(currentAgcGain),
                agcClip = agcOutPeak > 0.99f,
                eqInputVu = eqInPeak.coerceIn(0f, 1.2f),
                eqOutputVu = eqOutPeak.coerceIn(0f, 1.2f),
                eqClip = eqOutPeak > 0.99f,
                fftSpectrum = bands64.copyOf(),
                eqTargetCurve = targetCurve64.copyOf(),
                subInputVu = subInPeak.coerceIn(0f, 1.2f),
                subOutputVu = subOutPeak.coerceIn(0f, 1.2f),
                subMeterLevel = subLevelPeak.coerceIn(0f, 1f),
                subClip = subOutPeak > 0.99f,
                subSpectrum = subBands32.copyOf(),
                compInputVu = compInPeak.coerceIn(0f, 1.2f),
                compOutputVu = compOutPeak.coerceIn(0f, 1.2f),
                compGainReductionDb = compGainDb,
                compClip = compOutPeak > 0.99f,
                compWaveform = compWave48.copyOf(),
                finalLeftVu = peakL.coerceIn(0f, 1f),
                finalRightVu = peakR.coerceIn(0f, 1f),
                finalLeftPeakHold = peakHoldL.coerceIn(0f, 1f),
                finalRightPeakHold = peakHoldR.coerceIn(0f, 1f),
                finalDbfs = finalDbfs,
                finalClip = finalPeak >= 0.985f
            )
        )
    }

    private fun updateBypassTelemetry(buffer: FloatArray, sampleCount: Int, channels: Int) {
        val frames = sampleCount / channels
        var peakL = 0f
        var peakR = 0f
        for (i in 0 until frames) {
            val l = abs(buffer[i * channels])
            val r = if (channels > 1) abs(buffer[i * channels + 1]) else l
            if (l > peakL) peakL = l
            if (r > peakR) peakR = r
            if (i < monoScratch.size) monoScratch[i] = 0.5f * (buffer[i * channels] + (if (channels > 1) buffer[i * channels + 1] else buffer[i * channels]))
        }
        fftAnalyzer.pushSamples(monoScratch, min(frames, monoScratch.size))
        fftAnalyzer.computeSpectrumBands(bands64, subBands32, sampleRate)
        telemetryRef.set(
            DspTelemetry(
                fftSpectrum = bands64.copyOf(),
                subSpectrum = subBands32.copyOf(),
                finalLeftVu = peakL.coerceIn(0f, 1f),
                finalRightVu = peakR.coerceIn(0f, 1f),
                finalDbfs = linearToDb(max(max(peakL, peakR), 1e-5f)).coerceIn(-60f, 0f)
            )
        )
    }

    private fun updateTargetCurve(gSub: Float, gWarmth: Float, gClarity: Float, gAir: Float) {
        for (i in targetCurve64.indices) {
            val pos = i / 63f
            val db = when {
                pos < 0.2f -> gSub
                pos < 0.45f -> gWarmth
                pos < 0.78f -> gClarity
                else -> gAir
            }
            targetCurve64[i] = ((db + 12f) / 24f).coerceIn(0f, 1f)
        }
    }

    private fun measurePeak(buf: FloatArray, count: Int): Float {
        var peak = 0f
        for (i in 0 until count) {
            val a = abs(buf[i])
            if (a > peak) peak = a
        }
        return peak
    }

    private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

    private fun linearToDb(linear: Float): Float = (20.0 * ln(max(linear, 1e-5f).toDouble()) / ln(10.0)).toFloat()
}

private class BiquadFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    fun setPeaking(freq: Float, q: Float, gainDb: Float, sr: Float) {
        val a = 10.0.pow(gainDb / 40.0).toFloat()
        val w0 = (2.0 * PI * freq / sr).toFloat()
        val alpha = sin(w0) / (2f * q)
        val cosW0 = cos(w0)
        val norm = 1f + alpha / a
        b0 = (1f + alpha * a) / norm
        b1 = (-2f * cosW0) / norm
        b2 = (1f - alpha * a) / norm
        a1 = (-2f * cosW0) / norm
        a2 = (1f - alpha / a) / norm
    }

    fun setHighShelf(freq: Float, q: Float, gainDb: Float, sr: Float) {
        val a = 10.0.pow(gainDb / 40.0).toFloat()
        val w0 = (2.0 * PI * freq / sr).toFloat()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2f * q)
        val twoSqrtAAlpha = 2f * sqrt(a) * alpha
        val norm = (a + 1f) - (a - 1f) * cosW0 + twoSqrtAAlpha
        b0 = (a * ((a + 1f) + (a - 1f) * cosW0 + twoSqrtAAlpha)) / norm
        b1 = (-2f * a * ((a - 1f) + (a + 1f) * cosW0)) / norm
        b2 = (a * ((a + 1f) + (a - 1f) * cosW0 - twoSqrtAAlpha)) / norm
        a1 = (2f * ((a - 1f) - (a + 1f) * cosW0)) / norm
        a2 = ((a + 1f) - (a - 1f) * cosW0 - twoSqrtAAlpha) / norm
    }

    fun setBandpass(freq: Float, q: Float, sr: Float) {
        val w0 = (2.0 * PI * freq / sr).toFloat()
        val alpha = sin(w0) / (2f * q)
        val cosW0 = cos(w0)
        val norm = 1f + alpha
        b0 = alpha / norm
        b1 = 0f
        b2 = -alpha / norm
        a1 = (-2f * cosW0) / norm
        a2 = (1f - alpha) / norm
    }

    fun setAllpass(freq: Float, q: Float, sr: Float) {
        val w0 = (2.0 * PI * freq / sr).toFloat()
        val alpha = sin(w0) / (2f * q)
        val cosW0 = cos(w0)
        val norm = 1f + alpha
        b0 = (1f - alpha) / norm
        b1 = (-2f * cosW0) / norm
        b2 = 1f
        a1 = (-2f * cosW0) / norm
        a2 = (1f - alpha) / norm
    }

    fun process(input: Float): Float {
        val out = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = input
        y2 = y1; y1 = out
        return out
    }
}
