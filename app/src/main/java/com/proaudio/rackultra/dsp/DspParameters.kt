package com.proaudio.rackultra.dsp

enum class RackSkin(val label: String) {
    STUDIO_DARK("1. STUDIO DARK"),
    PRO_DIGITAL("2. PRO DIGITAL"),
    ARCTIC_SILVER("3. ARCTIC SILVER")
}

enum class AudioRoutingMode(val label: String) {
    SHIZUKU_EXCLUSIVE("Modo Shizuku Exclusivo (DSP Completo)"),
    ZERO_LATENCY_SESSION("Modo Latencia Cero (Global Session)")
}

enum class RackModuleId(val title: String, val code: String) {
    AGC("AUTO-VOLUMEN AGC", "MOD 1 • AGC"),
    AUTO_EQ("AI AUTO-EQ + FFT", "MOD 2 • EQ"),
    SUBSONIC("SUB-HARMONIC PFM", "MOD 3 • SUB"),
    COMPRESSOR("AI COMPRESSOR", "MOD 4 • COMP"),
    LIMITER("BRICKWALL LIMITER", "MOD 5 • LIM")
}

data class DspParameters(
    val masterBypass: Boolean = false,

    // Module 1: Auto-AGC
    val agcEnabled: Boolean = true,
    val agcTargetLufs: Float = -12.0f,       // -18 to -6 LUFS
    val agcSpeed: Float = 0.55f,             // 0.1 (slow) to 1.0 (fast)
    val agcMaxRangeDb: Float = 12.0f,        // 3 to 18 dB

    // Module 2: AI Auto-EQ
    val eqEnabled: Boolean = true,
    val eqFreezeCurve: Boolean = false,
    val eqAiIntensity: Float = 0.70f,        // 0.0 to 1.0
    val eqSubTrimDb: Float = 0.0f,           // -6 to +6 dB
    val eqWarmthDb: Float = -0.5f,           // -6 to +6 dB
    val eqClarityDb: Float = 0.8f,           // -6 to +6 dB
    val eqAirDb: Float = 1.5f,               // -6 to +6 dB

    // Module 3: Subsonic Processor
    val subEnabled: Boolean = true,
    val subLevelDb: Float = 4.5f,            // -12 to +15 dB
    val subSweepHz: Float = 45.0f,           // 25 to 60 Hz
    val subQ: Float = 1.4f,                  // 0.7 to 3.0
    val subPhaseDeg: Float = 0.0f,           // 0 to 180 deg
    val subsonicHpfHz: Float = 26.0f,        // 18 to 35 Hz (24 dB/oct)

    // Module 4: AI Compressor
    val compEnabled: Boolean = true,
    val compAutoAi: Boolean = true,
    val compThresholdDb: Float = -14.0f,     // -36 to 0 dB
    val compRatio: Float = 3.2f,             // 1.0 to 12.0
    val compKneeDb: Float = 4.0f,            // 0 to 12 dB
    val compMakeupDb: Float = 2.0f,          // 0 to 12 dB

    // Module 5: Brickwall Limiter
    val limiterEnabled: Boolean = true,
    val limiterCeilingDbfs: Float = -0.3f    // -3.0 to -0.1 dBFS
)

data class DspTelemetry(
    val agcInputVu: Float = 0f,
    val agcOutputVu: Float = 0f,
    val agcCorrectionDb: Float = 0f,
    val agcClip: Boolean = false,

    val eqInputVu: Float = 0f,
    val eqOutputVu: Float = 0f,
    val eqClip: Boolean = false,
    val fftSpectrum: FloatArray = FloatArray(64),
    val eqTargetCurve: FloatArray = FloatArray(64),

    val subInputVu: Float = 0f,
    val subOutputVu: Float = 0f,
    val subMeterLevel: Float = 0f,
    val subClip: Boolean = false,
    val subSpectrum: FloatArray = FloatArray(32),

    val compInputVu: Float = 0f,
    val compOutputVu: Float = 0f,
    val compGainReductionDb: Float = 0f,
    val compClip: Boolean = false,
    val compWaveform: FloatArray = FloatArray(48),

    val finalLeftVu: Float = 0f,
    val finalRightVu: Float = 0f,
    val finalLeftPeakHold: Float = 0f,
    val finalRightPeakHold: Float = 0f,
    val finalDbfs: Float = -60.0f,
    val finalClip: Boolean = false
)
